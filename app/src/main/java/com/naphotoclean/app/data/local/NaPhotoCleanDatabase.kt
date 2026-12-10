package com.naphotoclean.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.naphotoclean.app.data.local.dao.AnalyzedPhotoDao
import com.naphotoclean.app.data.local.entity.AnalyzedPhotoEntity

@Database(
    entities = [AnalyzedPhotoEntity::class],
    version = 4,
    exportSchema = false
)
abstract class NaPhotoCleanDatabase : RoomDatabase() {

    abstract fun analyzedPhotoDao(): AnalyzedPhotoDao

    companion object {
        private const val DATABASE_NAME = "naphotoclean.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN isReviewed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN analysisSessionId INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analyzed_photos_isReviewed ON analyzed_photos(isReviewed)")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN isMeme INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN memeScore INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN memeAnalyzed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analyzed_photos_isMeme ON analyzed_photos(isMeme)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN mediaType TEXT NOT NULL DEFAULT 'PHOTO'")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN durationMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN isDocument INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN isDark INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN isProtected INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE analyzed_photos ADD COLUMN dateTaken INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analyzed_photos_isProtected ON analyzed_photos(isProtected)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_analyzed_photos_mediaType ON analyzed_photos(mediaType)")
            }
        }

        @Volatile
        private var instance: NaPhotoCleanDatabase? = null

        fun getInstance(context: Context): NaPhotoCleanDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    NaPhotoCleanDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
        }
    }
}
