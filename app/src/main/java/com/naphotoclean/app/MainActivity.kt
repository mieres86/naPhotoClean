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
import com.naphotoclean.app.ui.review.ReviewScreen
import com.naphotoclean.app.ui.review.ReviewViewModel
import com.naphotoclean.app.ui.scope.ScopeSelectorScreen
import com.naphotoclean.app.ui.scope.ScopeSelectorViewModel
import com.naphotoclean.app.ui.theme.NaPhotoCleanTheme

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
            photoAnalysisEngine = app.photoAnalysisEngine,
            contentResolver = contentResolver
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NaPhotoCleanTheme {
                var showingReview by rememberSaveable { mutableStateOf(false) }

                if (showingReview) {
                    BackHandler {
                        showingReview = false
                        scopeSelectorViewModel.loadFolders()
                    }
                    ReviewScreen(
                        viewModel = reviewViewModel,
                        onNavigateBack = {
                            showingReview = false
                            scopeSelectorViewModel.loadFolders()
                        }
                    )
                } else {
                    ScopeSelectorScreen(
                        viewModel = scopeSelectorViewModel,
                        onAnalysisCompleted = { bucketIds, _ ->
                            reviewViewModel.bindScope(bucketIds)
                            showingReview = true
                        }
                    )
                }
            }
        }
    }
}
