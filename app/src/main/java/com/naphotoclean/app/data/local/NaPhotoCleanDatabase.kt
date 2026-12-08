package com.naphotoclean.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.naphotoclean.app.data.local.dao.PhotoAnalysisDao
import com.naphotoclean.app.data.local.entity.PhotoAnalysisEntity

@Database(
    entities = [PhotoAnalysisEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NaPhotoCleanDatabase : RoomDatabase() {

    abstract fun photoAnalysisDao(): PhotoAnalysisDao

    companion object {
        private const val DATABASE_NAME = "naphotoclean.db"

        @Volatile
        private var instance: NaPhotoCleanDatabase? = null

        fun getInstance(context: Context): NaPhotoCleanDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NaPhotoCleanDatabase::class.java,
                    DATABASE_NAME
                ).build().also { instance = it }
            }
        }
    }
}
