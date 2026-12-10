package com.naphotoclean.app.ui.review

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.local.entity.MediaType
import com.naphotoclean.app.data.repository.PhotoSyncRepository
import com.naphotoclean.app.domain.analyzer.AnalysisProgress
import com.naphotoclean.app.domain.analyzer.AnalyzerConfig
import com.naphotoclean.app.domain.analyzer.PhotoAnalysisEngine
import com.naphotoclean.app.util.StorageFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ReviewUiState(
    val allScopePhotos: List<AnalyzedPhotoEntity> = emptyList(),
    val query: GalleryFilterQuery = GalleryFilterQuery(),
    val latestSessionId: Long = 0L,
    val visiblePhotos: List<AnalyzedPhotoEntity> = emptyList(),
    val visibleSimilarGroups: List<SimilarGroupUi> = emptyList(),
    val filterStats: Map<SmartFilter, FilterStats> = emptyMap(),
    val pendingAnalysisCount: Int = 0,
    val isSyncingInitialGallery: Boolean = false,
    val selectedIds: Set<Long> = emptySet(),
    val previewPhoto: AnalyzedPhotoEntity? = null,
    val comparePair: Pair<AnalyzedPhotoEntity, AnalyzedPhotoEntity>? = null,
    val isReapplyingSettings: Boolean = false,
    val isDeleting: Boolean = false,
    val analyzerConfig: AnalyzerConfig = AnalyzerConfig(),
    val snackbarMessage: String? = null
) {
    val isSimilarGroupedMode: Boolean
        get() = SmartFilter.SIMILAR in query.smartFilters

    val hasAnyFilterActive: Boolean
        get() = query.hasAnyFilter

    val visibleTotalSizeBytes: Long
        get() = visiblePhotos.sumOf { it.sizeBytes }

    val selectedPhotos: List<AnalyzedPhotoEntity>
        get() = allScopePhotos.filter { it.mediaStoreId in selectedIds }

    val selectedCount: Int
        get() = selectedPhotos.size

    val selectedSizeBytes: Long
        get() = selectedPhotos.sumOf { it.sizeBytes }

    fun statsFor(filter: SmartFilter): FilterStats =
        filterStats[filter] ?: FilterStats(0, 0L)

    fun visiblePhotoIds(): Set<Long> = if (isSimilarGroupedMode) {
        visibleSimilarGroups.flatMap { group -> group.photos.map { it.mediaStoreId } }.toSet()
    } else {
        visiblePhotos.mapTo(mutableSetOf()) { it.mediaStoreId }
    }
}

class ReviewViewModel(
    private val analyzedPhotoDao: AnalyzedPhotoDao,
    private val photoSyncRepository: PhotoSyncRepository,
    private val photoAnalysisEngine: PhotoAnalysisEngine,
    private val contentResolver: ContentResolver
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReviewUiState(analyzerConfig = photoAnalysisEngine.currentConfig())
    )
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    val analysisProgress: StateFlow<AnalysisProgress> = photoAnalysisEngine.progress

    private var activeScopeBuckets: Set<String>? = null
    private var latestRawPhotos: List<AnalyzedPhotoEntity> = emptyList()
    private var observeJob: Job? = null
    private var pendingTrashBatch: List<AnalyzedPhotoEntity> = emptyList()

    fun bindScope(bucketIds: Set<String>?, sessionId: Long = 0L) {
        val normalized = bucketIds?.filter { it.isNotBlank() }?.toSet().orEmpty()
        activeScopeBuckets = if (normalized.isEmpty()) null else normalized

        if (sessionId > 0L) {
            _uiState.update { it.copy(latestSessionId = sessionId) }
        }

        observeJob?.cancel()
        observeJob = viewModelScope.launch {
            val flow = if (normalized.isEmpty()) {
                analyzedPhotoDao.observeAll()
            } else {
                analyzedPhotoDao.observeByBuckets(normalized.toList())
            }

            flow.collect { rawPhotos ->
                latestRawPhotos = rawPhotos
                rebuildFilteredState()
            }
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingInitialGallery = true) }
            runCatching {
                photoSyncRepository.syncScope(activeScopeBuckets)
            }
            _uiState.update { it.copy(isSyncingInitialGallery = false) }
        }
    }

    private fun rebuildFilteredState() {
        val current = _uiState.value
        val config = current.analyzerConfig
        val heavyBytes = config.heavyVideoMb.toLong() * 1024L * 1024L
        val nonProtected = latestRawPhotos.filter { !it.isProtected }

        val stats = SmartFilter.entries.associateWith { filter ->
            val matching = nonProtected.filter {
                PhotoFilterEngine.matchesSmartFilter(it, filter, heavyBytes, config.shortVideoMaxMs)
            }
            FilterStats(
                count = matching.size,
                totalSizeBytes = matching.sumOf { it.sizeBytes }
            )
        }

        val visible = PhotoFilterEngine.filterPhotos(
            allPhotos = latestRawPhotos,
            query = current.query,
            latestSessionId = current.latestSessionId,
            heavyVideoMb = config.heavyVideoMb,
            shortVideoMaxMs = config.shortVideoMaxMs
        )

        val groups = if (SmartFilter.SIMILAR in current.query.smartFilters) {
            ReviewSelectionHelper.buildSimilarGroups(visible)
        } else {
            emptyList()
        }

        val pendingCount = latestRawPhotos.count {
            it.mediaType == MediaType.PHOTO && (!it.isAnalyzed || !it.memeAnalyzed)
        }
        val allValidIds = latestRawPhotos.mapTo(mutableSetOf()) { it.mediaStoreId }

        _uiState.update { state ->
            state.copy(
                allScopePhotos = latestRawPhotos,
                visiblePhotos = visible,
                visibleSimilarGroups = groups,
                filterStats = stats,
                pendingAnalysisCount = pendingCount,
                selectedIds = state.selectedIds.filterTo(mutableSetOf()) { it in allValidIds },
                previewPhoto = state.previewPhoto?.takeIf { it.mediaStoreId in allValidIds }
            )
        }
    }

    fun applyFilterQuery(newQuery: GalleryFilterQuery) {
        val needsAi = newQuery.smartFilters.any {
            it != SmartFilter.HEAVY_VIDEOS && it != SmartFilter.SHORT_VIDEOS && it != SmartFilter.SCREENSHOTS
        }
        _uiState.update { it.copy(query = newQuery) }
        rebuildFilteredState()

        if (needsAi && _uiState.value.pendingAnalysisCount > 0 && !analysisProgress.value.isRunning) {
            startBackgroundAnalysis()
        }
    }

    fun removeMediaTypeFilter(type: MediaTypeFilter) {
        val current = _uiState.value.query
        applyFilterQuery(current.copy(mediaTypes = current.mediaTypes - type))
    }

    fun removeSmartFilter(filter: SmartFilter) {
        val current = _uiState.value.query
        applyFilterQuery(current.copy(smartFilters = current.smartFilters - filter))
    }

    fun clearMinSizeFilter() {
        applyFilterQuery(_uiState.value.query.copy(minSize = MinSizeFilter.NONE))
    }

    fun clearMinAgeFilter() {
        applyFilterQuery(_uiState.value.query.copy(minAge = MinAgeFilter.NONE))
    }

    fun clearOnlyNewFilter() {
        applyFilterQuery(_uiState.value.query.copy(onlyNewInLastScan = false))
    }

    fun clearHideReviewedFilter() {
        applyFilterQuery(_uiState.value.query.copy(hideReviewed = false))
    }

    fun setSortOrder(order: SortOrder) {
        applyFilterQuery(_uiState.value.query.copy(sortOrder = order))
    }

    fun clearAllFilters() {
        val keepSort = _uiState.value.query.sortOrder
        applyFilterQuery(GalleryFilterQuery(sortOrder = keepSort))
    }

    fun startBackgroundAnalysis() {
        if (analysisProgress.value.isRunning) return
        photoAnalysisEngine.startAnalysis(activeScopeBuckets) { completed ->
            if (completed.latestSessionId > 0L) {
                _uiState.update { it.copy(latestSessionId = completed.latestSessionId) }
            }
        }
    }

    fun cancelBackgroundAnalysis() {
        photoAnalysisEngine.cancel()
    }

    fun markVisibleUnselectedAsReviewed() {
        val state = _uiState.value
        val toMark = (state.visiblePhotoIds() - state.selectedIds).toList()
        if (toMark.isEmpty()) return

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                toMark.chunked(500).forEach { chunk ->
                    analyzedPhotoDao.markAsReviewed(chunk, true)
                }
            }
            _uiState.update {
                it.copy(snackbarMessage = "${toMark.size} elementos marcados como conservados")
            }
        }
    }

    fun setProtected(mediaStoreId: Long, isProtected: Boolean) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                analyzedPhotoDao.setProtected(listOf(mediaStoreId), isProtected)
            }
            _uiState.update { current ->
                current.copy(
                    selectedIds = if (isProtected) current.selectedIds - mediaStoreId else current.selectedIds,
                    snackbarMessage = if (isProtected) {
                        "Elemento protegido (añadido a lista blanca)"
                    } else {
                        "Protección retirada"
                    }
                )
            }
        }
    }

    fun openComparePair(first: AnalyzedPhotoEntity, second: AnalyzedPhotoEntity) {
        _uiState.update { it.copy(comparePair = first to second) }
    }

    fun closeComparePair() {
        _uiState.update { it.copy(comparePair = null) }
    }

    fun togglePhotoSelection(mediaStoreId: Long) {
        _uiState.update { current ->
            val next = current.selectedIds.toMutableSet()
            if (!next.add(mediaStoreId)) {
                next.remove(mediaStoreId)
            }
            current.copy(selectedIds = next)
        }
    }

    fun selectSingleForTrash(mediaStoreId: Long) {
        _uiState.update { current ->
            current.copy(selectedIds = current.selectedIds + mediaStoreId)
        }
    }

    fun preselectDuplicates() {
        _uiState.update { current ->
            val duplicates = ReviewSelectionHelper.duplicateIdsExcludingBest(current.visibleSimilarGroups)
            val allSimilarIds = current.visibleSimilarGroups.flatMap { g -> g.photos.map { it.mediaStoreId } }.toSet()
            val preservedOthers = current.selectedIds - allSimilarIds
            current.copy(selectedIds = preservedOthers + duplicates)
        }
    }

    fun selectAllVisible() {
        _uiState.update { current ->
            val visible = current.visiblePhotoIds()
            current.copy(selectedIds = current.selectedIds + visible)
        }
    }

    fun deselectAllVisible() {
        _uiState.update { current ->
            val visible = current.visiblePhotoIds()
            current.copy(selectedIds = current.selectedIds - visible)
        }
    }

    fun invertSelectionVisible() {
        _uiState.update { current ->
            val visible = current.visiblePhotoIds()
            current.copy(
                selectedIds = ReviewSelectionHelper.invertSelection(current.selectedIds, visible)
            )
        }
    }

    fun openPreview(photo: AnalyzedPhotoEntity) {
        _uiState.update { it.copy(previewPhoto = photo) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewPhoto = null) }
    }

    fun prepareTrashBatch(overrideIds: Set<Long>? = null): List<Uri> {
        val batch = if (overrideIds != null) {
            _uiState.value.allScopePhotos.filter { it.mediaStoreId in overrideIds }
        } else {
            _uiState.value.selectedPhotos
        }
        pendingTrashBatch = batch
        return batch.map { Uri.parse(it.contentUri) }
    }

    fun onTrashRequestConfirmed(onBytesFreed: (Long, Int) -> Unit = { _, _ -> }) {
        val batch = pendingTrashBatch
        pendingTrashBatch = emptyList()
        if (batch.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val deletedIds = batch.map { it.mediaStoreId }
            val freedBytes = batch.sumOf { it.sizeBytes }

            withContext(Dispatchers.IO) {
                deletedIds.chunked(500).forEach { chunk ->
                    analyzedPhotoDao.deleteByIds(chunk)
                }
            }
            onBytesFreed(freedBytes, deletedIds.size)

            _uiState.update { current ->
                current.copy(
                    isDeleting = false,
                    selectedIds = current.selectedIds - deletedIds.toSet(),
                    snackbarMessage = "${deletedIds.size} elementos movidos a la papelera · ${StorageFormatter.formatBytes(freedBytes)} liberados"
                )
            }
        }
    }

    fun onTrashRequestCancelled() {
        pendingTrashBatch = emptyList()
    }

    fun deleteSelectedLegacyFallback(onBytesFreed: (Long, Int) -> Unit = { _, _ -> }) {
        val batch = _uiState.value.selectedPhotos
        if (batch.isEmpty()) return

        viewModelScope.launch {
            _uiState.update { it.copy(isDeleting = true) }
            val deletedIds = mutableListOf<Long>()
            var freedBytes = 0L

            withContext(Dispatchers.IO) {
                for (photo in batch) {
                    val rows = runCatching {
                        contentResolver.delete(Uri.parse(photo.contentUri), null, null)
                    }.getOrDefault(0)
                    if (rows > 0) {
                        deletedIds += photo.mediaStoreId
                        freedBytes += photo.sizeBytes
                    }
                }
                if (deletedIds.isNotEmpty()) {
                    deletedIds.chunked(500).forEach { chunk ->
                        analyzedPhotoDao.deleteByIds(chunk)
                    }
                }
            }
            if (deletedIds.isNotEmpty()) {
                onBytesFreed(freedBytes, deletedIds.size)
            }

            _uiState.update { current ->
                val message = if (deletedIds.isNotEmpty()) {
                    "${deletedIds.size} elementos eliminados · ${StorageFormatter.formatBytes(freedBytes)} liberados"
                } else {
                    "No se pudieron eliminar los elementos seleccionados."
                }
                current.copy(
                    isDeleting = false,
                    selectedIds = current.selectedIds - deletedIds.toSet(),
                    snackbarMessage = message
                )
            }
        }
    }

    fun applyAnalyzerSettings(newConfig: AnalyzerConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isReapplyingSettings = true) }
            runCatching {
                photoAnalysisEngine.reapplyThresholds(activeScopeBuckets, newConfig)
            }.onSuccess {
                _uiState.update {
                    it.copy(
                        isReapplyingSettings = false,
                        analyzerConfig = newConfig,
                        snackbarMessage = "Ajustes aplicados sobre la caché local"
                    )
                }
                rebuildFilteredState()
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isReapplyingSettings = false,
                        snackbarMessage = error.localizedMessage ?: "Error al reaplicar ajustes"
                    )
                }
            }
        }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(
        private val analyzedPhotoDao: AnalyzedPhotoDao,
        private val photoSyncRepository: PhotoSyncRepository,
        private val photoAnalysisEngine: PhotoAnalysisEngine,
        private val contentResolver: ContentResolver
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReviewViewModel(
                analyzedPhotoDao = analyzedPhotoDao,
                photoSyncRepository = photoSyncRepository,
                photoAnalysisEngine = photoAnalysisEngine,
                contentResolver = contentResolver
            ) as T
        }
    }
}
