package com.naphotoclean.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.naphotoclean.app.ui.scope.ScopeSelectorScreen
import com.naphotoclean.app.ui.scope.ScopeSelectorViewModel
import com.naphotoclean.app.ui.theme.NaPhotoCleanTheme

class MainActivity : ComponentActivity() {

    private val scopeSelectorViewModel: ScopeSelectorViewModel by viewModels {
        val app = application as NaPhotoCleanApp
        ScopeSelectorViewModel.Factory(
            mediaStoreRepository = app.mediaStoreRepository,
            photoSyncRepository = app.photoSyncRepository
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            NaPhotoCleanTheme {
                ScopeSelectorScreen(
                    viewModel = scopeSelectorViewModel,
                    onStartAnalysis = { _, _ ->
                        // Phase 3 hook: launch WorkManager on-device AI & similarity analysis
                    }
                )
            }
        }
    }
}
