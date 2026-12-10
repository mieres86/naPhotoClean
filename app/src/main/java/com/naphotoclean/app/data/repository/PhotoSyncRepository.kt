package com.naphotoclean.app.data.repository

import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.dao.CachedPhotoStamp
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.mediastore.PhotoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Result of synchronizing [MediaStore] against the local Room cache.
 */
data class PhotoSyncResult(
    val totalInScope: Int,
    val cachedUnchangedCount: Int,
    val newOrModifiedCount: Int,
    val removedFromCacheCount: Int,
    val pendingAnalysisPhotos: List<PhotoItem>
)

/**
 * Pure diffing helper so sync logic can be unit-tested without Android framework dependencies.
 */
internal object PhotoSyncDiffer {

    data class Diff(
        val unchangedIds: Set<Long>,
        val newOrModified: List<PhotoItem>,
        val staleIdsToDelete: List<Long>
    )

    fun compute(
        currentPhotos: List<PhotoItem>,
        cachedStamps: List<CachedPhotoStamp>
    ): Diff {
        val cachedById = cachedStamps.associateBy { it.mediaStoreId }
        val currentIds = HashSet<Long>(currentPhotos.size)
        val unchangedIds = HashSet<Long>()
        val newOrModified = mutableListOf<PhotoItem>()

        for (photo in currentPhotos) {
            currentIds += photo.mediaStoreId
            val cached = cachedById[photo.mediaStoreId]
            if (cached != null && cached.dateModified == photo.dateModified && cached.isAnalyzed) {
                unchangedIds += photo.mediaStoreId
            } else {
                newOrModified += photo
            }
        }

        val staleIds = cachedStamps
            .asSequence()
            .map { it.mediaStoreId }
            .filter { it !in currentIds }
            .toList()

        return Diff(
            unchangedIds = unchangedIds,
            newOrModified = newOrModified,
            staleIdsToDelete = staleIds
        )
    }
}

/**
 * Synchronizes [MediaStore] photos with Room cache ([AnalyzedPhotoDao]):
 * - Detects new or modified photos (by mediaStoreId + dateModified)
 * - Upserts placeholder metadata rows for pending analysis
 * - Removes stale rows that no longer exist in MediaStore
 */
class PhotoSyncRepository(
    private val mediaStoreRepository: MediaStoreRepository,
    private val analyzedPhotoDao: AnalyzedPhotoDao
) {

    suspend fun syncScope(bucketIds: Set<String>?): PhotoSyncResult = withContext(Dispatchers.IO) {
        val normalizedBuckets = bucketIds?.filter { it.isNotBlank() }?.toSet().orEmpty()
        val isGlobalScope = normalizedBuckets.isEmpty()

        val currentPhotos = mediaStoreRepository.queryPhotos(
            bucketIds = if (isGlobalScope) null else normalizedBuckets
        )
        val cachedStamps = if (isGlobalScope) {
            analyzedPhotoDao.getAllStamps()
        } else {
            analyzedPhotoDao.getStampsByBuckets(normalizedBuckets.toList())
        }

        val diff = PhotoSyncDiffer.compute(currentPhotos, cachedStamps)

        // Delete stale photos in SQLite-safe chunks
        diff.staleIdsToDelete.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
            analyzedPhotoDao.deleteByIds(chunk)
        }

        // Upsert new or modified items; videos don't need photo OCR/face decoding so mark analyzed immediately
        if (diff.newOrModified.isNotEmpty()) {
            val entities = diff.newOrModified.map { photo ->
                val isVideo = photo.mediaType == com.naphotoclean.app.data.local.entity.MediaType.VIDEO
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
                    isScreenshot = !isVideo && isLikelyScreenshot(photo),
                    isAnalyzed = isVideo,
                    memeAnalyzed = isVideo,
                    mediaType = photo.mediaType,
                    durationMs = photo.durationMs,
                    dateTaken = photo.dateTaken
                )
            }
            entities.chunked(SQLITE_BIND_CHUNK_SIZE).forEach { chunk ->
                analyzedPhotoDao.upsertAll(chunk)
            }
        }

        PhotoSyncResult(
            totalInScope = currentPhotos.size,
            cachedUnchangedCount = diff.unchangedIds.size,
            newOrModifiedCount = diff.newOrModified.size,
            removedFromCacheCount = diff.staleIdsToDelete.size,
            pendingAnalysisPhotos = diff.newOrModified
        )
    }

    private fun isLikelyScreenshot(photo: PhotoItem): Boolean {
        val bucket = photo.bucketName.lowercase()
        val name = photo.displayName.lowercase()
        val path = photo.relativePath?.lowercase().orEmpty()
        return bucket.contains("screenshot") ||
            bucket.contains("captura") ||
            path.contains("screenshots") ||
            name.startsWith("screenshot")
    }

    companion object {
        private const val SQLITE_BIND_CHUNK_SIZE = 500
    }
}
