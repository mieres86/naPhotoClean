package com.naphotoclean.app

import android.app.Application
import com.naphotoclean.app.data.local.NaPhotoCleanDatabase

class NaPhotoCleanApp : Application() {

    lateinit var database: NaPhotoCleanDatabase
        private set

    override fun onCreate() {
        super.onCreate()
        database = NaPhotoCleanDatabase.getInstance(this)
    }
}
