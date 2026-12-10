package com.naphotoclean.app.ui.review

import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoFilterEngineTest {

    private fun photo(
        id: Long,
        dateModified: Long,
        isAnalyzed: Boolean = true,
        hasPerson: Boolean? = true,
        isScreenshot: Boolean = false,
        isBlurry: Boolean = false,
        similarGroupId: String? = null,
        isMeme: Boolean = false,
        memeAnalyzed: Boolean = true,
        isReviewed: Boolean = false,
        sessionId: Long = 100L
    ) = AnalyzedPhotoEntity(
        mediaStoreId = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = "IMG_$id.jpg",
        bucketId = "b1",
        bucketName = "WhatsApp Images",
        dateModified = dateModified,
        sizeBytes = 1024L,
        isAnalyzed = isAnalyzed,
        hasPerson = hasPerson,
        isScreenshot = isScreenshot,
        isBlurry = isBlurry,
        similarGroupId = similarGroupId,
        isMeme = isMeme,
        memeScore = if (isMeme) 85 else 10,
        memeAnalyzed = memeAnalyzed,
        isReviewed = isReviewed,
        analysisSessionId = sessionId
    )

    private val sample = listOf(
        photo(id = 1L, dateModified = 100L, isMeme = true, hasPerson = false), // Meme + NoPeople
        photo(id = 2L, dateModified = 200L, isMeme = true, hasPerson = true),  // Meme only
        photo(id = 3L, dateModified = 300L, isMeme = false, hasPerson = false, isBlurry = true), // NoPeople + Blurry
        photo(id = 4L, dateModified = 400L, isAnalyzed = false, memeAnalyzed = false) // Unanalyzed photo
    )

    @Test
    fun `no active filters returns full gallery chronologically newest first including unanalyzed`() {
        val result = PhotoFilterEngine.filterPhotos(
            allPhotos = sample,
            activeFilters = emptySet()
        )
        assertEquals(listOf(4L, 3L, 2L, 1L), result.map { it.mediaStoreId })
    }

    @Test
    fun `multiple filters in AND mode require all predicates to match`() {
        val result = PhotoFilterEngine.filterPhotos(
            allPhotos = sample,
            activeFilters = setOf(SmartFilter.MEMES, SmartFilter.NO_PEOPLE),
            combineMode = FilterCombineMode.AND
        )
        assertEquals(listOf(1L), result.map { it.mediaStoreId })
    }

    @Test
    fun `multiple filters in OR mode match any active predicate`() {
        val result = PhotoFilterEngine.filterPhotos(
            allPhotos = sample,
            activeFilters = setOf(SmartFilter.MEMES, SmartFilter.BLURRY),
            combineMode = FilterCombineMode.OR
        )
        assertEquals(listOf(3L, 2L, 1L), result.map { it.mediaStoreId })
    }

    @Test
    fun `hideReviewed and onlyNewInLastScan compose cleanly with smart filters`() {
        val photos = listOf(
            photo(id = 10L, dateModified = 500L, isMeme = true, isReviewed = true, sessionId = 200L),
            photo(id = 11L, dateModified = 600L, isMeme = true, isReviewed = false, sessionId = 200L),
            photo(id = 12L, dateModified = 700L, isMeme = true, isReviewed = false, sessionId = 100L)
        )
        val result = PhotoFilterEngine.filterPhotos(
            allPhotos = photos,
            activeFilters = setOf(SmartFilter.MEMES),
            onlyNewInLastScan = true,
            latestSessionId = 200L,
            hideReviewed = true
        )
        assertEquals(listOf(11L), result.map { it.mediaStoreId })
    }
}
