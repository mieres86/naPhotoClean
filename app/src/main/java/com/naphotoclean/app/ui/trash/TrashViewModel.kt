package com.naphotoclean.app.ui.trash

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.mediastore.TrashedPhotoItem
import com.naphotoclean.app.data.preferences.TrashRetentionCalculator
import com.naphotoclean.app.data.preferences.TrashRetentionPreferences
import com.naphotoclean.app.util.StorageFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrashedPhotoUi(
    val item: TrashedPhotoItem,
    val daysRemaining: Int,
    val isExpiredForRetention: Boolean
)

enum class TrashPendingAction {
    NONE,
    RESTORE,
    DELETE_PERMANENTLY
}

data class TrashUiState(
    val isLoading: Boolean = false,
    val items: List<TrashedPhotoUi> = emptyList(),
    val selectedIds: Set<Long> = emptySet(),
    val retentionDays: Int = TrashRetentionCalculator.ANDROID_DEFAULT_TRASH_DAYS,
    val previewItem: TrashedPhotoUi? = null,
    val snackbarMessage: String? = null,
    val errorMessage: String? = null
) {
    val expiredItems: List<TrashedPhotoUi>
        get() = items.filter { it.isExpiredForRetention }

    val selectedItems: List<TrashedPhotoUi>
        get() = items.filter { it.item.mediaStoreId in selectedIds }

    val selectedCount: Int
        get() = selectedItems.size

    val selectedSizeBytes: Long
        get() = selectedItems.sumOf { it.item.sizeBytes }

    val totalSizeBytes: Long
        get() = items.sumOf { it.item.sizeBytes }
}

class TrashViewModel(
    private val mediaStoreRepository: MediaStoreRepository,
    private val retentionPreferences: TrashRetentionPreferences
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        TrashUiState(retentionDays = retentionPreferences.getRetentionDays())
    )
    val uiState: StateFlow<TrashUiState> = _uiState.asStateFlow()

    private var rawItems: List<TrashedPhotoItem> = emptyList()
    private var pendingAction: TrashPendingAction = TrashPendingAction.NONE
    private var pendingBatch: List<TrashedPhotoItem> = emptyList()

    fun loadTrashedPhotos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                mediaStoreRepository.queryTrashedPhotos()
            }.onSuccess { list ->
                rawItems = list
                rebuildUiItems()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = err.localizedMessage ?: "No se pudo leer la papelera."
                    )
                }
            }
        }
    }

    private fun rebuildUiItems() {
        val retentionDays = retentionPreferences.getRetentionDays()
        val nowSec = System.currentTimeMillis() / 1000L
        val mapped = rawItems.map { item ->
            val trashedAt = TrashRetentionCalculator.estimateTrashedAtSeconds(
                dateExpiresSeconds = item.dateExpires,
                dateModifiedSeconds = item.dateModified
            )
            val remaining = TrashRetentionCalculator.daysRemainingForRetention(
                trashedAtSeconds = trashedAt,
                retentionDays = retentionDays,
                nowSeconds = nowSec
            )
            TrashedPhotoUi(
                item = item,
                daysRemaining = remaining,
                isExpiredForRetention = remaining == 0
            )
        }
        val validIds = mapped.mapTo(mutableSetOf()) { it.item.mediaStoreId }
        _uiState.update { current ->
            current.copy(
                isLoading = false,
                items = mapped,
                retentionDays = retentionDays,
                selectedIds = current.selectedIds.filterTo(mutableSetOf()) { it in validIds },
                previewItem = current.previewItem?.takeIf { it.item.mediaStoreId in validIds }
            )
        }
    }

    fun updateRetentionDays(days: Int) {
        retentionPreferences.setRetentionDays(days)
        rebuildUiItems()
        _uiState.update {
            it.copy(
                snackbarMessage = "Retención configurada en ${retentionPreferences.getRetentionDays()} días"
            )
        }
    }

    fun toggleSelection(mediaStoreId: Long) {
        _uiState.update { current ->
            val next = current.selectedIds.toMutableSet()
            if (!next.add(mediaStoreId)) next.remove(mediaStoreId)
            current.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _uiState.update { current ->
            current.copy(selectedIds = current.items.mapTo(mutableSetOf()) { it.item.mediaStoreId })
        }
    }

    fun deselectAll() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun openPreview(item: TrashedPhotoUi) {
        _uiState.update { it.copy(previewItem = item) }
    }

    fun closePreview() {
        _uiState.update { it.copy(previewItem = null) }
    }

    fun prepareRestoreSelected(): List<Uri> {
        val batch = _uiState.value.selectedItems.map { it.item }
        pendingBatch = batch
        pendingAction = TrashPendingAction.RESTORE
        return batch.map { Uri.parse(it.contentUri) }
    }

    fun prepareDeleteSelected(): List<Uri> {
        val batch = _uiState.value.selectedItems.map { it.item }
        pendingBatch = batch
        pendingAction = TrashPendingAction.DELETE_PERMANENTLY
        return batch.map { Uri.parse(it.contentUri) }
    }

    fun prepareDeleteExpired(): List<Uri> {
        val batch = _uiState.value.expiredItems.map { it.item }
        pendingBatch = batch
        pendingAction = TrashPendingAction.DELETE_PERMANENTLY
        return batch.map { Uri.parse(it.contentUri) }
    }

    fun prepareEmptyTrash(): List<Uri> {
        val batch = _uiState.value.items.map { it.item }
        pendingBatch = batch
        pendingAction = TrashPendingAction.DELETE_PERMANENTLY
        return batch.map { Uri.parse(it.contentUri) }
    }

    fun onSystemActionConfirmed() {
        val batch = pendingBatch
        val action = pendingAction
        pendingBatch = emptyList()
        pendingAction = TrashPendingAction.NONE

        if (batch.isEmpty()) return
        val totalBytes = batch.sumOf { it.sizeBytes }
        val message = when (action) {
            TrashPendingAction.RESTORE -> "${batch.size} fotos restauradas a tu galería"
            TrashPendingAction.DELETE_PERMANENTLY ->
                "${batch.size} fotos borradas definitivamente · ${StorageFormatter.formatBytes(totalBytes)} liberados"
            TrashPendingAction.NONE -> null
        }

        _uiState.update { it.copy(selectedIds = emptySet(), snackbarMessage = message) }
        loadTrashedPhotos()
    }

    fun onSystemActionCancelled() {
        pendingBatch = emptyList()
        pendingAction = TrashPendingAction.NONE
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(
        private val mediaStoreRepository: MediaStoreRepository,
        private val retentionPreferences: TrashRetentionPreferences
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return TrashViewModel(mediaStoreRepository, retentionPreferences) as T
        }
    }
}
