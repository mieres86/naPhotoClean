package com.naphotoclean.app.ui.review

import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity

enum class SmartFilter(val label: String) {
    MEMES("Memes"),
    NO_PEOPLE("Sin personas"),
    SCREENSHOTS("Capturas"),
    BLURRY("Borrosas"),
    SIMILAR("Similares")
}

enum class FilterCombineMode(val label: String) {
    AND("Cumplir todos (Y)"),
    OR("Cualquiera (O)")
}

data class SimilarGroupUi(
    val groupId: String,
    val bestPhotoId: Long,
    val photos: List<AnalyzedPhotoEntity>,
    val totalSizeBytes: Long
)

data class FilterStats(
    val count: Int,
    val totalSizeBytes: Long
)

/**
 * Pure-Kotlin combinable filter engine supporting Normal Gallery mode (no filters),
 * multi-filter AND / OR combinations, and session/reviewed filters.
 */
object PhotoFilterEngine {

    fun matchesFilter(photo: AnalyzedPhotoEntity, filter: SmartFilter): Boolean = when (filter) {
        SmartFilter.MEMES -> photo.memeAnalyzed && photo.isMeme
        SmartFilter.NO_PEOPLE -> photo.isAnalyzed && photo.hasPerson == false
        SmartFilter.SCREENSHOTS -> photo.isScreenshot
        SmartFilter.BLURRY -> photo.isAnalyzed && photo.isBlurry
        SmartFilter.SIMILAR -> !photo.similarGroupId.isNullOrBlank()
    }

    fun filterPhotos(
        allPhotos: List<AnalyzedPhotoEntity>,
        activeFilters: Set<SmartFilter>,
        combineMode: FilterCombineMode = FilterCombineMode.AND,
        onlyNewInLastScan: Boolean = false,
        latestSessionId: Long = 0L,
        hideReviewed: Boolean = false
    ): List<AnalyzedPhotoEntity> {
        return allPhotos
            .asSequence()
            .filter { photo ->
                val passNew = !onlyNewInLastScan ||
                    (latestSessionId > 0L && photo.analysisSessionId == latestSessionId)
                val passReviewed = !hideReviewed || !photo.isReviewed
                if (!passNew || !passReviewed) return@filter false

                if (activeFilters.isEmpty()) {
                    true
                } else {
                    when (combineMode) {
                        FilterCombineMode.AND -> activeFilters.all { matchesFilter(photo, it) }
                        FilterCombineMode.OR -> activeFilters.any { matchesFilter(photo, it) }
                    }
                }
            }
            .sortedWith(
                compareByDescending<AnalyzedPhotoEntity> { it.dateModified }
                    .thenByDescending { it.mediaStoreId }
            )
            .toList()
    }
}

/**
 * Pure-Kotlin helper for grouping similar photos chronologically and applying
 * bulk selection operations (preselect duplicates, invert selection).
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
