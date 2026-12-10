package com.naphotoclean.app

import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity
import com.naphotoclean.app.domain.analyzer.ThumbnailLoader
import com.naphotoclean.app.domain.compressor.CompressionEstimate
import com.naphotoclean.app.ui.protectedlist.ProtectedListScreen
import com.naphotoclean.app.ui.review.ReviewScreen
import com.naphotoclean.app.ui.review.ReviewViewModel
import com.naphotoclean.app.ui.scope.ScopeSelectorScreen
import com.naphotoclean.app.ui.scope.ScopeSelectorViewModel
import com.naphotoclean.app.ui.search.SimilarSearchScreen
import com.naphotoclean.app.ui.search.SimilarSearchViewModel
import com.naphotoclean.app.ui.settings.SettingsScreen
import com.naphotoclean.app.ui.swipe.SwipeReviewScreen
import com.naphotoclean.app.ui.theme.NaPhotoCleanTheme
import com.naphotoclean.app.ui.trash.TrashScreen
import com.naphotoclean.app.ui.trash.TrashViewModel
import com.naphotoclean.app.util.StorageFormatter
import com.naphotoclean.app.worker.NightlyIndexWorker
import kotlinx.coroutines.launch

private enum class AppDestination {
    SCOPE,
    REVIEW,
    SWIPE,
    PROTECTED,
    SIMILAR_SEARCH,
    TRASH,
    SETTINGS
}

class MainActivity : ComponentActivity() {

    private val scopeSelectorViewModel: ScopeSelectorViewModel by viewModels {
        val app = application as NaPhotoCleanApp
        ScopeSelectorViewModel.Factory(
            mediaStoreRepository = app.mediaStoreRepository,
            photoAnalysisEngine = app.photoAnalysisEngine
        )
    }

    private val reviewViewModel: ReviewViewModel by viewModels {
        val app = application as NaPhotoCleanApp
        ReviewViewModel.Factory(
            analyzedPhotoDao = app.database.analyzedPhotoDao(),
            photoSyncRepository = app.photoSyncRepository,
            photoAnalysisEngine = app.photoAnalysisEngine,
            contentResolver = contentResolver
        )
    }

    private val similarSearchViewModel: SimilarSearchViewModel by viewModels {
        val app = application as NaPhotoCleanApp
        SimilarSearchViewModel.Factory(
            mediaStoreRepository = app.mediaStoreRepository,
            analyzedPhotoDao = app.database.analyzedPhotoDao(),
            thumbnailLoader = ThumbnailLoader(contentResolver),
            contentResolver = contentResolver
        )
    }

    private val trashViewModel: TrashViewModel by viewModels {
        val app = application as NaPhotoCleanApp
        TrashViewModel.Factory(
            mediaStoreRepository = app.mediaStoreRepository,
            retentionPreferences = app.trashRetentionPreferences
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NaPhotoCleanApp

        setContent {
            NaPhotoCleanTheme {
                var currentDestination by rememberSaveable { mutableStateOf(AppDestination.SCOPE) }
                var previousDestination by rememberSaveable { mutableStateOf(AppDestination.SCOPE) }
                val reviewState by reviewViewModel.uiState.collectAsStateWithLifecycle()
                val appSettings by app.appSettingsPreferences.settings.collectAsStateWithLifecycle()
                val cleanupStats by app.appSettingsPreferences.stats.collectAsStateWithLifecycle()

                // Optional compression dialog state
                var photosToCompress by remember { mutableStateOf<List<AnalyzedPhotoEntity>?>(null) }
                var compressionEstimate by remember { mutableStateOf<CompressionEstimate?>(null) }
                var isCompressing by remember { mutableStateOf(false) }
                val coroutineScope = rememberCoroutineScope()

                val compressTrashLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        reviewViewModel.onTrashRequestConfirmed()
                    } else {
                        reviewViewModel.onTrashRequestCancelled()
                    }
                }

                LaunchedEffect(photosToCompress) {
                    val batch = photosToCompress
                    if (batch.isNullOrEmpty()) {
                        compressionEstimate = null
                    } else {
                        compressionEstimate = app.imageCompressor.estimateCompression(
                            photos = batch,
                            quality = appSettings.compressionQuality,
                            format = appSettings.compressionFormat
                        )
                    }
                }

                when (currentDestination) {
                    AppDestination.SCOPE -> {
                        ScopeSelectorScreen(
                            viewModel = scopeSelectorViewModel,
                            cleanupStats = cleanupStats,
                            spaceAlertThresholdMb = appSettings.spaceAlertThresholdMb,
                            onOpenSimilarSearch = {
                                previousDestination = AppDestination.SCOPE
                                currentDestination = AppDestination.SIMILAR_SEARCH
                            },
                            onOpenTrash = {
                                previousDestination = AppDestination.SCOPE
                                currentDestination = AppDestination.TRASH
                            },
                            onOpenSettings = {
                                previousDestination = AppDestination.SCOPE
                                currentDestination = AppDestination.SETTINGS
                            },
                            onOpenGallery = { bucketIds ->
                                reviewViewModel.bindScope(bucketIds)
                                currentDestination = AppDestination.REVIEW
                            },
                            onAnalysisCompleted = { bucketIds, progress ->
                                reviewViewModel.bindScope(bucketIds, progress.latestSessionId)
                                currentDestination = AppDestination.REVIEW
                            }
                        )
                    }

                    AppDestination.REVIEW -> {
                        BackHandler {
                            currentDestination = AppDestination.SCOPE
                            scopeSelectorViewModel.loadFolders()
                        }
                        ReviewScreen(
                            viewModel = reviewViewModel,
                            onOpenSimilarSearch = { initialPhotoUri ->
                                previousDestination = AppDestination.REVIEW
                                if (!initialPhotoUri.isNullOrBlank()) {
                                    similarSearchViewModel.setReferencePhotoAndSearch(initialPhotoUri)
                                }
                                currentDestination = AppDestination.SIMILAR_SEARCH
                            },
                            onOpenTrash = {
                                previousDestination = AppDestination.REVIEW
                                currentDestination = AppDestination.TRASH
                            },
                            onOpenSwipeMode = {
                                currentDestination = AppDestination.SWIPE
                            },
                            onOpenProtectedList = {
                                previousDestination = AppDestination.REVIEW
                                currentDestination = AppDestination.PROTECTED
                            },
                            onOpenSettings = {
                                previousDestination = AppDestination.REVIEW
                                currentDestination = AppDestination.SETTINGS
                            },
                            onCompressSelected = { selectedPhotos ->
                                photosToCompress = selectedPhotos
                            },
                            onBytesFreed = { bytes, count ->
                                app.appSettingsPreferences.recordCleanup(bytes, count)
                            },
                            onNavigateBack = {
                                currentDestination = AppDestination.SCOPE
                                scopeSelectorViewModel.loadFolders()
                            }
                        )
                    }

                    AppDestination.SWIPE -> {
                        BackHandler { currentDestination = AppDestination.REVIEW }
                        SwipeReviewScreen(
                            items = reviewState.visiblePhotos,
                            onProtectItem = { id, isProtected ->
                                reviewViewModel.setProtected(id, isProtected)
                            },
                            onPrepareTrashUris = { ids -> reviewViewModel.prepareTrashBatch(ids) },
                            onTrashConfirmed = {
                                reviewViewModel.onTrashRequestConfirmed { bytes, count ->
                                    app.appSettingsPreferences.recordCleanup(bytes, count)
                                }
                            },
                            onTrashCancelled = { reviewViewModel.onTrashRequestCancelled() },
                            onExit = { currentDestination = AppDestination.REVIEW }
                        )
                    }

                    AppDestination.PROTECTED -> {
                        BackHandler { currentDestination = previousDestination }
                        ProtectedListScreen(
                            protectedFlow = app.database.analyzedPhotoDao().observeProtected(),
                            onUnprotect = { id -> reviewViewModel.setProtected(id, false) },
                            onNavigateBack = { currentDestination = previousDestination }
                        )
                    }

                    AppDestination.SETTINGS -> {
                        BackHandler { currentDestination = previousDestination }
                        SettingsScreen(
                            settingsFlow = app.appSettingsPreferences.settings,
                            onUpdateSettings = { transform ->
                                val updated = app.appSettingsPreferences.updateSettings(transform)
                                NightlyIndexWorker.syncSchedule(this@MainActivity, updated.nightlyIndexEnabled)
                                reviewViewModel.applyAnalyzerSettings(updated.toAnalyzerConfig())
                            },
                            onOpenProtectedList = {
                                previousDestination = AppDestination.SETTINGS
                                currentDestination = AppDestination.PROTECTED
                            },
                            onNavigateBack = { currentDestination = previousDestination }
                        )
                    }

                    AppDestination.SIMILAR_SEARCH -> {
                        BackHandler {
                            similarSearchViewModel.cancelSearch()
                            currentDestination = previousDestination
                            if (previousDestination == AppDestination.SCOPE) {
                                scopeSelectorViewModel.loadFolders()
                            }
                        }
                        SimilarSearchScreen(
                            viewModel = similarSearchViewModel,
                            onNavigateBack = {
                                currentDestination = previousDestination
                                if (previousDestination == AppDestination.SCOPE) {
                                    scopeSelectorViewModel.loadFolders()
                                }
                            }
                        )
                    }

                    AppDestination.TRASH -> {
                        BackHandler {
                            currentDestination = previousDestination
                            if (previousDestination == AppDestination.SCOPE) {
                                scopeSelectorViewModel.loadFolders()
                            }
                        }
                        TrashScreen(
                            viewModel = trashViewModel,
                            onNavigateBack = {
                                currentDestination = previousDestination
                                if (previousDestination == AppDestination.SCOPE) {
                                    scopeSelectorViewModel.loadFolders()
                                }
                            }
                        )
                    }
                }

                // Image compression confirmation dialog
                val batchToCompress = photosToCompress
                if (batchToCompress != null) {
                    AlertDialog(
                        onDismissRequest = { if (!isCompressing) photosToCompress = null },
                        title = { Text("Comprimir ${batchToCompress.size} fotos") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (isCompressing) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text("Comprimiendo en ${appSettings.compressionFormat.label} (${appSettings.compressionQuality}%)…")
                                } else if (compressionEstimate == null) {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    Text("Calculando ahorro estimado…")
                                } else {
                                    val est = compressionEstimate!!
                                    Text("Original: ${StorageFormatter.formatBytes(est.originalTotalBytes)}")
                                    Text("Estimado: ${StorageFormatter.formatBytes(est.estimatedCompressedBytes)}")
                                    Text(
                                        text = "Ahorro estimado: ${StorageFormatter.formatBytes(est.estimatedSavedBytes)}",
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Formato: ${appSettings.compressionFormat.label} (${appSettings.compressionQuality}%) · EXIF: ${if (appSettings.keepExifOnCompress) "Mantener" else "Eliminar"}. Las originales se enviarán a la papelera de forma segura.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = !isCompressing && compressionEstimate != null,
                                onClick = {
                                    isCompressing = true
                                    coroutineScope.launch {
                                        val result = app.imageCompressor.compressAndSave(
                                            photos = batchToCompress,
                                            quality = appSettings.compressionQuality,
                                            format = appSettings.compressionFormat,
                                            keepExif = appSettings.keepExifOnCompress
                                        )
                                        isCompressing = false
                                        photosToCompress = null

                                        if (result.compressedCount > 0) {
                                            app.appSettingsPreferences.recordCleanup(
                                                result.savedBytes,
                                                result.compressedCount
                                            )
                                            reviewViewModel.showMessage(
                                                "${result.compressedCount} fotos comprimidas · Ahorro: ${StorageFormatter.formatBytes(result.savedBytes)}"
                                            )
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                                                result.originalUrisToTrash.isNotEmpty()
                                            ) {
                                                reviewViewModel.prepareTrashBatch(result.originalPhotoIds)
                                                val pendingIntent = MediaStore.createTrashRequest(
                                                    contentResolver,
                                                    result.originalUrisToTrash,
                                                    true
                                                )
                                                compressTrashLauncher.launch(
                                                    IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                                                )
                                            }
                                        }
                                    }
                                }
                            ) {
                                Text("Comprimir")
                            }
                        },
                        dismissButton = {
                            TextButton(
                                enabled = !isCompressing,
                                onClick = { photosToCompress = null }
                            ) {
                                Text("Cancelar")
                            }
                        }
                    )
                }
            }
        }
    }
}
