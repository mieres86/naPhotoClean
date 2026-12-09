package com.naphotoclean.app.ui.review

import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewSelectionHelperTest {

    private fun entity(
        id: Long,
        groupId: String?,
        sharpness: Double,
        dateModified: Long = 100L,
        size: Long = 1000L
    ) = AnalyzedPhotoEntity(
        mediaStoreId = id,
        contentUri = "content://media/external/images/media/$id",
        displayName = "IMG_$id.jpg",
        bucketId = "camera",
        bucketName = "Camera",
        dateModified = dateModified,
        sizeBytes = size,
        sharpnessScore = sharpness,
        similarGroupId = groupId,
        isAnalyzed = true
    )

    @Test
    fun `preselects duplicates while keeping sharpest best photo unmarked and sorts newest first`() {
        val photos = listOf(
            entity(id = 1L, groupId = "sim_2", sharpness = 110.0, dateModified = 100L),
            entity(id = 2L, groupId = "sim_2", sharpness = 260.0, dateModified = 200L),
            entity(id = 3L, groupId = "sim_2", sharpness = 80.0, dateModified = 300L),
            entity(id = 4L, groupId = null, sharpness = 200.0, dateModified = 400L)
        )

        val groups = ReviewSelectionHelper.buildSimilarGroups(photos)
        assertEquals(1, groups.size)
        assertEquals(2L, groups.first().bestPhotoId)
        // Chronological order: newest (300L) -> 200L -> oldest (100L)
        assertEquals(listOf(3L, 2L, 1L), groups.first().photos.map { it.mediaStoreId })

        val duplicates = ReviewSelectionHelper.duplicateIdsExcludingBest(groups)
        assertEquals(setOf(1L, 3L), duplicates)
    }

    @Test
    fun `invertSelection flips only visible ids and preserves other categories`() {
        val current = setOf(1L, 10L)
        val visible = setOf(1L, 2L, 3L)

        val inverted = ReviewSelectionHelper.invertSelection(current, visible)
        assertEquals(setOf(2L, 3L, 10L), inverted)
    }
}
