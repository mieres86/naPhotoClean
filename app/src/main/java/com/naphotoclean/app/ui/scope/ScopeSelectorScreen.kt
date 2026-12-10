package com.naphotoclean.app.ui.scope

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.ImageSearch
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.naphotoclean.app.data.mediastore.MediaFolder
import com.naphotoclean.app.data.preferences.CleanupStats
import com.naphotoclean.app.domain.analyzer.AnalysisProgress
import com.naphotoclean.app.domain.analyzer.AnalysisStatus
import com.naphotoclean.app.ui.permissions.GalleryAccessLevel
import com.naphotoclean.app.ui.permissions.GalleryPermissionHelper
import com.naphotoclean.app.util.StorageFormatter

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScopeSelectorScreen(
    viewModel: ScopeSelectorViewModel,
    cleanupStats: CleanupStats = CleanupStats(),
    spaceAlertThresholdMb: Int = 500,
    onOpenSimilarSearch: () -> Unit = {},
    onOpenTrash: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenGallery: (bucketIds: Set<String>?) -> Unit = {},
    onAnalysisCompleted: (bucketIds: Set<String>?, progress: AnalysisProgress) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val analysisProgress by viewModel.analysisProgress.collectAsStateWithLifecycle()

    var accessLevel by remember {
        mutableStateOf(GalleryPermissionHelper.getAccessLevel(context))
    }
    val hasPermission = accessLevel != GalleryAccessLevel.NONE
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val updated = GalleryPermissionHelper.getAccessLevel(context)
        accessLevel = updated
        if (updated == GalleryAccessLevel.NONE) {
            permissionDeniedOnce = true
        } else {
            viewModel.loadFolders()
        }
    }

    // Re-check permission when returning from system Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = GalleryPermissionHelper.getAccessLevel(context)
                if (updated != accessLevel) {
                    accessLevel = updated
                }
                if (updated != GalleryAccessLevel.NONE) {
                    viewModel.loadFolders()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(accessLevel) {
        if (accessLevel != GalleryAccessLevel.NONE) {
            viewModel.loadFolders()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "naPhotoClean",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Carpetas del dispositivo",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (hasPermission) {
                        IconButton(
                            onClick = onOpenSimilarSearch,
                            enabled = !analysisProgress.isRunning
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ImageSearch,
                                contentDescription = "Buscar fotos similares"
                            )
                        }
                        IconButton(
                            onClick = onOpenTrash,
                            enabled = !analysisProgress.isRunning
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Papelera"
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Ajustes"
                        )
                    }
                }
            )
        },
        bottomBar = {
            if (hasPermission && uiState.folders.isNotEmpty()) {
                val currentBuckets = if (uiState.selectAllGallery) null else uiState.selectedBucketIds
                ScopeBottomBar(
                    selectedPhotosCount = uiState.selectedPhotosCount,
                    selectedSizeBytes = uiState.selectedSizeBytes,
                    isAnalyzing = analysisProgress.isRunning,
                    canStartAnalysis = uiState.canStartAnalysis(analysisProgress.isRunning),
                    onOpenGalleryClick = { onOpenGallery(currentBuckets) },
                    onAnalyzeClick = { viewModel.analyzeSelection() }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                !hasPermission -> {
                    PermissionRequiredContent(
                        deniedOnce = permissionDeniedOnce,
                        onRequestPermission = {
                            permissionLauncher.launch(
                                GalleryPermissionHelper.requiredPermissions()
                            )
                        },
                        onOpenSettings = {
                            GalleryPermissionHelper.openAppSettings(context)
                        }
                    )
                }

                uiState.isLoading -> {
                    LoadingState()
                }

                uiState.errorMessage != null -> {
                    ErrorState(
                        message = uiState.errorMessage!!,
                        onRetry = { viewModel.loadFolders() }
                    )
                }

                uiState.folders.isEmpty() -> {
                    EmptyGalleryState(
                        isPartialAccess = accessLevel == GalleryAccessLevel.PARTIAL,
                        onRequestFullAccess = {
                            permissionLauncher.launch(
                                GalleryPermissionHelper.requiredPermissions()
                            )
                        },
                        onOpenSettings = {
                            GalleryPermissionHelper.openAppSettings(context)
                        },
                        onRefresh = { viewModel.loadFolders() }
                    )
                }

                else -> {
                    FolderSelectionList(
                        uiState = uiState,
                        cleanupStats = cleanupStats,
                        spaceAlertThresholdMb = spaceAlertThresholdMb,
                        isPartialAccess = accessLevel == GalleryAccessLevel.PARTIAL,
                        onRequestFullAccess = {
                            permissionLauncher.launch(
                                GalleryPermissionHelper.requiredPermissions()
                            )
                        },
                        onToggleAllGallery = viewModel::toggleAllGallery,
                        onToggleFolder = viewModel::toggleFolder
                    )
                }
            }
        }
    }

    if (analysisProgress.status != AnalysisStatus.IDLE) {
        val currentBuckets = if (uiState.selectAllGallery) null else uiState.selectedBucketIds
        AnalysisProgressDialog(
            progress = analysisProgress,
            onCancel = viewModel::cancelAnalysis,
            onViewResults = {
                viewModel.dismissAnalysisDialog()
                onAnalysisCompleted(currentBuckets, analysisProgress)
            },
            onDismiss = viewModel::dismissAnalysisDialog
        )
    }
}

@Composable
private fun AnalysisProgressDialog(
    progress: AnalysisProgress,
    onCancel: () -> Unit,
    onViewResults: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {
            if (!progress.isRunning) onDismiss()
        },
        title = {
            Text(
                text = when (progress.status) {
                    AnalysisStatus.SYNCING -> "Sincronizando galería…"
                    AnalysisStatus.ANALYZING -> "Analizando fotos en el dispositivo"
                    AnalysisStatus.GROUPING -> "Agrupando fotos similares…"
                    AnalysisStatus.COMPLETED -> "Análisis completado"
                    AnalysisStatus.CANCELLED -> "Análisis cancelado"
                    AnalysisStatus.ERROR -> "Error en el análisis"
                    AnalysisStatus.IDLE -> ""
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (progress.status) {
                    AnalysisStatus.SYNCING -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Comprobando caché local en Room…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    AnalysisStatus.ANALYZING -> {
                        LinearProgressIndicator(
                            progress = { progress.progressFraction },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            text = "Procesadas: ${progress.processedCount} / ${progress.totalToAnalyze}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        if (progress.currentFolderName.isNotBlank()) {
                            Text(
                                text = "Carpeta actual: ${progress.currentFolderName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (progress.cachedCount > 0) {
                            Text(
                                text = "${progress.cachedCount} fotos reutilizadas desde caché Room",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    AnalysisStatus.GROUPING -> {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Calculando distancia de Hamming y eligiendo la mejor foto de cada grupo…",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    AnalysisStatus.COMPLETED -> {
                        Text(text = "Total analizadas en el alcance: ${progress.totalInScope}")
                        Text(text = "Memes detectados: ${progress.memesCount}")
                        Text(text = "Grupos de similares: ${progress.similarGroupsFound} (${progress.similarPhotosCount} fotos)")
                        Text(text = "Fotos sin personas: ${progress.withoutPeopleCount}")
                        Text(text = "Fotos borrosas: ${progress.blurryCount}")
                        Text(text = "Capturas de pantalla: ${progress.screenshotsCount}")
                        if (progress.cachedCount > 0) {
                            Text(
                                text = "Reutilizadas de caché Room: ${progress.cachedCount}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    AnalysisStatus.CANCELLED -> {
                        Text(
                            text = "Se detuvo el escaneo tras procesar ${progress.processedCount} de ${progress.totalToAnalyze} fotos. El progreso ya guardado en Room se conservará para el próximo análisis."
                        )
                    }

                    AnalysisStatus.ERROR -> {
                        Text(
                            text = progress.errorMessage ?: "Ocurrió un error al analizar las fotos.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    AnalysisStatus.IDLE -> Unit
                }
            }
        },
        confirmButton = {
            when {
                progress.isRunning -> {
                    TextButton(onClick = onCancel) {
                        Text(text = "Cancelar")
                    }
                }
                progress.status == AnalysisStatus.COMPLETED -> {
                    Button(onClick = onViewResults) {
                        Text(text = "Ver resultados")
                    }
                }
                else -> {
                    TextButton(onClick = onDismiss) {
                        Text(text = "Cerrar")
                    }
                }
            }
        },
        dismissButton = {
            if (progress.status == AnalysisStatus.COMPLETED) {
                TextButton(onClick = onDismiss) {
                    Text(text = "Cerrar")
                }
            }
        }
    )
}

@Composable
private fun PermissionRequiredContent(
    deniedOnce: Boolean,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(80.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Outlined.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(40.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = if (deniedOnce) {
                "Permiso de galería denegado"
            } else {
                "Acceso a tus fotos"
            },
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = if (deniedOnce) {
                "Sin acceso a las imágenes del dispositivo no podemos listar tus carpetas ni detectar fotos duplicadas o borrosas. Puedes conceder el permiso de nuevo o activarlo desde Ajustes."
            } else {
                "naPhotoClean necesita leer tu galería para analizar fotos similares y sin personas. Todo el análisis ocurre 100 % en tu dispositivo, sin subir fotos a la nube."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Privacidad garantizada · Procesamiento 100 % local",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onRequestPermission,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Conceder permiso de fotos")
        }

        if (deniedOnce) {
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenSettings,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = Icons.Outlined.Settings,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = "Abrir ajustes de la app")
            }
        }
    }
}

@Composable
private fun FolderSelectionList(
    uiState: ScopeSelectorUiState,
    cleanupStats: CleanupStats,
    spaceAlertThresholdMb: Int,
    isPartialAccess: Boolean,
    onRequestFullAccess: () -> Unit,
    onToggleAllGallery: () -> Unit,
    onToggleFolder: (String) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isPartialAccess) {
            item(key = "partial_access_banner") {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Acceso limitado: solo se muestran los elementos seleccionados.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = onRequestFullAccess) {
                            Text(text = "Permitir todo")
                        }
                    }
                }
            }
        }

        // Compact discreet historical cleanup stats card
        item(key = "cleanup_stats_card") {
            val thresholdBytes = spaceAlertThresholdMb.toLong() * 1024L * 1024L
            val showSpaceNotice = uiState.totalSizeBytes >= thresholdBytes
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Espacio liberado histórico: ${StorageFormatter.formatBytes(cleanupStats.totalBytesFreed)}",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val subtitle = when {
                            cleanupStats.totalItemsCleaned > 0 && showSpaceNotice ->
                                "${cleanupStats.totalItemsCleaned} elementos limpiados · Tienes ${StorageFormatter.formatBytes(uiState.totalSizeBytes)} por revisar"
                            cleanupStats.totalItemsCleaned > 0 ->
                                "${cleanupStats.totalItemsCleaned} elementos limpiados en total"
                            showSpaceNotice ->
                                "Tienes ${StorageFormatter.formatBytes(uiState.totalSizeBytes)} en galería listos para revisar"
                            else ->
                                "100 % local y privado en tu dispositivo"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item(key = "all_gallery_card") {
            AllGalleryCard(
                totalPhotos = uiState.totalPhotosCount,
                totalSizeBytes = uiState.totalSizeBytes,
                folderCount = uiState.folders.size,
                checked = uiState.selectAllGallery,
                onClick = onToggleAllGallery
            )
        }

        item(key = "folders_header") {
            Text(
                text = "Carpetas del dispositivo (${uiState.folders.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp)
            )
        }

        items(
            items = uiState.folders,
            key = { it.bucketId }
        ) { folder ->
            val isSelected = uiState.selectAllGallery || folder.bucketId in uiState.selectedBucketIds
            FolderItemCard(
                folder = folder,
                checked = isSelected,
                onClick = { onToggleFolder(folder.bucketId) }
            )
        }
    }
}

@Composable
private fun AllGalleryCard(
    totalPhotos: Int,
    totalSizeBytes: Long,
    folderCount: Int,
    checked: Boolean,
    onClick: () -> Unit
) {
    val containerColor = if (checked) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = containerColor),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.PhotoLibrary,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Toda la galería",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$totalPhotos fotos · ${StorageFormatter.formatBytes(totalSizeBytes)} · $folderCount carpetas",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Checkbox(
                checked = checked,
                onCheckedChange = { onClick() }
            )
        }
    }
}

@Composable
private fun FolderItemCard(
    folder: MediaFolder,
    checked: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                if (folder.coverUri != null) {
                    AsyncImage(
                        model = folder.coverUri,
                        contentDescription = folder.displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Outlined.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${folder.photoCount} fotos · ${StorageFormatter.formatBytes(folder.totalSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Checkbox(
                checked = checked,
                onCheckedChange = { onClick() }
            )
        }
    }
}

@Composable
private fun ScopeBottomBar(
    selectedPhotosCount: Int,
    selectedSizeBytes: Long,
    isAnalyzing: Boolean,
    canStartAnalysis: Boolean,
    onOpenGalleryClick: () -> Unit,
    onAnalyzeClick: () -> Unit
) {
    Surface(
        tonalElevation = 4.dp,
        shadowElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            HorizontalDivider()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$selectedPhotosCount fotos seleccionadas",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = StorageFormatter.formatBytes(selectedSizeBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onAnalyzeClick,
                        enabled = canStartAnalysis,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (isAnalyzing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Analizando…")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(text = "Analizar")
                        }
                    }

                    Button(
                        onClick = onOpenGalleryClick,
                        enabled = canStartAnalysis,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = "Abrir galería")
                    }
                }
            }
        }
    }
}

@Composable
private fun LoadingState() {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Leyendo carpetas de la galería…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ErrorState(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRetry) {
            Text(text = "Reintentar")
        }
    }
}

@Composable
private fun EmptyGalleryState(
    isPartialAccess: Boolean,
    onRequestFullAccess: () -> Unit,
    onOpenSettings: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.PhotoLibrary,
            contentDescription = null,
            modifier = Modifier.size(48.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (isPartialAccess) {
                "Acceso limitado sin fotos seleccionadas"
            } else {
                "No se encontraron fotos en el dispositivo"
            },
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = if (isPartialAccess) {
                "En Android 14+ elegiste acceso parcial a fotos. Concede «Permitir todo» para que naPhotoClean pueda listar todas tus carpetas."
            } else {
                "Comprueba que la app tiene permiso de «Permitir todo» en Fotos y vídeos dentro de los ajustes de Android."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        if (isPartialAccess) {
            Button(onClick = onRequestFullAccess) {
                Text(text = "Permitir acceso a todas las fotos")
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
        OutlinedButton(onClick = onRefresh) {
            Text(text = "Volver a buscar")
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onOpenSettings) {
            Text(text = "Abrir ajustes de permisos")
        }
    }
}
