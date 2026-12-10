package com.naphotoclean.app.ui.review

import android.app.Activity
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Compare
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Swipe
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.data.local.entity.MediaType
import com.naphotoclean.app.domain.analyzer.AnalysisProgress
import com.naphotoclean.app.util.StorageFormatter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    viewModel: ReviewViewModel,
    onOpenSimilarSearch: (initialPhotoUri: String?) -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onOpenSwipeMode: () -> Unit = {},
    onOpenProtectedList: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onCompressSelected: (List<AnalyzedPhotoEntity>) -> Unit = {},
    onBytesFreed: (Long, Int) -> Unit = { _, _ -> },
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.analysisProgress.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showFilterSheet by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showLegacyDeleteConfirm by remember { mutableStateOf(false) }

    val trashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onTrashRequestConfirmed(onBytesFreed)
        } else {
            viewModel.onTrashRequestCancelled()
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeSnackbar()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (uiState.hasAnyFilterActive) "Galería filtrada" else "Galería",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${uiState.visiblePhotos.size} · ${StorageFormatter.formatBytes(uiState.visibleTotalSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                },
                actions = {
                    // Filters button with numeric badge
                    IconButton(onClick = { showFilterSheet = true }) {
                        BadgedBox(
                            badge = {
                                if (uiState.query.activeFilterCount > 0) {
                                    Badge { Text(text = "${uiState.query.activeFilterCount}") }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FilterList,
                                contentDescription = "Filtros"
                            )
                        }
                    }

                    // Sort dropdown
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Sort,
                                contentDescription = "Ordenar"
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { showSortMenu = false }
                        ) {
                            SortOrder.entries.forEach { order ->
                                DropdownMenuItem(
                                    text = { Text(text = order.label) },
                                    trailingIcon = if (uiState.query.sortOrder == order) {
                                        {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        showSortMenu = false
                                        viewModel.setSortOrder(order)
                                    }
                                )
                            }
                        }
                    }

                    // Swipe Mode button
                    IconButton(
                        onClick = onOpenSwipeMode,
                        enabled = uiState.visiblePhotos.isNotEmpty()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Swipe,
                            contentDescription = "Modo Swipe"
                        )
                    }

                    // Overflow menu ⋮
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Outlined.MoreVert,
                                contentDescription = "Más opciones"
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Seleccionar todo") },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.selectAllVisible()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Deseleccionar") },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.deselectAllVisible()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Invertir selección") },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.invertSelectionVisible()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Guardar visibles (revisadas)") },
                                onClick = {
                                    showOverflowMenu = false
                                    viewModel.markVisibleUnselectedAsReviewed()
                                }
                            )
                            if (uiState.selectedPhotos.any { it.mediaType == MediaType.PHOTO }) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("Comprimir selección") },
                                    onClick = {
                                        showOverflowMenu = false
                                        onCompressSelected(
                                            uiState.selectedPhotos.filter { it.mediaType == MediaType.PHOTO }
                                        )
                                    }
                                )
                            }
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Buscar similares a una foto") },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSimilarSearch(null)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ver protegidas (lista blanca)") },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenProtectedList()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Papelera") },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenTrash()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Ajustes") },
                                onClick = {
                                    showOverflowMenu = false
                                    onOpenSettings()
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (uiState.selectedCount > 0) {
                TrashBottomBar(
                    selectedCount = uiState.selectedCount,
                    selectedSizeBytes = uiState.selectedSizeBytes,
                    isDeleting = uiState.isDeleting,
                    onMoveToTrash = {
                        val uris = viewModel.prepareTrashBatch()
                        if (uris.isEmpty()) return@TrashBottomBar
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            val pendingIntent = MediaStore.createTrashRequest(
                                context.contentResolver,
                                uris,
                                true
                            )
                            trashLauncher.launch(
                                IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                            )
                        } else {
                            showLegacyDeleteConfirm = true
                        }
                    }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isReapplyingSettings || uiState.isSyncingInitialGallery) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Discrete non-blocking analysis banner
            if (analysisProgress.isRunning || uiState.pendingAnalysisCount > 0) {
                BackgroundAnalysisBanner(
                    progress = analysisProgress,
                    pendingCount = uiState.pendingAnalysisCount,
                    onStartAnalysis = viewModel::startBackgroundAnalysis,
                    onCancelAnalysis = viewModel::cancelBackgroundAnalysis
                )
            }

            // Active-only filter chips bar (clean, zero clutter)
            if (uiState.hasAnyFilterActive) {
                ActiveFiltersBar(
                    query = uiState.query,
                    onRemoveMediaType = viewModel::removeMediaTypeFilter,
                    onRemoveSmartFilter = viewModel::removeSmartFilter,
                    onClearMinSize = viewModel::clearMinSizeFilter,
                    onClearMinAge = viewModel::clearMinAgeFilter,
                    onClearOnlyNew = viewModel::clearOnlyNewFilter,
                    onClearHideReviewed = viewModel::clearHideReviewedFilter,
                    onClearAll = viewModel::clearAllFilters
                )
            }

            // Preselect duplicates button when Similar filter is active
            if (uiState.isSimilarGroupedMode && uiState.visibleSimilarGroups.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AssistChip(
                        onClick = viewModel::preselectDuplicates,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        label = { Text(text = "Preseleccionar duplicados") }
                    )
                }
            }

            HorizontalDivider()

            if (uiState.isSimilarGroupedMode) {
                SimilarGroupsContent(
                    groups = uiState.visibleSimilarGroups,
                    selectedIds = uiState.selectedIds,
                    showMemeBadge = SmartFilter.MEMES in uiState.query.smartFilters,
                    onToggleSelect = viewModel::togglePhotoSelection,
                    onPreviewPhoto = viewModel::openPreview,
                    onCompareTwo = viewModel::openComparePair,
                    onProtectPhoto = { viewModel.setProtected(it.mediaStoreId, true) }
                )
            } else {
                CategoryPhotoGrid(
                    photos = uiState.visiblePhotos,
                    selectedIds = uiState.selectedIds,
                    showMemeBadge = SmartFilter.MEMES in uiState.query.smartFilters,
                    emptyText = if (uiState.hasAnyFilterActive) {
                        if (analysisProgress.isRunning) {
                            "Analizando en segundo plano… los resultados aparecerán aquí automáticamente."
                        } else {
                            "No hay elementos que cumplan los filtros activos."
                        }
                    } else {
                        "No hay fotos ni vídeos en las carpetas seleccionadas."
                    },
                    onToggleSelect = viewModel::togglePhotoSelection,
                    onPreviewPhoto = viewModel::openPreview
                )
            }
        }
    }

    if (showFilterSheet) {
        FiltersBottomSheet(
            initialQuery = uiState.query,
            hasLatestSession = uiState.latestSessionId > 0L,
            statsProvider = uiState::statsFor,
            onApply = { updatedQuery ->
                showFilterSheet = false
                viewModel.applyFilterQuery(updatedQuery)
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    uiState.previewPhoto?.let { photo ->
        PhotoPreviewDialog(
            photo = photo,
            isSelected = photo.mediaStoreId in uiState.selectedIds,
            onToggleSelect = { viewModel.togglePhotoSelection(photo.mediaStoreId) },
            onProtect = {
                viewModel.setProtected(photo.mediaStoreId, true)
                viewModel.closePreview()
            },
            onSearchSimilar = {
                viewModel.closePreview()
                onOpenSimilarSearch(photo.contentUri)
            },
            onDismiss = viewModel::closePreview
        )
    }

    uiState.comparePair?.let { (photoA, photoB) ->
        ComparePhotosDialog(
            photoA = photoA,
            photoB = photoB,
            onKeepAAndMarkB = {
                viewModel.selectSingleForTrash(photoB.mediaStoreId)
                viewModel.closeComparePair()
            },
            onKeepBAndMarkA = {
                viewModel.selectSingleForTrash(photoA.mediaStoreId)
                viewModel.closeComparePair()
            },
            onDismiss = viewModel::closeComparePair
        )
    }

    if (showLegacyDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showLegacyDeleteConfirm = false },
            title = { Text(text = "Eliminar selección") },
            text = {
                Text(
                    text = "Se eliminarán ${uiState.selectedCount} elementos (${StorageFormatter.formatBytes(uiState.selectedSizeBytes)}). ¿Deseas continuar?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLegacyDeleteConfirm = false
                        viewModel.deleteSelectedLegacyFallback(onBytesFreed)
                    }
                ) {
                    Text(text = "Eliminar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLegacyDeleteConfirm = false }) {
                    Text(text = "Cancelar")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FiltersBottomSheet(
    initialQuery: GalleryFilterQuery,
    hasLatestSession: Boolean,
    statsProvider: (SmartFilter) -> FilterStats,
    onApply: (GalleryFilterQuery) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draft by remember(initialQuery) { mutableStateOf(initialQuery) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Filtros",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                if (draft.hasAnyFilter) {
                    TextButton(onClick = { draft = GalleryFilterQuery(sortOrder = draft.sortOrder) }) {
                        Text(text = "Limpiar")
                    }
                }
            }

            // 1. Tipo
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "1. Tipo",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MediaTypeFilter.entries.forEach { type ->
                        val selected = type in draft.mediaTypes
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = draft.mediaTypes.toMutableSet()
                                if (!next.add(type)) next.remove(type)
                                draft = draft.copy(mediaTypes = next)
                            },
                            label = { Text(type.label) }
                        )
                    }
                }
            }

            // 2. Inteligencia
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "2. Inteligencia",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                val intelligenceFilters = listOf(
                    SmartFilter.MEMES,
                    SmartFilter.NO_PEOPLE,
                    SmartFilter.SCREENSHOTS,
                    SmartFilter.BLURRY,
                    SmartFilter.SIMILAR,
                    SmartFilter.DOCUMENTS,
                    SmartFilter.DARK
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    intelligenceFilters.forEach { filter ->
                        val selected = filter in draft.smartFilters
                        val count = statsProvider(filter).count
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = draft.smartFilters.toMutableSet()
                                if (!next.add(filter)) next.remove(filter)
                                draft = draft.copy(smartFilters = next)
                            },
                            label = { Text("${filter.label} ($count)") }
                        )
                    }
                }
            }

            // 3. Tamaño, Vídeos y Fecha
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "3. Tamaño y Fecha",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        MinSizeFilter.OVER_5_MB,
                        MinSizeFilter.OVER_20_MB,
                        MinSizeFilter.OVER_50_MB
                    ).forEach { sizeFilter ->
                        FilterChip(
                            selected = draft.minSize == sizeFilter,
                            onClick = {
                                draft = draft.copy(
                                    minSize = if (draft.minSize == sizeFilter) MinSizeFilter.NONE else sizeFilter
                                )
                            },
                            label = { Text(sizeFilter.label) }
                        )
                    }

                    listOf(SmartFilter.SHORT_VIDEOS, SmartFilter.HEAVY_VIDEOS).forEach { vf ->
                        val selected = vf in draft.smartFilters
                        val count = statsProvider(vf).count
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val next = draft.smartFilters.toMutableSet()
                                if (!next.add(vf)) next.remove(vf)
                                draft = draft.copy(smartFilters = next)
                            },
                            label = { Text("${vf.label} ($count)") }
                        )
                    }

                    listOf(MinAgeFilter.OVER_6_MONTHS, MinAgeFilter.OVER_1_YEAR).forEach { age ->
                        FilterChip(
                            selected = draft.minAge == age,
                            onClick = {
                                draft = draft.copy(
                                    minAge = if (draft.minAge == age) MinAgeFilter.NONE else age
                                )
                            },
                            label = { Text(age.label) }
                        )
                    }

                    if (hasLatestSession) {
                        FilterChip(
                            selected = draft.onlyNewInLastScan,
                            onClick = { draft = draft.copy(onlyNewInLastScan = !draft.onlyNewInLastScan) },
                            label = { Text("Solo no analizadas antes") }
                        )
                    }
                    FilterChip(
                        selected = draft.hideReviewed,
                        onClick = { draft = draft.copy(hideReviewed = !draft.hideReviewed) },
                        label = { Text("Ocultar revisadas") }
                    )
                }
            }

            // 4. Lógica
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "4. Lógica de combinación",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterCombineMode.entries.forEach { mode ->
                        FilterChip(
                            selected = draft.combineMode == mode,
                            onClick = { draft = draft.copy(combineMode = mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }

            Button(
                onClick = { onApply(draft) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(text = "Aplicar filtros")
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ActiveFiltersBar(
    query: GalleryFilterQuery,
    onRemoveMediaType: (MediaTypeFilter) -> Unit,
    onRemoveSmartFilter: (SmartFilter) -> Unit,
    onClearMinSize: () -> Unit,
    onClearMinAge: () -> Unit,
    onClearOnlyNew: () -> Unit,
    onClearHideReviewed: () -> Unit,
    onClearAll: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        query.mediaTypes.forEach { type ->
            InputChip(
                selected = true,
                onClick = { onRemoveMediaType(type) },
                label = { Text(type.label) },
                trailingIcon = {
                    Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                }
            )
        }
        query.smartFilters.forEach { filter ->
            InputChip(
                selected = true,
                onClick = { onRemoveSmartFilter(filter) },
                label = { Text(filter.label) },
                trailingIcon = {
                    Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                }
            )
        }
        if (query.minSize != MinSizeFilter.NONE) {
            InputChip(
                selected = true,
                onClick = onClearMinSize,
                label = { Text(query.minSize.label) },
                trailingIcon = {
                    Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                }
            )
        }
        if (query.minAge != MinAgeFilter.NONE) {
            InputChip(
                selected = true,
                onClick = onClearMinAge,
                label = { Text(query.minAge.label) },
                trailingIcon = {
                    Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                }
            )
        }
        if (query.onlyNewInLastScan) {
            InputChip(
                selected = true,
                onClick = onClearOnlyNew,
                label = { Text("No analizadas antes") },
                trailingIcon = {
                    Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                }
            )
        }
        if (query.hideReviewed) {
            InputChip(
                selected = true,
                onClick = onClearHideReviewed,
                label = { Text("Sin revisadas") },
                trailingIcon = {
                    Icon(Icons.Outlined.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp))
                }
            )
        }
        TextButton(onClick = onClearAll) {
            Text(text = "Quitar todos")
        }
    }
}

@Composable
private fun BackgroundAnalysisBanner(
    progress: AnalysisProgress,
    pendingCount: Int,
    onStartAnalysis: () -> Unit,
    onCancelAnalysis: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (progress.isRunning) {
                    Text(
                        text = if (progress.totalToAnalyze > 0) {
                            "Analizando ${progress.processedCount}/${progress.totalToAnalyze}…"
                        } else {
                            "Sincronizando y agrupando…"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onCancelAnalysis) { Text("Cancelar") }
                } else {
                    Text(
                        text = "$pendingCount fotos pendientes de análisis IA",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onStartAnalysis) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Analizar")
                    }
                }
            }
            if (progress.isRunning) {
                if (progress.totalToAnalyze > 0) {
                    LinearProgressIndicator(
                        progress = { progress.progressFraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

@Composable
private fun SimilarGroupsContent(
    groups: List<SimilarGroupUi>,
    selectedIds: Set<Long>,
    showMemeBadge: Boolean,
    onToggleSelect: (Long) -> Unit,
    onPreviewPhoto: (AnalyzedPhotoEntity) -> Unit,
    onCompareTwo: (AnalyzedPhotoEntity, AnalyzedPhotoEntity) -> Unit,
    onProtectPhoto: (AnalyzedPhotoEntity) -> Unit
) {
    if (groups.isEmpty()) {
        EmptyCategoryPlaceholder("No se detectaron grupos de fotos similares con los filtros activos.")
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        itemsIndexed(
            items = groups,
            key = { _, group -> group.groupId }
        ) { index, group ->
            SimilarGroupCard(
                groupNumber = index + 1,
                group = group,
                selectedIds = selectedIds,
                showMemeBadge = showMemeBadge,
                onToggleSelect = onToggleSelect,
                onPreviewPhoto = onPreviewPhoto,
                onCompareTwo = onCompareTwo,
                onProtectBest = {
                    group.photos.firstOrNull { it.mediaStoreId == group.bestPhotoId }?.let(onProtectPhoto)
                }
            )
        }
    }
}

@Composable
private fun SimilarGroupCard(
    groupNumber: Int,
    group: SimilarGroupUi,
    selectedIds: Set<Long>,
    showMemeBadge: Boolean,
    onToggleSelect: (Long) -> Unit,
    onPreviewPhoto: (AnalyzedPhotoEntity) -> Unit,
    onCompareTwo: (AnalyzedPhotoEntity, AnalyzedPhotoEntity) -> Unit,
    onProtectBest: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Grupo #$groupNumber · ${group.photos.size} fotos",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = StorageFormatter.formatBytes(group.totalSizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (group.photos.size >= 2) {
                        TextButton(onClick = { onCompareTwo(group.photos[0], group.photos[1]) }) {
                            Icon(
                                imageVector = Icons.Outlined.Compare,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Comparar")
                        }
                    }
                    IconButton(onClick = onProtectBest) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = "Proteger mejor foto",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(
                    items = group.photos,
                    key = { it.mediaStoreId }
                ) { photo ->
                    val isBest = photo.mediaStoreId == group.bestPhotoId
                    val isSelected = photo.mediaStoreId in selectedIds
                    PhotoThumbnailTile(
                        photo = photo,
                        isSelected = isSelected,
                        isBestPhoto = isBest,
                        showMemeBadge = showMemeBadge && photo.isMeme,
                        modifier = Modifier.size(136.dp),
                        onToggleSelect = { onToggleSelect(photo.mediaStoreId) },
                        onPreview = { onPreviewPhoto(photo) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CategoryPhotoGrid(
    photos: List<AnalyzedPhotoEntity>,
    selectedIds: Set<Long>,
    showMemeBadge: Boolean,
    emptyText: String,
    onToggleSelect: (Long) -> Unit,
    onPreviewPhoto: (AnalyzedPhotoEntity) -> Unit
) {
    if (photos.isEmpty()) {
        EmptyCategoryPlaceholder(emptyText)
        return
    }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 116.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            items = photos,
            key = { it.mediaStoreId }
        ) { photo ->
            PhotoThumbnailTile(
                photo = photo,
                isSelected = photo.mediaStoreId in selectedIds,
                isBestPhoto = false,
                showMemeBadge = showMemeBadge && photo.isMeme,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                onToggleSelect = { onToggleSelect(photo.mediaStoreId) },
                onPreview = { onPreviewPhoto(photo) }
            )
        }
    }
}

@Composable
private fun PhotoThumbnailTile(
    photo: AnalyzedPhotoEntity,
    isSelected: Boolean,
    isBestPhoto: Boolean,
    showMemeBadge: Boolean,
    modifier: Modifier = Modifier,
    onToggleSelect: () -> Unit,
    onPreview: () -> Unit
) {
    val border = when {
        isSelected -> BorderStroke(3.dp, MaterialTheme.colorScheme.error)
        isBestPhoto -> BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        else -> null
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        border = border,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onPreview)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            AsyncImage(
                model = photo.contentUri,
                contentDescription = photo.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )

            if (isSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.error.copy(alpha = 0.25f))
                )
            }

            if (isBestPhoto) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Mejor",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else if (photo.mediaType == MediaType.VIDEO) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = Color.Black.copy(alpha = 0.68f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = ReviewSelectionHelper.formatDuration(photo.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            } else if (showMemeBadge) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    Text(
                        text = "Meme ${photo.memeScore}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = if (isSelected) MaterialTheme.colorScheme.error else Color.Black.copy(alpha = 0.45f),
                border = BorderStroke(1.5.dp, Color.White),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(26.dp)
                    .clickable(onClick = onToggleSelect)
            ) {
                if (isSelected) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = "Seleccionada",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(6.dp),
                color = Color.Black.copy(alpha = 0.62f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
            ) {
                Text(
                    text = StorageFormatter.formatBytes(photo.sizeBytes),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
private fun TrashBottomBar(
    selectedCount: Int,
    selectedSizeBytes: Long,
    isDeleting: Boolean,
    onMoveToTrash: () -> Unit
) {
    Surface(
        tonalElevation = 6.dp,
        shadowElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$selectedCount seleccionados",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Liberarás ${StorageFormatter.formatBytes(selectedSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Button(
                    onClick = onMoveToTrash,
                    enabled = !isDeleting,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    if (isDeleting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Borrando…")
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = "Papelera")
                    }
                }
            }
        }
    }
}

@Composable
private fun PhotoPreviewDialog(
    photo: AnalyzedPhotoEntity,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onProtect: () -> Unit,
    onSearchSimilar: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color.Black,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AsyncImage(
                    model = photo.contentUri,
                    contentDescription = photo.displayName,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Cerrar visor",
                        tint = Color.White
                    )
                }

                Surface(
                    color = Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = photo.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val extra = if (photo.mediaType == MediaType.VIDEO) {
                                    "Vídeo · ${ReviewSelectionHelper.formatDuration(photo.durationMs)}"
                                } else {
                                    "${photo.width}×${photo.height}"
                                }
                                Text(
                                    text = "${photo.bucketName} · ${StorageFormatter.formatBytes(photo.sizeBytes)} · $extra",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.LightGray
                                )
                                if (photo.isAnalyzed && photo.mediaType == MediaType.PHOTO) {
                                    val tags = buildList {
                                        add("Nitidez: ${photo.sharpnessScore?.roundToInt() ?: 0}")
                                        if (photo.isMeme) add("Meme ${photo.memeScore}%")
                                        if (photo.isDocument) add("Documento")
                                        if (photo.isDark) add("Oscura")
                                    }.joinToString(" · ")
                                    Text(
                                        text = tags,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.LightGray
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            if (isSelected) {
                                OutlinedButton(onClick = onToggleSelect) {
                                    Text(text = "Conservar", color = Color.White)
                                }
                            } else {
                                Button(
                                    onClick = onToggleSelect,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(text = "Marcar")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onProtect,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Lock,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(text = "Proteger", color = Color.White)
                            }
                            if (photo.mediaType == MediaType.PHOTO) {
                                OutlinedButton(
                                    onClick = onSearchSimilar,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ImageSearch,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(text = "Similares", color = Color.White)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyCategoryPlaceholder(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
