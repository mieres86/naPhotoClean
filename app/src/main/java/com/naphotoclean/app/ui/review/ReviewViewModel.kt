package com.naphotoclean.app.ui.review

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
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
    val activeCategory: ReviewCategory = ReviewCategory.SIMILAR,
    val allAnalyzedPhotos: List<AnalyzedPhotoEntity> = emptyList(),
    val latestSessionId: Long = 0L,
    val onlyNewInLastScan: Boolean = false,
    val hideReviewed: Boolean = false,
    val similarGroups: List<SimilarGroupUi> = emptyList(),
    val withoutPeoplePhotos: List<AnalyzedPhotoEntity> = emptyList(),
    val screenshotPhotos: List<AnalyzedPhotoEntity> = emptyList(),
    val blurryPhotos: List<AnalyzedPhotoEntity> = emptyList(),
    val selectedIds: Set<Long> = emptySet(),
    val previewPhoto: AnalyzedPhotoEntity? = null,
    val isReapplyingSettings: Boolean = false,
    val isDeleting: Boolean = false,
    val analyzerConfig: AnalyzerConfig = AnalyzerConfig(),
    val snackbarMessage: String? = null
) {
    val selectedPhotos: List<AnalyzedPhotoEntity>
        get() = allAnalyzedPhotos.filter { it.mediaStoreId in selectedIds }

    val selectedCount: Int
        get() = selectedPhotos.size

    val selectedSizeBytes: Long
        get() = selectedPhotos.sumOf { it.sizeBytes }

    fun statsFor(category: ReviewCategory): CategoryStats = when (category) {
        ReviewCategory.SIMILAR -> CategoryStats(
            count = similarGroups.sumOf { it.photos.size },
            totalSizeBytes = similarGroups.sumOf { it.totalSizeBytes }
        )
        ReviewCategory.NO_PEOPLE -> CategoryStats(
            count = withoutPeoplePhotos.size,
            totalSizeBytes = withoutPeoplePhotos.sumOf { it.sizeBytes }
        )
        ReviewCategory.SCREENSHOTS -> CategoryStats(
            count = screenshotPhotos.size,
            totalSizeBytes = screenshotPhotos.sumOf { it.sizeBytes }
        )
        ReviewCategory.BLURRY -> CategoryStats(
            count = blurryPhotos.size,
            totalSizeBytes = blurryPhotos.sumOf { it.sizeBytes }
        )
    }

    fun visiblePhotoIdsForActiveCategory(): Set<Long> = when (activeCategory) {
        ReviewCategory.SIMILAR -> similarGroups.flatMap { group -> group.photos.map { it.mediaStoreId } }.toSet()
        ReviewCategory.NO_PEOPLE -> withoutPeoplePhotos.mapTo(mutableSetOf()) { it.mediaStoreId }
        ReviewCategory.SCREENSHOTS -> screenshotPhotos.mapTo(mutableSetOf()) { it.mediaStoreId }
        ReviewCategory.BLURRY -> blurryPhotos.mapTo(mutableSetOf()) { it.mediaStoreId }
    }
}

class ReviewViewModel(
    private val analyzedPhotoDao: AnalyzedPhotoDao,
    private val photoAnalysisEngine: PhotoAnalysisEngine,
    private val contentResolver: ContentResolver
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ReviewUiState(analyzerConfig = photoAnalysisEngine.currentConfig())
    )
    val uiState: StateFlow<ReviewUiState> = _uiState.asStateFlow()

    private var activeScopeBuckets: Set<String>? = null
    private var latestRawAnalyzed: List<AnalyzedPhotoEntity> = emptyList()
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
                latestRawAnalyzed = rawPhotos.filter { it.isAnalyzed }
                rebuildFilteredLists()
            }
        }
    }

    private fun rebuildFilteredLists() {
        val current = _uiState.value
        val filtered = latestRawAnalyzed.filter { entity ->
            val passNew = !current.onlyNewInLastScan ||
                (current.latestSessionId > 0L && entity.analysisSessionId == current.latestSessionId)
            val passReviewed = !current.hideReviewed || !entity.isReviewed
            passNew && passReviewed
        }

        val similarGroups = ReviewSelectionHelper.buildSimilarGroups(filtered)
        val withoutPeople = filtered
            .filter { it.hasPerson == false }
            .sortedWith(compareByDescending<AnalyzedPhotoEntity> { it.dateModified }.thenByDescending { it.mediaStoreId })
        val screenshots = filtered
            .filter { it.isScreenshot }
            .sortedWith(compareByDescending<AnalyzedPhotoEntity> { it.dateModified }.thenByDescending { it.mediaStoreId })
        val blurry = filtered
            .filter { it.isBlurry }
            .sortedWith(compareByDescending<AnalyzedPhotoEntity> { it.dateModified }.thenByDescending { it.mediaStoreId })

        val validIds = filtered.mapTo(mutableSetOf()) { it.mediaStoreId }
        _uiState.update { state ->
            state.copy(
                allAnalyzedPhotos = latestRawAnalyzed,
                similarGroups = similarGroups,
                withoutPeoplePhotos = withoutPeople,
                screenshotPhotos = screenshots,
                blurryPhotos = blurry,
                selectedIds = state.selectedIds.filterTo(mutableSetOf()) { it in validIds },
                previewPhoto = state.previewPhoto?.takeIf { it.mediaStoreId in validIds }
            )
        }
    }

    fun toggleOnlyNewInLastScan() {
        _uiState.update { it.copy(onlyNewInLastScan = !it.onlyNewInLastScan) }
        rebuildFilteredLists()
    }

    fun toggleHideReviewed() {
        _uiState.update { it.copy(hideReviewed = !it.hideReviewed) }
        rebuildFilteredLists()
    }

    fun markVisibleUnselectedAsReviewed() {
        val state = _uiState.value
        val toMark = (state.visiblePhotoIdsForActiveCategory() - state.selectedIds).toList()
        if (toMark.isEmpty()) return

        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                toMark.chunked(500).forEach { chunk ->
                    analyzedPhotoDao.markAsReviewed(chunk, true)
                }
            }
            _uiState.update {
                it.copy(
                    snackbarMessage = "${toMark.size} fotos marcadas como conservadas (revisadas)"
                )
            }
        }
    }

    fun markPhotoAsReviewed(mediaStoreId: Long, reviewed: Boolean = true) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                analyzedPhotoDao.markAsReviewed(listOf(mediaStoreId), reviewed)
            }
            _uiState.update {
                it.copy(
                    snackbarMessage = if (reviewed) {
                        "Foto marcada como conservada"
                    } else {
                        "Foto marcada como pendiente de revisar"
                    }
                )
            }
        }
    }

    fun selectCategory(category: ReviewCategory) {
        _uiState.update { it.copy(activeCategory = category) }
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

    fun preselectDuplicates() {
        _uiState.update { current ->
            val duplicates = ReviewSelectionHelper.duplicateIdsExcludingBest(current.similarGroups)
            val allSimilarIds = current.similarGroups.flatMap { g -> g.photos.map { it.mediaStoreId } }.toSet()
            val preservedOtherCategories = current.selectedIds - allSimilarIds
            current.copy(selectedIds = preservedOtherCategories + duplicates)
        }
    }

    fun selectAllInActiveCategory() {
        _uiState.update { current ->
            val visible = current.visiblePhotoIdsForActiveCategory()
            current.copy(selectedIds = current.selectedIds + visible)
        }
    }

    fun deselectAllInActiveCategory() {
        _uiState.update { current ->
            val visible = current.visiblePhotoIdsForActiveCategory()
            current.copy(selectedIds = current.selectedIds - visible)
        }
    }

    fun invertSelectionInActiveCategory() {
        _uiState.update { current ->
            val visible = current.visiblePhotoIdsForActiveCategory()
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

    fun prepareTrashBatch(): List<Uri> {
        val batch = _uiState.value.selectedPhotos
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
            val freedBytes = batch.sumOf { it.sizeBytes }

            withContext(Dispatchers.IO) {
                deletedIds.chunked(500).forEach { chunk ->
                    analyzedPhotoDao.deleteByIds(chunk)
                }
            }

            _uiState.update { current ->
                current.copy(
                    isDeleting = false,
                    selectedIds = current.selectedIds - deletedIds.toSet(),
                    snackbarMessage = "${deletedIds.size} fotos movidas a la papelera · ${StorageFormatter.formatBytes(freedBytes)} liberados"
                )
            }
        }
    }

    fun onTrashRequestCancelled() {
        pendingTrashBatch = emptyList()
    }

    fun deleteSelectedLegacyFallback() {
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

            _uiState.update { current ->
                val message = if (deletedIds.isNotEmpty()) {
                    "${deletedIds.size} fotos eliminadas · ${StorageFormatter.formatBytes(freedBytes)} liberados"
                } else {
                    "No se pudieron eliminar las fotos seleccionadas."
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

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(
        private val analyzedPhotoDao: AnalyzedPhotoDao,
        private val photoAnalysisEngine: PhotoAnalysisEngine,
        private val contentResolver: ContentResolver
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ReviewViewModel(analyzedPhotoDao, photoAnalysisEngine, contentResolver) as T
        }
    }
}
