package com.naphotoclean.app.domain.analyzer

import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.dao.SimilarityUpdate
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.mediastore.PhotoItem
import com.naphotoclean.app.data.repository.PhotoSyncRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.atomic.AtomicInteger

enum class AnalysisStatus {
    IDLE,
    SYNCING,
    ANALYZING,
    GROUPING,
    COMPLETED,
    CANCELLED,
    ERROR
}

data class AnalysisProgress(
    val status: AnalysisStatus = AnalysisStatus.IDLE,
    val processedCount: Int = 0,
    val totalToAnalyze: Int = 0,
    val totalInScope: Int = 0,
    val cachedCount: Int = 0,
    val currentFolderName: String = "",
    val similarGroupsFound: Int = 0,
    val similarPhotosCount: Int = 0,
    val withoutPeopleCount: Int = 0,
    val blurryCount: Int = 0,
    val screenshotsCount: Int = 0,
    val memesCount: Int = 0,
    val latestSessionId: Long = 0L,
    val errorMessage: String? = null
) {
    val isRunning: Boolean
        get() = status == AnalysisStatus.SYNCING ||
            status == AnalysisStatus.ANALYZING ||
            status == AnalysisStatus.GROUPING

    val progressFraction: Float
        get() = when {
            status == AnalysisStatus.COMPLETED -> 1f
            totalToAnalyze <= 0 -> 0f
            else -> (processedCount.toFloat() / totalToAnalyze.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * On-device photo analysis engine using bounded parallelism on [Dispatchers.Default].
 * Processes only uncached or modified photos (plus incremental meme-only passes for
 * photos cached in earlier versions), recycles bitmaps immediately, persists results
 * incrementally to Room, and groups visually similar photos via dHash Hamming distance.
 */
class PhotoAnalysisEngine(
    private val photoSyncRepository: PhotoSyncRepository,
    private val analyzedPhotoDao: AnalyzedPhotoDao,
    private val thumbnailLoader: ThumbnailLoader,
    private val personDetector: MlKitPersonDetector,
    private val memeDetector: MemeDetector,
    initialConfig: AnalyzerConfig = AnalyzerConfig(),
    private val maxParallelism: Int = DEFAULT_MAX_PARALLELISM,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    @Volatile
    private var config: AnalyzerConfig = initialConfig

    private val engineScope = CoroutineScope(SupervisorJob() + dispatcher)
    private var activeJob: Job? = null

    private val _progress = MutableStateFlow(AnalysisProgress())
    val progress: StateFlow<AnalysisProgress> = _progress.asStateFlow()

    fun currentConfig(): AnalyzerConfig = config

    fun updateConfig(newConfig: AnalyzerConfig) {
        config = newConfig
    }

    /**
     * Re-applies similarity (Hamming distance), blur (Laplacian threshold), and meme sensitivity
     * directly over already-cached Room records without re-decoding any bitmaps.
     */
    suspend fun reapplyThresholds(
        bucketIds: Set<String>?,
        newConfig: AnalyzerConfig
    ) {
        config = newConfig
        val normalizedBuckets = bucketIds?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val analyzedInScope = if (normalizedBuckets.isEmpty()) {
            analyzedPhotoDao.getAllAnalyzed()
        } else {
            analyzedPhotoDao.getAnalyzedByBuckets(normalizedBuckets.toList())
        }

        if (analyzedInScope.isEmpty()) return

        val candidates = analyzedInScope.mapNotNull { entity ->
            val hash = entity.dHash ?: return@mapNotNull null
            SimilarityCandidate(
                mediaStoreId = entity.mediaStoreId,
                dHash = hash,
                sharpnessScore = entity.sharpnessScore ?: 0.0,
                sizeBytes = entity.sizeBytes
            )
        }

        val assignments = SimilarityGrouper.buildGroupAssignments(
            candidates = candidates,
            maxHammingDistance = newConfig.maxHammingDistanceForSimilar
        )

        val updatedEntities = analyzedInScope.map { entity ->
            val sharpness = entity.sharpnessScore
            val blurry = if (sharpness != null && !entity.isScreenshot) {
                PhotoClassifier.isBlurry(sharpness, newConfig)
            } else {
                false
            }
            val meme = entity.memeAnalyzed && entity.memeScore >= newConfig.memeScoreThreshold
            entity.copy(
                isBlurry = blurry,
                isMeme = meme,
                similarGroupId = assignments[entity.mediaStoreId]
            )
        }

        updatedEntities.chunked(DB_BATCH_SIZE).forEach { chunk ->
            analyzedPhotoDao.upsertAll(chunk)
        }
    }

    fun startAnalysis(
        bucketIds: Set<String>?,
        onCompleted: (AnalysisProgress) -> Unit = {}
    ) {
        activeJob?.cancel()
        activeJob = engineScope.launch {
            runAnalysisPipeline(bucketIds, onCompleted)
        }
    }

    fun cancel() {
        activeJob?.cancel()
        activeJob = null
        _progress.update { current ->
            if (current.isRunning) {
                current.copy(status = AnalysisStatus.CANCELLED)
            } else {
                current
            }
        }
    }

    fun reset() {
        if (!_progress.value.isRunning) {
            _progress.value = AnalysisProgress()
        }
    }

    private suspend fun runAnalysisPipeline(
        bucketIds: Set<String>?,
        onCompleted: (AnalysisProgress) -> Unit
    ) {
        try {
            val sessionId = System.currentTimeMillis()
            _progress.value = AnalysisProgress(status = AnalysisStatus.SYNCING)

            val normalizedBuckets = bucketIds?.filter { it.isNotBlank() }?.toSet().orEmpty()
            val syncResult = photoSyncRepository.syncScope(
                bucketIds = if (normalizedBuckets.isEmpty()) null else normalizedBuckets
            )

            val pendingFull = syncResult.pendingAnalysisPhotos
            val pendingFullIds = pendingFull.mapTo(HashSet()) { it.mediaStoreId }

            // Incremental pass for photos cached in older versions that lack meme analysis
            val pendingMemeOnly = (if (normalizedBuckets.isEmpty()) {
                analyzedPhotoDao.getPendingMemeAnalysis()
            } else {
                analyzedPhotoDao.getPendingMemeAnalysisByBuckets(normalizedBuckets.toList())
            }).filter { it.mediaStoreId !in pendingFullIds }

            val totalWork = pendingFull.size + pendingMemeOnly.size

            _progress.update {
                it.copy(
                    status = AnalysisStatus.ANALYZING,
                    processedCount = 0,
                    totalToAnalyze = totalWork,
                    totalInScope = syncResult.totalInScope,
                    cachedCount = syncResult.cachedUnchangedCount,
                    currentFolderName = pendingFull.firstOrNull()?.bucketName
                        ?: pendingMemeOnly.firstOrNull()?.bucketName.orEmpty(),
                    latestSessionId = sessionId
                )
            }

            val processedCounter = AtomicInteger(0)
            if (pendingFull.isNotEmpty()) {
                processPendingPhotos(pendingFull, sessionId, processedCounter)
            }
            if (pendingMemeOnly.isNotEmpty()) {
                processPendingMemeOnly(pendingMemeOnly, processedCounter)
            }

            // Group similar photos across all analyzed photos in the selected scope
            _progress.update { it.copy(status = AnalysisStatus.GROUPING) }

            val analyzedInScope = if (normalizedBuckets.isEmpty()) {
                analyzedPhotoDao.getAllAnalyzed()
            } else {
                analyzedPhotoDao.getAnalyzedByBuckets(normalizedBuckets.toList())
            }

            val candidates = analyzedInScope.mapNotNull { entity ->
                val hash = entity.dHash ?: return@mapNotNull null
                SimilarityCandidate(
                    mediaStoreId = entity.mediaStoreId,
                    dHash = hash,
                    sharpnessScore = entity.sharpnessScore ?: 0.0,
                    sizeBytes = entity.sizeBytes
                )
            }

            val groups = SimilarityGrouper.groupSimilar(
                candidates = candidates,
                maxHammingDistance = config.maxHammingDistanceForSimilar
            )
            val assignments = SimilarityGrouper.buildGroupAssignments(
                candidates = candidates,
                maxHammingDistance = config.maxHammingDistanceForSimilar
            )

            val updates = assignments.map { (id, groupId) ->
                SimilarityUpdate(mediaStoreId = id, similarGroupId = groupId)
            }
            updates.chunked(DB_BATCH_SIZE).forEach { chunk ->
                analyzedPhotoDao.updateSimilarGroupIds(chunk)
            }

            val finalState = AnalysisProgress(
                status = AnalysisStatus.COMPLETED,
                processedCount = totalWork,
                totalToAnalyze = totalWork,
                totalInScope = syncResult.totalInScope,
                cachedCount = syncResult.cachedUnchangedCount,
                currentFolderName = "",
                similarGroupsFound = groups.size,
                similarPhotosCount = groups.sumOf { it.memberIds.size },
                withoutPeopleCount = analyzedInScope.count { it.hasPerson == false },
                blurryCount = analyzedInScope.count { it.isBlurry },
                screenshotsCount = analyzedInScope.count { it.isScreenshot },
                memesCount = analyzedInScope.count { it.isMeme },
                latestSessionId = sessionId
            )
            _progress.value = finalState
            onCompleted(finalState)
        } catch (ce: CancellationException) {
            _progress.update { it.copy(status = AnalysisStatus.CANCELLED) }
            throw ce
        } catch (e: Throwable) {
            _progress.update {
                it.copy(
                    status = AnalysisStatus.ERROR,
                    errorMessage = e.localizedMessage ?: "Error inesperado durante el análisis."
                )
            }
        }
    }

    private suspend fun processPendingPhotos(
        pending: List<PhotoItem>,
        sessionId: Long,
        processedCounter: AtomicInteger
    ) {
        val semaphore = Semaphore(permits = maxParallelism.coerceAtLeast(1))

        for (chunk in pending.chunked(DB_BATCH_SIZE)) {
            val analyzedEntities = coroutineScope {
                chunk.map { photo ->
                    async(dispatcher) {
                        semaphore.withPermit {
                            if (!isActive) return@withPermit null
                            val result = analyzeSinglePhoto(photo, sessionId)
                            val done = processedCounter.incrementAndGet()
                            _progress.update { current ->
                                current.copy(
                                    processedCount = done,
                                    currentFolderName = photo.bucketName
                                )
                            }
                            result
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            if (analyzedEntities.isNotEmpty()) {
                analyzedPhotoDao.upsertAll(analyzedEntities)
            }
        }
    }

    private suspend fun processPendingMemeOnly(
        pending: List<AnalyzedPhotoEntity>,
        processedCounter: AtomicInteger
    ) {
        val semaphore = Semaphore(permits = maxParallelism.coerceAtLeast(1))

        for (chunk in pending.chunked(DB_BATCH_SIZE)) {
            val updatedEntities = coroutineScope {
                chunk.map { entity ->
                    async(dispatcher) {
                        semaphore.withPermit {
                            if (!isActive) return@withPermit null
                            val updated = analyzeMemeOnly(entity)
                            val done = processedCounter.incrementAndGet()
                            _progress.update { current ->
                                current.copy(
                                    processedCount = done,
                                    currentFolderName = entity.bucketName
                                )
                            }
                            updated
                        }
                    }
                }.awaitAll().filterNotNull()
            }

            if (updatedEntities.isNotEmpty()) {
                analyzedPhotoDao.upsertAll(updatedEntities)
            }
        }
    }

    private suspend fun analyzeMemeOnly(entity: AnalyzedPhotoEntity): AnalyzedPhotoEntity {
        if (entity.mediaType == com.naphotoclean.app.data.local.entity.MediaType.VIDEO) {
            return entity.copy(isMeme = false, memeScore = 0, memeAnalyzed = true)
        }
        val bitmap = thumbnailLoader.loadThumbnail(
            contentUriString = entity.contentUri,
            targetSizePx = config.thumbnailSizePx
        ) ?: return entity.copy(isMeme = false, memeScore = 0, memeAnalyzed = true)

        return try {
            val memeResult = memeDetector.detect(
                contentUriString = entity.contentUri,
                bucketName = entity.bucketName,
                relativePath = null,
                width = entity.width,
                height = entity.height,
                bitmap = bitmap,
                threshold = config.memeScoreThreshold
            )
            val isDark = DarkPhotoDetector.isDarkPhoto(bitmap, config.darkLuminanceThreshold)
            entity.copy(
                isMeme = memeResult.isMeme,
                memeScore = memeResult.score,
                isDocument = memeResult.isDocument,
                isDark = isDark,
                memeAnalyzed = true
            )
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private suspend fun analyzeSinglePhoto(photo: PhotoItem, sessionId: Long): AnalyzedPhotoEntity {
        if (photo.mediaType == com.naphotoclean.app.data.local.entity.MediaType.VIDEO) {
            return AnalyzedPhotoEntity(
                mediaStoreId = photo.mediaStoreId,
                contentUri = photo.contentUri,
                displayName = photo.displayName,
                bucketId = photo.bucketId,
                bucketName = photo.bucketName,
                dateModified = photo.dateModified,
                sizeBytes = photo.sizeBytes,
                width = photo.width,
                height = photo.height,
                isAnalyzed = true,
                analyzedAt = System.currentTimeMillis(),
                isReviewed = false,
                analysisSessionId = sessionId,
                memeAnalyzed = true,
                mediaType = photo.mediaType,
                durationMs = photo.durationMs,
                dateTaken = photo.dateTaken
            )
        }

        val bitmap = thumbnailLoader.loadThumbnail(
            contentUriString = photo.contentUri,
            targetSizePx = config.thumbnailSizePx
        )

        if (bitmap == null) {
            return AnalyzedPhotoEntity(
                mediaStoreId = photo.mediaStoreId,
                contentUri = photo.contentUri,
                displayName = photo.displayName,
                bucketId = photo.bucketId,
                bucketName = photo.bucketName,
                dateModified = photo.dateModified,
                sizeBytes = photo.sizeBytes,
                width = photo.width,
                height = photo.height,
                isScreenshot = PhotoClassifier.isScreenshot(photo),
                isAnalyzed = true,
                analyzedAt = System.currentTimeMillis(),
                isReviewed = false,
                analysisSessionId = sessionId,
                isMeme = false,
                memeScore = 0,
                memeAnalyzed = true,
                mediaType = photo.mediaType,
                durationMs = photo.durationMs,
                dateTaken = photo.dateTaken
            )
        }

        return try {
            val dHash = PerceptualHasher.computeDHash(bitmap)
            val sharpness = SharpnessCalculator.computeSharpness(bitmap)
            val personResult = personDetector.detect(bitmap)
            val memeResult = memeDetector.detect(
                contentUriString = photo.contentUri,
                bucketName = photo.bucketName,
                relativePath = photo.relativePath,
                width = photo.width,
                height = photo.height,
                bitmap = bitmap,
                threshold = config.memeScoreThreshold
            )
            val isDark = DarkPhotoDetector.isDarkPhoto(bitmap, config.darkLuminanceThreshold)
            val isScreenshot = PhotoClassifier.isScreenshot(photo)
            val isBlurry = !isScreenshot && PhotoClassifier.isBlurry(sharpness, config)

            AnalyzedPhotoEntity(
                mediaStoreId = photo.mediaStoreId,
                contentUri = photo.contentUri,
                displayName = photo.displayName,
                bucketId = photo.bucketId,
                bucketName = photo.bucketName,
                dateModified = photo.dateModified,
                sizeBytes = photo.sizeBytes,
                width = photo.width,
                height = photo.height,
                dHash = dHash,
                sharpnessScore = sharpness,
                hasPerson = personResult.hasPerson,
                faceCount = personResult.faceCount,
                isScreenshot = isScreenshot,
                isBlurry = isBlurry,
                isAnalyzed = true,
                analyzedAt = System.currentTimeMillis(),
                isReviewed = false,
                analysisSessionId = sessionId,
                isMeme = memeResult.isMeme,
                memeScore = memeResult.score,
                memeAnalyzed = true,
                mediaType = photo.mediaType,
                durationMs = photo.durationMs,
                isDocument = memeResult.isDocument,
                isDark = isDark,
                dateTaken = photo.dateTaken
            )
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    companion object {
        private const val DEFAULT_MAX_PARALLELISM = 4
        private const val DB_BATCH_SIZE = 20
    }
}
