package com.naphotoclean.app.ui.search

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.mediastore.PhotoItem
import com.naphotoclean.app.domain.analyzer.PerceptualHasher
import com.naphotoclean.app.domain.analyzer.ThumbnailLoader
import com.naphotoclean.app.util.StorageFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt

/**
 * Pure-Kotlin helper converting between 64-bit dHash Hamming distance and similarity percentage (0..100).
 */
object SimilarityScoreHelper {

    fun similarityPercent(hammingDistance: Int): Int {
        val clamped = hammingDistance.coerceIn(0, 64)
        return (((64 - clamped) / 64.0) * 100.0).roundToInt()
    }

    fun maxHammingDistanceForPercent(minSimilarityPercent: Int): Int {
        val clamped = minSimilarityPercent.coerceIn(0, 100)
        return (((100 - clamped) / 100.0) * 64.0).roundToInt()
    }
}

data class SimilarMatchItem(
    val mediaStoreId: Long,
    val contentUri: String,
    val displayName: String,
    val bucketName: String,
    val dateModified: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val hammingDistance: Int,
    val similarityPercent: Int,
    val wasPreviouslyAnalyzed: Boolean = false,
    val isReviewed: Boolean = false
)

data class SimilarSearchUiState(
    val referenceUri: String? = null,
    val minSimilarityPercent: Int = 85,
    val onlyNotPreviouslyAnalyzed: Boolean = false,
    val hideReviewed: Boolean = false,
    val isSearching: Boolean = false,
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val allScoredCandidates: List<SimilarMatchItem> = emptyList(),
    val selectedIds: Set<Long> = emptySet(),
    val previewMatch: SimilarMatchItem? = null,
    val isDeleting: Boolean = false,
    val errorMessage: String? = null,
    val snackbarMessage: String? = null
) {
    val filteredMatches: List<SimilarMatchItem>
        get() = allScoredCandidates
            .filter { item ->
                item.similarityPercent >= minSimilarityPercent &&
                    (!onlyNotPreviouslyAnalyzed || !item.wasPreviouslyAnalyzed) &&
                    (!hideReviewed || !item.isReviewed)
            }
            .sortedWith(
                compareByDescending<SimilarMatchItem> { it.dateModified }
                    .thenByDescending { it.similarityPercent }
            )

    val selectedMatches: List<SimilarMatchItem>
        get() = filteredMatches.filter { it.mediaStoreId in selectedIds }

    val selectedCount: Int
        get() = selectedMatches.size

    val selectedSizeBytes: Long
        get() = selectedMatches.sumOf { it.sizeBytes }

    val totalFilteredSizeBytes: Long
        get() = filteredMatches.sumOf { it.sizeBytes }

    val progressFraction: Float
        get() = if (totalCount <= 0) 0f else (processedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
}

class SimilarSearchViewModel(
    private val mediaStoreRepository: MediaStoreRepository,
    private val analyzedPhotoDao: AnalyzedPhotoDao,
    private val thumbnailLoader: ThumbnailLoader,
    private val contentResolver: ContentResolver
) : ViewModel() {

    private val _uiState = MutableStateFlow(SimilarSearchUiState())
    val uiState: StateFlow<SimilarSearchUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var pendingTrashBatch: List<SimilarMatchItem> = emptyList()

    fun setReferencePhotoAndSearch(uriString: String) {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                referenceUri = uriString,
                isSearching = true,
                processedCount = 0,
                totalCount = 0,
                allScoredCandidates = emptyList(),
                selectedIds = emptySet(),
                errorMessage = null
            )
        }

        searchJob = viewModelScope.launch {
            try {
                val referenceHash = withContext(Dispatchers.Default) {
                    val bitmap = thumbnailLoader.loadThumbnail(uriString, targetSizePx = 224)
                        ?: return@withContext null
                    try {
                        PerceptualHasher.computeDHash(bitmap)
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }

                if (referenceHash == null) {
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            errorMessage = "No se pudo leer la foto de referencia."
                        )
                    }
                    return@launch
                }

                val galleryPhotos = mediaStoreRepository.queryPhotos(bucketIds = null)
                val cachedById = withContext(Dispatchers.IO) {
                    analyzedPhotoDao.getAllAnalyzed()
                        .associateBy { it.mediaStoreId }
                }

                _uiState.update { it.copy(totalCount = galleryPhotos.size, processedCount = 0) }

                val scored = computeSimilarities(
                    referenceHash = referenceHash,
                    galleryPhotos = galleryPhotos,
                    cachedById = cachedById
                )

                _uiState.update {
                    it.copy(
                        isSearching = false,
                        processedCount = galleryPhotos.size,
                        allScoredCandidates = scored
                    )
                }
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(isSearching = false) }
                throw ce
            } catch (e: Throwable) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        errorMessage = e.localizedMessage ?: "Error al buscar fotos similares."
                    )
                }
            }
        }
    }

    private suspend fun computeSimilarities(
        referenceHash: Long,
        galleryPhotos: List<PhotoItem>,
        cachedById: Map<Long, AnalyzedPhotoEntity>
    ): List<SimilarMatchItem> = withContext(Dispatchers.Default) {
        val semaphore = Semaphore(permits = 4)
        val counter = AtomicInteger(0)
        val results = mutableListOf<SimilarMatchItem>()

        for (chunk in galleryPhotos.chunked(30)) {
            val chunkMatches = coroutineScope {
                chunk.map { photo ->
                    async(Dispatchers.Default) {
                        semaphore.withPermit {
                            val cached = cachedById[photo.mediaStoreId]
                            val wasPreviouslyAnalyzed = cached != null &&
                                cached.dateModified == photo.dateModified &&
                                cached.isAnalyzed
                            val isReviewed = cached?.isReviewed == true

                            val hash = if (wasPreviouslyAnalyzed && cached?.dHash != null) {
                                cached.dHash
                            } else {
                                val bmp = thumbnailLoader.loadThumbnail(photo.contentUri, targetSizePx = 224)
                                if (bmp != null) {
                                    try {
                                        PerceptualHasher.computeDHash(bmp)
                                    } finally {
                                        if (!bmp.isRecycled) bmp.recycle()
                                    }
                                } else {
                                    null
                                }
                            }

                            val done = counter.incrementAndGet()
                            if (done % 10 == 0 || done == galleryPhotos.size) {
                                _uiState.update { it.copy(processedCount = done) }
                            }

                            if (hash == null) return@withPermit null
                            val distance = PerceptualHasher.hammingDistance(referenceHash, hash)
                            val similarity = SimilarityScoreHelper.similarityPercent(distance)
                            if (similarity < MIN_STORED_SIMILARITY_PERCENT) return@withPermit null

                            SimilarMatchItem(
                                mediaStoreId = photo.mediaStoreId,
                                contentUri = photo.contentUri,
                                displayName = photo.displayName,
                                bucketName = photo.bucketName,
                                dateModified = photo.dateModified,
                                sizeBytes = photo.sizeBytes,
                                width = photo.width,
                                height = photo.height,
                                hammingDistance = distance,
                                similarityPercent = similarity,
                                wasPreviouslyAnalyzed = wasPreviouslyAnalyzed,
                                isReviewed = isReviewed
                            )
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            results += chunkMatches
        }

        results
    }

    fun updateMinSimilarityPercent(percent: Int) {
        val clamped = percent.coerceIn(MIN_STORED_SIMILARITY_PERCENT, 100)
        _uiState.update { current ->
            val updated = current.copy(minSimilarityPercent = clamped)
            val validIds = updated.filteredMatches.mapTo(mutableSetOf()) { it.mediaStoreId }
            updated.copy(selectedIds = current.selectedIds.filterTo(mutableSetOf()) { it in validIds })
        }
    }

    fun toggleOnlyNotPreviouslyAnalyzed() {
        _uiState.update { current ->
            val updated = current.copy(onlyNotPreviouslyAnalyzed = !current.onlyNotPreviouslyAnalyzed)
            val validIds = updated.filteredMatches.mapTo(mutableSetOf()) { it.mediaStoreId }
            updated.copy(selectedIds = current.selectedIds.filterTo(mutableSetOf()) { it in validIds })
        }
    }

    fun toggleHideReviewed() {
        _uiState.update { current ->
            val updated = current.copy(hideReviewed = !current.hideReviewed)
            val validIds = updated.filteredMatches.mapTo(mutableSetOf()) { it.mediaStoreId }
            updated.copy(selectedIds = current.selectedIds.filterTo(mutableSetOf()) { it in validIds })
        }
    }

    fun markVisibleUnselectedAsReviewed() {
        val state = _uiState.value
        val toMark = state.filteredMatches.filter { it.mediaStoreId !in state.selectedIds }
        if (toMark.isEmpty()) return

        val ids = toMark.map { it.mediaStoreId }
        val idSet = ids.toSet()

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                ids.chunked(500).forEach { chunk ->
                    analyzedPhotoDao.markAsReviewed(chunk, true)
                }
            }
            _uiState.update { current ->
                current.copy(
                    allScoredCandidates = current.allScoredCandidates.map { item ->
                        if (item.mediaStoreId in idSet) item.copy(isReviewed = true) else item
                    },
                    snackbarMessage = "${ids.size} fotos marcadas como conservadas (revisadas)"
                )
            }
        }
    }

    fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        _uiState.update { it.copy(isSearching = false) }
    }

    fun toggleSelection(mediaStoreId: Long) {
        _uiState.update { current ->
            val next = current.selectedIds.toMutableSet()
            if (!next.add(mediaStoreId)) next.remove(mediaStoreId)
            current.copy(selectedIds = next)
        }
    }

    fun selectAllFiltered() {
        _uiState.update { current ->
            current.copy(selectedIds = current.filteredMatches.mapTo(mutableSetOf()) { it.mediaStoreId })
        }
    }

    fun deselectAll() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun openPreview(item: SimilarMatchItem) {
        _uiState.update { it.copy(previewMatch = item) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewMatch = null) }
    }

    fun prepareTrashBatch(): List<Uri> {
        val batch = _uiState.value.selectedMatches
        pendingTrashBatch = batch
        return batch.map { Uri.parse(it.contentUri) }
    }

    fun onTrashRequestConfirmed() {
        val batch = pendingTrashBatch
        pendingTrashBatch = emptyList()
        if (batch.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val deletedIds = batch.map { it.mediaStoreId }
            val deletedSet = deletedIds.toSet()
            val freedBytes = batch.sumOf { it.sizeBytes }

            withContext(Dispatchers.IO) {
                deletedIds.chunked(500).forEach { chunk ->
                    analyzedPhotoDao.deleteByIds(chunk)
                }
            }

            _uiState.update { current ->
                current.copy(
                    isDeleting = false,
                    allScoredCandidates = current.allScoredCandidates.filterNot { it.mediaStoreId in deletedSet },
                    selectedIds = current.selectedIds - deletedSet,
                    previewMatch = current.previewMatch?.takeUnless { it.mediaStoreId in deletedSet },
                    snackbarMessage = "${deletedIds.size} fotos movidas a la papelera · ${StorageFormatter.formatBytes(freedBytes)} liberados"
                )
            }
        }
    }

    fun onTrashRequestCancelled() {
        pendingTrashBatch = emptyList()
    }

    fun deleteSelectedLegacyFallback() {
        val batch = _uiState.value.selectedMatches
        if (batch.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val deletedIds = mutableListOf<Long>()
            var freedBytes = 0L

            withContext(Dispatchers.IO) {
                for (item in batch) {
                    val rows = runCatching {
                        contentResolver.delete(Uri.parse(item.contentUri), null, null)
                    }.getOrDefault(0)
                    if (rows > 0) {
                        deletedIds += item.mediaStoreId
                        freedBytes += item.sizeBytes
                    }
                }
                if (deletedIds.isNotEmpty()) {
                    deletedIds.chunked(500).forEach { chunk ->
                        analyzedPhotoDao.deleteByIds(chunk)
                    }
                }
            }

            val deletedSet = deletedIds.toSet()
            _uiState.update { current ->
                current.copy(
                    isDeleting = false,
                    allScoredCandidates = current.allScoredCandidates.filterNot { it.mediaStoreId in deletedSet },
                    selectedIds = current.selectedIds - deletedSet,
                    snackbarMessage = if (deletedIds.isNotEmpty()) {
                        "${deletedIds.size} fotos eliminadas · ${StorageFormatter.formatBytes(freedBytes)} liberados"
                    } else {
                        "No se pudieron eliminar las fotos seleccionadas."
                    }
                )
            }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(
        private val mediaStoreRepository: MediaStoreRepository,
        private val analyzedPhotoDao: AnalyzedPhotoDao,
        private val thumbnailLoader: ThumbnailLoader,
        private val contentResolver: ContentResolver
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SimilarSearchViewModel(
                mediaStoreRepository = mediaStoreRepository,
                analyzedPhotoDao = analyzedPhotoDao,
                thumbnailLoader = thumbnailLoader,
                contentResolver = contentResolver
            ) as T
        }
    }

    companion object {
        const val MIN_STORED_SIMILARITY_PERCENT = 50
    }
}
