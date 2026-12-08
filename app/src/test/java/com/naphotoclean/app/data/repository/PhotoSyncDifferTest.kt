package com.naphotoclean.app.data.repository

import com.naphotoclean.app.data.local.dao.CachedPhotoStamp
import com.naphotoclean.app.data.mediastore.PhotoItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoSyncDifferTest {

    private fun photo(id: Long, dateModified: Long): PhotoItem = PhotoItem(
        mediaStoreId = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = "IMG_$id.jpg",
        bucketId = "camera",
        bucketName = "Camera",
        dateModified = dateModified,
        sizeBytes = 1024L,
        width = 1920,
        height = 1080
    )

    @Test
    fun `detects unchanged, new, modified, unanalyzed, and deleted photos`() {
        val current = listOf(
            photo(id = 1L, dateModified = 100L), // unchanged & analyzed -> keep cached
            photo(id = 2L, dateModified = 200L), // modified -> re-analyze
            photo(id = 3L, dateModified = 300L), // cached but not analyzed -> analyze
            photo(id = 4L, dateModified = 400L)  // brand new -> analyze
        )
        val cached = listOf(
            CachedPhotoStamp(mediaStoreId = 1L, dateModified = 100L, isAnalyzed = true),
            CachedPhotoStamp(mediaStoreId = 2L, dateModified = 150L, isAnalyzed = true),
            CachedPhotoStamp(mediaStoreId = 3L, dateModified = 300L, isAnalyzed = false),
            CachedPhotoStamp(mediaStoreId = 99L, dateModified = 50L, isAnalyzed = true) // deleted from MediaStore
        )

        val diff = PhotoSyncDiffer.compute(current, cached)

        assertEquals(setOf(1L), diff.unchangedIds)
        assertEquals(listOf(2L, 3L, 4L), diff.newOrModified.map { it.mediaStoreId })
        assertEquals(listOf(99L), diff.staleIdsToDelete)
    }
}
