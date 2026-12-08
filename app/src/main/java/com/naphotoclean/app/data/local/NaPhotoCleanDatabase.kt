package com.naphotoclean.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity

@Database(
    entities = [AnalyzedPhotoEntity::class],
    version = 1,
    exportSchema = false
)
abstract class NaPhotoCleanDatabase : RoomDatabase() {

    abstract fun analyzedPhotoDao(): AnalyzedPhotoDao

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
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
