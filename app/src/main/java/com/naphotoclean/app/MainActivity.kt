package com.naphotoclean.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.naphotoclean.app.domain.analyzer.ThumbnailLoader
import com.naphotoclean.app.ui.review.ReviewScreen
import com.naphotoclean.app.ui.review.ReviewViewModel
import com.naphotoclean.app.ui.scope.ScopeSelectorScreen
import com.naphotoclean.app.ui.scope.ScopeSelectorViewModel
import com.naphotoclean.app.ui.search.SimilarSearchScreen
import com.naphotoclean.app.ui.search.SimilarSearchViewModel
import com.naphotoclean.app.ui.theme.NaPhotoCleanTheme
import com.naphotoclean.app.ui.trash.TrashScreen
import com.naphotoclean.app.ui.trash.TrashViewModel

private enum class AppDestination {
    SCOPE,
    REVIEW,
    SIMILAR_SEARCH,
    TRASH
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
        setContent {
            NaPhotoCleanTheme {
                var currentDestination by rememberSaveable { mutableStateOf(AppDestination.SCOPE) }
                var previousDestination by rememberSaveable { mutableStateOf(AppDestination.SCOPE) }

                when (currentDestination) {
                    AppDestination.SCOPE -> {
                        ScopeSelectorScreen(
                            viewModel = scopeSelectorViewModel,
                            onOpenSimilarSearch = {
                                previousDestination = AppDestination.SCOPE
                                currentDestination = AppDestination.SIMILAR_SEARCH
                            },
                            onOpenTrash = {
                                previousDestination = AppDestination.SCOPE
                                currentDestination = AppDestination.TRASH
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
                            onNavigateBack = {
                                currentDestination = AppDestination.SCOPE
                                scopeSelectorViewModel.loadFolders()
                            }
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
            }
        }
    }
}
