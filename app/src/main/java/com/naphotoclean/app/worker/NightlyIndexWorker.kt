package com.naphotoclean.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.naphotoclean.app.NaPhotoCleanApp
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Silent nightly background indexer that runs only while the device is charging
 * and battery is not low, indexing new photos/videos into Room.
 */
class NightlyIndexWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? NaPhotoCleanApp ?: return Result.success()
        if (!app.appSettingsPreferences.settings.value.nightlyIndexEnabled) {
            return Result.success()
        }

        return runCatching {
            app.photoAnalysisEngine.startAnalysis(bucketIds = null)
            // Wait until the engine reaches a terminal state
            app.photoAnalysisEngine.progress.first { !it.isRunning && it.status.name != "IDLE" }
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "naphotoclean_nightly_index"

        fun syncSchedule(context: Context, enabled: Boolean) {
            val workManager = WorkManager.getInstance(context)
            if (!enabled) {
                workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }

            val constraints = Constraints.Builder()
                .setRequiresCharging(true)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<NightlyIndexWorker>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            workManager.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
