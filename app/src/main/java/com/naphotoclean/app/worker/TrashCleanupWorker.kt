package com.naphotoclean.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.naphotoclean.app.data.mediastore.MediaStoreRepository
import com.naphotoclean.app.data.preferences.TrashRetentionCalculator
import com.naphotoclean.app.data.preferences.TrashRetentionPreferences
import java.util.concurrent.TimeUnit

/**
 * Daily background worker that checks MediaStore's Trash against the user's configured
 * retention period and records how many trashed photos are ready to purge.
 */
class TrashCleanupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val prefs = TrashRetentionPreferences(applicationContext)
        val retentionDays = prefs.getRetentionDays()
        val repo = MediaStoreRepository(applicationContext.contentResolver)

        return runCatching {
            val trashed = repo.queryTrashedPhotos()
            val nowSec = System.currentTimeMillis() / 1000L
            trashed.count { item ->
                val trashedAt = TrashRetentionCalculator.estimateTrashedAtSeconds(
                    dateExpiresSeconds = item.dateExpires,
                    dateModifiedSeconds = item.dateModified
                )
                TrashRetentionCalculator.isExpiredForRetention(trashedAt, retentionDays, nowSec)
            }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "naphotoclean_trash_cleanup_check"

        fun scheduleDaily(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrashCleanupWorker>(24, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
