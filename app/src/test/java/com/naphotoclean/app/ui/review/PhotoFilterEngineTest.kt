package com.naphotoclean.app.ui.review

import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.local.entity.MediaType
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoFilterEngineTest {

    private fun item(
        id: Long,
        dateModified: Long,
        sizeBytes: Long = 1024L,
        mediaType: String = MediaType.PHOTO,
        durationMs: Long = 0L,
        isAnalyzed: Boolean = true,
        hasPerson: Boolean? = true,
        isScreenshot: Boolean = false,
        isBlurry: Boolean = false,
        similarGroupId: String? = null,
        isMeme: Boolean = false,
        isDocument: Boolean = false,
        isDark: Boolean = false,
        isProtected: Boolean = false,
        memeAnalyzed: Boolean = true,
        isReviewed: Boolean = false,
        sessionId: Long = 100L
    ) = AnalyzedPhotoEntity(
        mediaStoreId = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = "ITEM_$id",
        bucketId = "b1",
        bucketName = "WhatsApp Images",
        dateModified = dateModified,
        sizeBytes = sizeBytes,
        isAnalyzed = isAnalyzed,
        hasPerson = hasPerson,
        isScreenshot = isScreenshot,
        isBlurry = isBlurry,
        similarGroupId = similarGroupId,
        isMeme = isMeme,
        memeScore = if (isMeme) 85 else 10,
        memeAnalyzed = memeAnalyzed,
        isReviewed = isReviewed,
        analysisSessionId = sessionId,
        mediaType = mediaType,
        durationMs = durationMs,
        isDocument = isDocument,
        isDark = isDark,
        isProtected = isProtected,
        dateTaken = dateModified * 1000L
    )

    private val sample = listOf(
        item(id = 1L, dateModified = 100L, isMeme = true, hasPerson = false),
        item(id = 2L, dateModified = 200L, isMeme = true, hasPerson = true),
        item(id = 3L, dateModified = 300L, hasPerson = false, isBlurry = true),
        item(id = 4L, dateModified = 400L, isAnalyzed = false, memeAnalyzed = false)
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
    fun `filters documents, dark photos, heavy videos, short videos, size, age, protected, and sort order`() {
        val now = 1_750_000_000L
        val oneYearAgo = now - 400L * 86_400L
        val mb = 1024L * 1024L

        val mixed = listOf(
            item(id = 10L, dateModified = now - 100L, sizeBytes = 2 * mb, isDocument = true),
            item(id = 11L, dateModified = now - 200L, sizeBytes = 3 * mb, isDark = true),
            item(id = 12L, dateModified = now - 300L, sizeBytes = 80 * mb, mediaType = MediaType.VIDEO, durationMs = 30_000L),
            item(id = 13L, dateModified = now - 400L, sizeBytes = 4 * mb, mediaType = MediaType.VIDEO, durationMs = 1_200L),
            item(id = 14L, dateModified = oneYearAgo, sizeBytes = 25 * mb, isProtected = false),
            item(id = 15L, dateModified = now - 50L, sizeBytes = 90 * mb, isProtected = true) // whitelisted -> excluded
        )

        // Protected item 15 is excluded by default
        val allNonProtected = PhotoFilterEngine.filterPhotos(mixed, GalleryFilterQuery(), nowSeconds = now)
        assertEquals(listOf(10L, 11L, 12L, 13L, 14L), allNonProtected.map { it.mediaStoreId })

        // Documents filter
        val docs = PhotoFilterEngine.filterPhotos(
            mixed,
            GalleryFilterQuery(smartFilters = setOf(SmartFilter.DOCUMENTS)),
            nowSeconds = now
        )
        assertEquals(listOf(10L), docs.map { it.mediaStoreId })

        // Dark photos filter
        val darks = PhotoFilterEngine.filterPhotos(
            mixed,
            GalleryFilterQuery(smartFilters = setOf(SmartFilter.DARK)),
            nowSeconds = now
        )
        assertEquals(listOf(11L), darks.map { it.mediaStoreId })

        // Heavy videos (>50 MB)
        val heavyVideos = PhotoFilterEngine.filterPhotos(
            mixed,
            GalleryFilterQuery(smartFilters = setOf(SmartFilter.HEAVY_VIDEOS)),
            heavyVideoMb = 50,
            nowSeconds = now
        )
        assertEquals(listOf(12L), heavyVideos.map { it.mediaStoreId })

        // Short accidental videos (<2s)
        val shortVideos = PhotoFilterEngine.filterPhotos(
            mixed,
            GalleryFilterQuery(smartFilters = setOf(SmartFilter.SHORT_VIDEOS)),
            shortVideoMaxMs = 2_000L,
            nowSeconds = now
        )
        assertEquals(listOf(13L), shortVideos.map { it.mediaStoreId })

        // Size > 20 MB + Sort largest first
        val largeSorted = PhotoFilterEngine.filterPhotos(
            mixed,
            GalleryFilterQuery(minSize = MinSizeFilter.OVER_20_MB, sortOrder = SortOrder.LARGEST_FIRST),
            nowSeconds = now
        )
        assertEquals(listOf(12L, 14L), largeSorted.map { it.mediaStoreId })

        // Age > 1 year
        val oldItems = PhotoFilterEngine.filterPhotos(
            mixed,
            GalleryFilterQuery(minAge = MinAgeFilter.OVER_1_YEAR),
            nowSeconds = now
        )
        assertEquals(listOf(14L), oldItems.map { it.mediaStoreId })
    }
}
