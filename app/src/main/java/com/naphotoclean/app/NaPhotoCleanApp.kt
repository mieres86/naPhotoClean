package com.naphotoclean.app

import android.app.Application
import com.naphotoclean.app.data.local.NaPhotoCleanDatabase
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.repository.PhotoSyncRepository

class NaPhotoCleanApp : Application() {

    lateinit var database: NaPhotoCleanDatabase
        private set

    lateinit var mediaStoreRepository: MediaStoreRepository
        private set

    lateinit var photoSyncRepository: PhotoSyncRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = NaPhotoCleanDatabase.getInstance(this)
        mediaStoreRepository = MediaStoreRepository(contentResolver)
        photoSyncRepository = PhotoSyncRepository(
            mediaStoreRepository = mediaStoreRepository,
            analyzedPhotoDao = database.analyzedPhotoDao()
        )
    }
}
