package com.naphotoclean.app.ui.review

import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.local.entity.MediaType

enum class MediaTypeFilter(val label: String) {
    PHOTOS("Fotos"),
    VIDEOS("Vídeos")
}

enum class SmartFilter(val label: String) {
    MEMES("Memes"),
    NO_PEOPLE("Sin personas"),
    SCREENSHOTS("Capturas"),
    BLURRY("Borrosas"),
    SIMILAR("Similares"),
    DOCUMENTS("Documentos/Tickets"),
    DARK("Oscuras/Bolsillo"),
    HEAVY_VIDEOS("Vídeos pesados"),
    SHORT_VIDEOS("Vídeos cortos (<2s)")
}

enum class MinSizeFilter(val label: String, val minBytes: Long) {
    NONE("Cualquier peso", 0L),
    OVER_5_MB(">5 MB", 5L * 1024L * 1024L),
    OVER_20_MB(">20 MB", 20L * 1024L * 1024L),
    OVER_50_MB(">50 MB", 50L * 1024L * 1024L)
}

enum class MinAgeFilter(val label: String, val minAgeSeconds: Long) {
    NONE("Cualquier fecha", 0L),
    OVER_6_MONTHS(">6 meses", 180L * 86_400L),
    OVER_1_YEAR(">1 año", 365L * 86_400L)
}

enum class SortOrder(val label: String) {
    NEWEST_FIRST("Más recientes"),
    OLDEST_FIRST("Más antiguas"),
    LARGEST_FIRST("Mayor tamaño")
}

enum class FilterCombineMode(val label: String) {
    AND("Cumplir todos (Y)"),
    OR("Cualquiera (O)")
}

data class GalleryFilterQuery(
    val mediaTypes: Set<MediaTypeFilter> = emptySet(),
    val smartFilters: Set<SmartFilter> = emptySet(),
    val minSize: MinSizeFilter = MinSizeFilter.NONE,
    val minAge: MinAgeFilter = MinAgeFilter.NONE,
    val combineMode: FilterCombineMode = FilterCombineMode.AND,
    val sortOrder: SortOrder = SortOrder.NEWEST_FIRST,
    val onlyNewInLastScan: Boolean = false,
    val hideReviewed: Boolean = false,
    val excludeProtected: Boolean = true
) {
    val activeFilterCount: Int
        get() = mediaTypes.size +
            smartFilters.size +
            (if (minSize != MinSizeFilter.NONE) 1 else 0) +
            (if (minAge != MinAgeFilter.NONE) 1 else 0) +
            (if (onlyNewInLastScan) 1 else 0) +
            (if (hideReviewed) 1 else 0)

    val hasAnyFilter: Boolean
        get() = activeFilterCount > 0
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
 * Pure-Kotlin combinable filter and sorting engine supporting Photos/Videos,
 * smart AI filters (AND/OR), size/age constraints, whitelist exclusion, and sort order.
 */
object PhotoFilterEngine {

    fun matchesSmartFilter(
        photo: AnalyzedPhotoEntity,
        filter: SmartFilter,
        heavyVideoBytes: Long = 50L * 1024L * 1024L,
        shortVideoMaxMs: Long = 2_000L
    ): Boolean = when (filter) {
        SmartFilter.MEMES -> photo.mediaType == MediaType.PHOTO && photo.memeAnalyzed && photo.isMeme
        SmartFilter.NO_PEOPLE -> photo.mediaType == MediaType.PHOTO && photo.isAnalyzed && photo.hasPerson == false
        SmartFilter.SCREENSHOTS -> photo.mediaType == MediaType.PHOTO && photo.isScreenshot
        SmartFilter.BLURRY -> photo.mediaType == MediaType.PHOTO && photo.isAnalyzed && photo.isBlurry
        SmartFilter.SIMILAR -> photo.mediaType == MediaType.PHOTO && !photo.similarGroupId.isNullOrBlank()
        SmartFilter.DOCUMENTS -> photo.mediaType == MediaType.PHOTO && photo.memeAnalyzed && photo.isDocument
        SmartFilter.DARK -> photo.mediaType == MediaType.PHOTO && photo.isDark
        SmartFilter.HEAVY_VIDEOS -> photo.mediaType == MediaType.VIDEO && photo.sizeBytes >= heavyVideoBytes
        SmartFilter.SHORT_VIDEOS -> photo.mediaType == MediaType.VIDEO && photo.durationMs in 1L..shortVideoMaxMs
    }

    fun filterPhotos(
        allPhotos: List<AnalyzedPhotoEntity>,
        query: GalleryFilterQuery,
        latestSessionId: Long = 0L,
        heavyVideoMb: Int = 50,
        shortVideoMaxMs: Long = 2_000L,
        nowSeconds: Long = System.currentTimeMillis() / 1000L
    ): List<AnalyzedPhotoEntity> {
        val heavyVideoBytes = heavyVideoMb.coerceAtLeast(1).toLong() * 1024L * 1024L

        val filtered = allPhotos.asSequence().filter { item ->
            if (query.excludeProtected && item.isProtected) return@filter false

            if (query.onlyNewInLastScan && latestSessionId > 0L && item.analysisSessionId != latestSessionId) {
                return@filter false
            }
            if (query.hideReviewed && item.isReviewed) return@filter false

            if (query.mediaTypes.isNotEmpty()) {
                val itemType = if (item.mediaType == MediaType.VIDEO) {
                    MediaTypeFilter.VIDEOS
                } else {
                    MediaTypeFilter.PHOTOS
                }
                if (itemType !in query.mediaTypes) return@filter false
            }

            if (query.minSize != MinSizeFilter.NONE && item.sizeBytes < query.minSize.minBytes) {
                return@filter false
            }

            if (query.minAge != MinAgeFilter.NONE) {
                val itemSec = if (item.dateTaken > 0L) item.dateTaken / 1000L else item.dateModified
                if (nowSeconds - itemSec < query.minAge.minAgeSeconds) return@filter false
            }

            if (query.smartFilters.isNotEmpty()) {
                val passesSmart = when (query.combineMode) {
                    FilterCombineMode.AND -> query.smartFilters.all {
                        matchesSmartFilter(item, it, heavyVideoBytes, shortVideoMaxMs)
                    }
                    FilterCombineMode.OR -> query.smartFilters.any {
                        matchesSmartFilter(item, it, heavyVideoBytes, shortVideoMaxMs)
                    }
                }
                if (!passesSmart) return@filter false
            }

            true
        }

        val sorted = when (query.sortOrder) {
            SortOrder.NEWEST_FIRST -> filtered.sortedWith(
                compareByDescending<AnalyzedPhotoEntity> { it.dateModified }
                    .thenByDescending { it.mediaStoreId }
            )
            SortOrder.OLDEST_FIRST -> filtered.sortedWith(
                compareBy<AnalyzedPhotoEntity> { it.dateModified }
                    .thenBy { it.mediaStoreId }
            )
            SortOrder.LARGEST_FIRST -> filtered.sortedWith(
                compareByDescending<AnalyzedPhotoEntity> { it.sizeBytes }
                    .thenByDescending { it.dateModified }
            )
        }
        return sorted.toList()
    }

    /**
     * Backward-compatible overload used by existing unit tests.
     */
    fun filterPhotos(
        allPhotos: List<AnalyzedPhotoEntity>,
        activeFilters: Set<SmartFilter>,
        combineMode: FilterCombineMode = FilterCombineMode.AND,
        onlyNewInLastScan: Boolean = false,
        latestSessionId: Long = 0L,
        hideReviewed: Boolean = false
    ): List<AnalyzedPhotoEntity> {
        return filterPhotos(
            allPhotos = allPhotos,
            query = GalleryFilterQuery(
                smartFilters = activeFilters,
                combineMode = combineMode,
                onlyNewInLastScan = onlyNewInLastScan,
                hideReviewed = hideReviewed
            ),
            latestSessionId = latestSessionId
        )
    }
}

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

    fun formatDuration(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return if (minutes > 0L) {
            String.format("%d:%02d", minutes, seconds)
        } else {
            String.format("0:%02d", seconds)
        }
    }
}
