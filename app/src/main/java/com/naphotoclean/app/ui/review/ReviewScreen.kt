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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.naphotoclean.app.domain.analyzer.AnalysisProgress
import com.naphotoclean.app.domain.analyzer.AnalyzerConfig
import com.naphotoclean.app.util.StorageFormatter
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    viewModel: ReviewViewModel,
    onOpenSimilarSearch: (initialPhotoUri: String?) -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onNavigateBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.analysisProgress.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showLegacyDeleteConfirm by remember { mutableStateOf(false) }

    val trashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onTrashRequestConfirmed()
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
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "${uiState.visiblePhotos.size} fotos · ${StorageFormatter.formatBytes(uiState.visibleTotalSizeBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { onOpenSimilarSearch(null) }) {
                        Icon(
                            imageVector = Icons.Outlined.ImageSearch,
                            contentDescription = "Buscar fotos similares"
                        )
                    }
                    IconButton(onClick = onOpenTrash) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = "Papelera"
                        )
                    }
                    IconButton(onClick = { showSettingsDialog = true }) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Ajustes del motor"
                        )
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

            // Combinable smart filters row
            SmartFiltersBar(
                activeFilters = uiState.activeFilters,
                statsProvider = uiState::statsFor,
                onToggleFilter = viewModel::toggleFilter
            )

            // Secondary row: AND/OR toggle, Clear filters, Session/Reviewed filters
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (uiState.activeFilters.size >= 2) {
                    FilterChip(
                        selected = true,
                        onClick = viewModel::toggleCombineMode,
                        label = { Text(text = uiState.combineMode.label) }
                    )
                }
                if (uiState.hasAnyFilterActive) {
                    AssistChip(
                        onClick = viewModel::clearAllFilters,
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(text = "Quitar filtros") }
                    )
                }
                if (uiState.latestSessionId > 0L) {
                    FilterChip(
                        selected = uiState.onlyNewInLastScan,
                        onClick = viewModel::toggleOnlyNewInLastScan,
                        label = { Text(text = "Solo no analizadas antes") }
                    )
                }
                FilterChip(
                    selected = uiState.hideReviewed,
                    onClick = viewModel::toggleHideReviewed,
                    label = { Text(text = "Ocultar revisadas") }
                )
                AssistChip(
                    onClick = viewModel::markVisibleUnselectedAsReviewed,
                    label = { Text(text = "Guardar visibles") }
                )
            }

            QuickSelectionBar(
                isSimilarGroupedMode = uiState.isSimilarGroupedMode,
                hasSimilarGroups = uiState.visibleSimilarGroups.isNotEmpty(),
                hasVisiblePhotos = uiState.visiblePhotoIds().isNotEmpty(),
                onPreselectDuplicates = viewModel::preselectDuplicates,
                onSelectAll = viewModel::selectAllVisible,
                onDeselectAll = viewModel::deselectAllVisible,
                onInvert = viewModel::invertSelectionVisible
            )

            HorizontalDivider()

            if (uiState.isSimilarGroupedMode) {
                SimilarGroupsContent(
                    groups = uiState.visibleSimilarGroups,
                    selectedIds = uiState.selectedIds,
                    showMemeBadge = SmartFilter.MEMES in uiState.activeFilters,
                    onToggleSelect = viewModel::togglePhotoSelection,
                    onPreviewPhoto = viewModel::openPreview
                )
            } else {
                CategoryPhotoGrid(
                    photos = uiState.visiblePhotos,
                    selectedIds = uiState.selectedIds,
                    showMemeBadge = SmartFilter.MEMES in uiState.activeFilters,
                    emptyText = if (uiState.hasAnyFilterActive) {
                        if (analysisProgress.isRunning) {
                            "Analizando fotos en segundo plano… los resultados aparecerán aquí automáticamente."
                        } else {
                            "No hay fotos que cumplan los filtros activos."
                        }
                    } else {
                        "No hay fotos en las carpetas seleccionadas."
                    },
                    onToggleSelect = viewModel::togglePhotoSelection,
                    onPreviewPhoto = viewModel::openPreview
                )
            }
        }
    }

    uiState.previewPhoto?.let { photo ->
        PhotoPreviewDialog(
            photo = photo,
            isSelected = photo.mediaStoreId in uiState.selectedIds,
            onToggleSelect = { viewModel.togglePhotoSelection(photo.mediaStoreId) },
            onSearchSimilar = {
                viewModel.closePreview()
                onOpenSimilarSearch(photo.contentUri)
            },
            onDismiss = viewModel::closePreview
        )
    }

    if (showSettingsDialog) {
        AnalyzerSettingsDialog(
            currentConfig = uiState.analyzerConfig,
            onApply = { updatedConfig ->
                showSettingsDialog = false
                viewModel.applyAnalyzerSettings(updatedConfig)
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showLegacyDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showLegacyDeleteConfirm = false },
            title = { Text(text = "Eliminar fotos seleccionadas") },
            text = {
                Text(
                    text = "En Android 10 o inferior no existe papelera nativa por lotes. Se eliminarán ${uiState.selectedCount} fotos (${StorageFormatter.formatBytes(uiState.selectedSizeBytes)}). ¿Deseas continuar?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLegacyDeleteConfirm = false
                        viewModel.deleteSelectedLegacyFallback()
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
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (progress.isRunning) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (progress.totalToAnalyze > 0) {
                                "Analizando ${progress.processedCount} / ${progress.totalToAnalyze} fotos…"
                            } else {
                                "Sincronizando y agrupando fotos…"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        if (progress.currentFolderName.isNotBlank()) {
                            Text(
                                text = progress.currentFolderName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    TextButton(onClick = onCancelAnalysis) {
                        Text(text = "Cancelar")
                    }
                } else {
                    Text(
                        text = "$pendingCount fotos pendientes de análisis (IA / Memes)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    TextButton(onClick = onStartAnalysis) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(text = "Analizar para filtros")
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
private fun SmartFiltersBar(
    activeFilters: Set<SmartFilter>,
    statsProvider: (SmartFilter) -> FilterStats,
    onToggleFilter: (SmartFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SmartFilter.entries.forEach { filter ->
            val stats = statsProvider(filter)
            val isSelected = filter in activeFilters
            FilterChip(
                selected = isSelected,
                onClick = { onToggleFilter(filter) },
                leadingIcon = if (isSelected) {
                    {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    null
                },
                label = {
                    Text(
                        text = "${filter.label} (${stats.count})",
                        maxLines = 1
                    )
                }
            )
        }
    }
}

@Composable
private fun QuickSelectionBar(
    isSimilarGroupedMode: Boolean,
    hasSimilarGroups: Boolean,
    hasVisiblePhotos: Boolean,
    onPreselectDuplicates: () -> Unit,
    onSelectAll: () -> Unit,
    onDeselectAll: () -> Unit,
    onInvert: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSimilarGroupedMode && hasSimilarGroups) {
            AssistChip(
                onClick = onPreselectDuplicates,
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

        TextButton(onClick = onSelectAll, enabled = hasVisiblePhotos) {
            Text(text = "Seleccionar todo")
        }
        TextButton(onClick = onDeselectAll, enabled = hasVisiblePhotos) {
            Text(text = "Deseleccionar")
        }
        TextButton(onClick = onInvert, enabled = hasVisiblePhotos) {
            Text(text = "Invertir")
        }
    }
}

@Composable
private fun SimilarGroupsContent(
    groups: List<SimilarGroupUi>,
    selectedIds: Set<Long>,
    showMemeBadge: Boolean,
    onToggleSelect: (Long) -> Unit,
    onPreviewPhoto: (AnalyzedPhotoEntity) -> Unit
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
                onPreviewPhoto = onPreviewPhoto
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
    onPreviewPhoto: (AnalyzedPhotoEntity) -> Unit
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

            Spacer(modifier = Modifier.height(10.dp))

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

            // Selection circle button on top-right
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

            // File size badge at bottom-left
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
                        text = "$selectedCount fotos seleccionadas",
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
                        Text(text = "Mover a la papelera")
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
                                Text(
                                    text = "${photo.bucketName} · ${StorageFormatter.formatBytes(photo.sizeBytes)} · ${photo.width}×${photo.height}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.LightGray
                                )
                                if (photo.isAnalyzed) {
                                    val memeTag = if (photo.isMeme) " · Meme (${photo.memeScore}%)" else ""
                                    Text(
                                        text = "Nitidez: ${photo.sharpnessScore?.roundToInt() ?: 0} · Personas: ${if (photo.hasPerson == true) "Sí (${photo.faceCount})" else "No"}$memeTag",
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

                        OutlinedButton(
                            onClick = onSearchSimilar,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ImageSearch,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(text = "Buscar similares a esta foto", color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnalyzerSettingsDialog(
    currentConfig: AnalyzerConfig,
    onApply: (AnalyzerConfig) -> Unit,
    onDismiss: () -> Unit
) {
    var hammingSlider by remember(currentConfig) {
        mutableFloatStateOf(currentConfig.maxHammingDistanceForSimilar.toFloat())
    }
    var blurSlider by remember(currentConfig) {
        mutableFloatStateOf(currentConfig.blurryLaplacianThreshold.toFloat())
    }
    var memeSlider by remember(currentConfig) {
        mutableFloatStateOf(currentConfig.memeScoreThreshold.toFloat())
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = "Ajustes del motor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Similitud (distancia Hamming): ≤ ${hammingSlider.roundToInt()}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Slider(
                    value = hammingSlider,
                    onValueChange = { hammingSlider = it },
                    valueRange = 2f..20f,
                    steps = 17
                )

                HorizontalDivider()

                Text(
                    text = "Fotos borrosas (Laplaciano): < ${blurSlider.roundToInt()}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Slider(
                    value = blurSlider,
                    onValueChange = { blurSlider = it },
                    valueRange = 20f..200f,
                    steps = 17
                )

                HorizontalDivider()

                Text(
                    text = "Sensibilidad detector de memes: ≥ ${memeSlider.roundToInt()} pts",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Slider(
                    value = memeSlider,
                    onValueChange = { memeSlider = it },
                    valueRange = 30f..90f,
                    steps = 11
                )
                Text(
                    text = "Menor umbral = detecta más memes. Mayor umbral = más estricto. Se reaplica al instante sobre Room.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onApply(
                        currentConfig.copy(
                            maxHammingDistanceForSimilar = hammingSlider.roundToInt(),
                            blurryLaplacianThreshold = blurSlider.roundToInt().toDouble(),
                            memeScoreThreshold = memeSlider.roundToInt()
                        )
                    )
                }
            ) {
                Text(text = "Aplicar sobre caché")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = "Cancelar")
            }
        }
    )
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
