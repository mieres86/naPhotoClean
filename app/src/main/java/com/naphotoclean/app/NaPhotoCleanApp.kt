package com.naphotoclean.app

import android.app.Application
import com.naphotoclean.app.data.local.NaPhotoCleanDatabase
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.preferences.TrashRetentionPreferences
import com.naphotoclean.app.data.repository.PhotoSyncRepository
import com.naphotoclean.app.domain.analyzer.AnalyzerConfig
import com.naphotoclean.app.domain.analyzer.MemeDetector
import com.naphotoclean.app.domain.analyzer.MlKitPersonDetector
import com.naphotoclean.app.domain.analyzer.PhotoAnalysisEngine
import com.naphotoclean.app.domain.analyzer.ThumbnailLoader
import com.naphotoclean.app.worker.TrashCleanupWorker

class NaPhotoCleanApp : Application() {

    lateinit var database: NaPhotoCleanDatabase
        private set

    lateinit var mediaStoreRepository: MediaStoreRepository
        private set

    lateinit var photoSyncRepository: PhotoSyncRepository
        private set

    lateinit var photoAnalysisEngine: PhotoAnalysisEngine
        private set

    lateinit var trashRetentionPreferences: TrashRetentionPreferences
        private set

    override fun onCreate() {
        super.onCreate()
        database = NaPhotoCleanDatabase.getInstance(this)
        mediaStoreRepository = MediaStoreRepository(contentResolver)
        photoSyncRepository = PhotoSyncRepository(
            mediaStoreRepository = mediaStoreRepository,
            analyzedPhotoDao = database.analyzedPhotoDao()
        )
        photoAnalysisEngine = PhotoAnalysisEngine(
            photoSyncRepository = photoSyncRepository,
            analyzedPhotoDao = database.analyzedPhotoDao(),
            thumbnailLoader = ThumbnailLoader(contentResolver),
            personDetector = MlKitPersonDetector(),
            memeDetector = MemeDetector(contentResolver),
            initialConfig = AnalyzerConfig()
        )
        trashRetentionPreferences = TrashRetentionPreferences(this)
        TrashCleanupWorker.scheduleDaily(this)
    }
}
