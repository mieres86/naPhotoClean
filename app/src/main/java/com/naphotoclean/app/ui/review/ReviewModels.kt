package com.naphotoclean.app.ui.review

import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity

enum class ReviewCategory(val label: String) {
    SIMILAR("Similares"),
    NO_PEOPLE("Sin personas"),
    SCREENSHOTS("Capturas"),
    BLURRY("Borrosas")
}

data class SimilarGroupUi(
    val groupId: String,
    val bestPhotoId: Long,
    val photos: List<AnalyzedPhotoEntity>,
    val totalSizeBytes: Long
)

data class CategoryStats(
    val count: Int,
    val totalSizeBytes: Long
)

/**
 * Pure-Kotlin helper for building review categories, grouping similar photos,
 * and applying bulk selection operations (preselect duplicates, select all, invert).
 */
object ReviewSelectionHelper {

    fun buildSimilarGroups(photos: List<AnalyzedPhotoEntity>): List<SimilarGroupUi> {
        return photos
            .asSequence()
            .filter { !it.similarGroupId.isNullOrBlank() }
            .groupBy { it.similarGroupId!! }
            .values
            .filter { it.size >= 2 }
            .map { members ->
                val bestPhoto = members.maxWith(
                    compareBy<AnalyzedPhotoEntity> { it.sharpnessScore ?: Double.NEGATIVE_INFINITY }
                        .thenBy { it.sizeBytes }
                        .thenByDescending { it.dateModified }
                )
                val chronological = members.sortedWith(
                    compareByDescending<AnalyzedPhotoEntity> { it.dateModified }
                        .thenByDescending { it.mediaStoreId }
                )
                SimilarGroupUi(
                    groupId = bestPhoto.similarGroupId!!,
                    bestPhotoId = bestPhoto.mediaStoreId,
                    photos = chronological,
                    totalSizeBytes = chronological.sumOf { it.sizeBytes }
                )
            }
            .sortedByDescending { group -> group.photos.maxOf { it.dateModified } }
    }

    /**
     * Returns all duplicate photo IDs across [groups], excluding the sharpest ("best") photo of each group.
     */
    fun duplicateIdsExcludingBest(groups: List<SimilarGroupUi>): Set<Long> {
        val result = HashSet<Long>()
        for (group in groups) {
            for (photo in group.photos) {
                if (photo.mediaStoreId != group.bestPhotoId) {
                    result += photo.mediaStoreId
                }
            }
        }
        return result
    }

    fun invertSelection(currentSelected: Set<Long>, visibleIds: Set<Long>): Set<Long> {
        val next = currentSelected.toMutableSet()
        for (id in visibleIds) {
            if (!next.add(id)) {
                next.remove(id)
            }
        }
        return next
    }
}
