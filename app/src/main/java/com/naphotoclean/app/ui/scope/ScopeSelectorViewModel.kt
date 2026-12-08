package com.naphotoclean.app.ui.scope

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.naphotoclean.app.data.mediastore.MediaFolder
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.repository.PhotoSyncRepository
import com.naphotoclean.app.data.repository.PhotoSyncResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScopeSelectorUiState(
    val isLoading: Boolean = false,
    val folders: List<MediaFolder> = emptyList(),
    val selectAllGallery: Boolean = true,
    val selectedBucketIds: Set<String> = emptySet(),
    val isSyncing: Boolean = false,
    val lastSyncResult: PhotoSyncResult? = null,
    val errorMessage: String? = null
) {
    val totalPhotosCount: Int
        get() = folders.sumOf { it.photoCount }

    val totalSizeBytes: Long
        get() = folders.sumOf { it.totalSizeBytes }

    val selectedPhotosCount: Int
        get() = if (selectAllGallery) {
            totalPhotosCount
        } else {
            folders.filter { it.bucketId in selectedBucketIds }.sumOf { it.photoCount }
        }

    val selectedSizeBytes: Long
        get() = if (selectAllGallery) {
            totalSizeBytes
        } else {
            folders.filter { it.bucketId in selectedBucketIds }.sumOf { it.totalSizeBytes }
        }

    val canStartAnalysis: Boolean
        get() = !isLoading && !isSyncing && folders.isNotEmpty() &&
            (selectAllGallery || selectedBucketIds.isNotEmpty())
}

class ScopeSelectorViewModel(
    private val mediaStoreRepository: MediaStoreRepository,
    private val photoSyncRepository: PhotoSyncRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScopeSelectorUiState())
    val uiState: StateFlow<ScopeSelectorUiState> = _uiState.asStateFlow()

    fun loadFolders() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                mediaStoreRepository.loadFolders()
            }.onSuccess { folders ->
                _uiState.update { current ->
                    val validSelected = current.selectedBucketIds.filterTo(mutableSetOf()) { id ->
                        folders.any { it.bucketId == id }
                    }
                    current.copy(
                        isLoading = false,
                        folders = folders,
                        selectedBucketIds = validSelected,
                        errorMessage = null
                    )
                }
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = error.localizedMessage ?: "No se pudieron cargar las carpetas."
                    )
                }
            }
        }
    }

    fun toggleAllGallery() {
        _uiState.update { current ->
            val nextAll = !current.selectAllGallery
            current.copy(
                selectAllGallery = nextAll,
                selectedBucketIds = if (nextAll) emptySet() else current.selectedBucketIds,
                lastSyncResult = null
            )
        }
    }

    fun toggleFolder(bucketId: String) {
        _uiState.update { current ->
            val baseSelection = if (current.selectAllGallery) {
                current.folders.mapTo(mutableSetOf()) { it.bucketId }
            } else {
                current.selectedBucketIds.toMutableSet()
            }

            if (!baseSelection.add(bucketId)) {
                baseSelection.remove(bucketId)
            }

            val allSelected = current.folders.isNotEmpty() &&
                baseSelection.size == current.folders.size

            current.copy(
                selectAllGallery = allSelected,
                selectedBucketIds = if (allSelected) emptySet() else baseSelection,
                lastSyncResult = null
            )
        }
    }

    /**
     * Synchronizes the selected scope with Room cache and triggers [onAnalysisReady]
     * hook for Phase 3 (AI & similarity engine).
     */
    fun analyzeSelection(
        onAnalysisReady: (bucketIds: Set<String>?, syncResult: PhotoSyncResult) -> Unit = { _, _ -> }
    ) {
        val state = _uiState.value
        if (!state.canStartAnalysis) return

        val scopeBuckets: Set<String>? = if (state.selectAllGallery) null else state.selectedBucketIds

        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true, errorMessage = null) }
            runCatching {
                photoSyncRepository.syncScope(scopeBuckets)
            }.onSuccess { syncResult ->
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        lastSyncResult = syncResult
                    )
                }
                onAnalysisReady(scopeBuckets, syncResult)
            }.onFailure { error ->
                _uiState.update {
                    it.copy(
                        isSyncing = false,
                        errorMessage = error.localizedMessage ?: "Error al sincronizar la galería."
                    )
                }
            }
        }
    }

    fun dismissSyncSummary() {
        _uiState.update { it.copy(lastSyncResult = null) }
    }

    class Factory(
        private val mediaStoreRepository: MediaStoreRepository,
        private val photoSyncRepository: PhotoSyncRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ScopeSelectorViewModel(mediaStoreRepository, photoSyncRepository) as T
        }
    }
}
