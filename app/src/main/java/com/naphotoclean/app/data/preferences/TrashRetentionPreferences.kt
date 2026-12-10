package com.naphotoclean.app.data.preferences

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ceil

/**
 * Pure-Kotlin helper calculating remaining days and expiration status for trashed items
 * against the user's configured retention period (1..30 days).
 */
object TrashRetentionCalculator {
    const val ANDROID_DEFAULT_TRASH_DAYS = 30
    private const val SECONDS_PER_DAY = 86_400L

    /**
     * Computes when the photo was trashed (epoch seconds) using MediaStore's DATE_EXPIRES
     * (which Android sets to trashedAt + 30 days) or falling back to dateModified.
     */
    fun estimateTrashedAtSeconds(dateExpiresSeconds: Long?, dateModifiedSeconds: Long): Long {
        return if (dateExpiresSeconds != null && dateExpiresSeconds > 0L) {
            (dateExpiresSeconds - ANDROID_DEFAULT_TRASH_DAYS * SECONDS_PER_DAY).coerceAtLeast(0L)
        } else {
            dateModifiedSeconds
        }
    }

    /**
     * Returns days remaining before the item exceeds [retentionDays] (0 means already expired).
     */
    fun daysRemainingForRetention(
        trashedAtSeconds: Long,
        retentionDays: Int,
        nowSeconds: Long = System.currentTimeMillis() / 1000L
    ): Int {
        val clampedRetention = retentionDays.coerceIn(1, ANDROID_DEFAULT_TRASH_DAYS)
        val deadlineSeconds = trashedAtSeconds + clampedRetention * SECONDS_PER_DAY
        val remainingSeconds = deadlineSeconds - nowSeconds
        if (remainingSeconds <= 0L) return 0
        return ceil(remainingSeconds.toDouble() / SECONDS_PER_DAY.toDouble()).toInt()
    }

    fun isExpiredForRetention(
        trashedAtSeconds: Long,
        retentionDays: Int,
        nowSeconds: Long = System.currentTimeMillis() / 1000L
    ): Boolean {
        return daysRemainingForRetention(trashedAtSeconds, retentionDays, nowSeconds) == 0
    }
}

class TrashRetentionPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _retentionDays = MutableStateFlow(readRetentionDays())
    val retentionDays: StateFlow<Int> = _retentionDays.asStateFlow()

    fun getRetentionDays(): Int = _retentionDays.value

    fun setRetentionDays(days: Int) {
        val clamped = days.coerceIn(1, TrashRetentionCalculator.ANDROID_DEFAULT_TRASH_DAYS)
        prefs.edit().putInt(KEY_RETENTION_DAYS, clamped).apply()
        _retentionDays.value = clamped
    }

    private fun readRetentionDays(): Int {
        return prefs.getInt(KEY_RETENTION_DAYS, TrashRetentionCalculator.ANDROID_DEFAULT_TRASH_DAYS)
            .coerceIn(1, TrashRetentionCalculator.ANDROID_DEFAULT_TRASH_DAYS)
    }

    companion object {
        private const val PREFS_NAME = "naphotoclean_trash_prefs"
        private const val KEY_RETENTION_DAYS = "trash_retention_days"
    }
}
