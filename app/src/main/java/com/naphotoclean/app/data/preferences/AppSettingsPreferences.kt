package com.naphotoclean.app.data.preferences

import android.content.Context
import com.naphotoclean.app.domain.analyzer.AnalyzerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class CompressionFormat(val label: String, val extension: String, val mimeType: String) {
    JPEG("JPEG", "jpg", "image/jpeg"),
    WEBP("WebP", "webp", "image/webp")
}

data class AppSettings(
    val maxHammingDistance: Int = 10,
    val blurryThreshold: Int = 80,
    val memeThreshold: Int = 60,
    val heavyVideoMb: Int = 50,
    val nightlyIndexEnabled: Boolean = false,
    val spaceAlertThresholdMb: Int = 500,
    val compressionQuality: Int = 80,
    val compressionFormat: CompressionFormat = CompressionFormat.JPEG,
    val keepExifOnCompress: Boolean = true
) {
    fun toAnalyzerConfig(): AnalyzerConfig = AnalyzerConfig(
        maxHammingDistanceForSimilar = maxHammingDistance,
        blurryLaplacianThreshold = blurryThreshold.toDouble(),
        memeScoreThreshold = memeThreshold,
        heavyVideoMb = heavyVideoMb
    )
}

data class CleanupStats(
    val totalBytesFreed: Long = 0L,
    val totalItemsCleaned: Int = 0
)

object CleanupStatsCalculator {
    fun accumulate(current: CleanupStats, addedBytes: Long, addedItems: Int): CleanupStats {
        return CleanupStats(
            totalBytesFreed = current.totalBytesFreed + addedBytes.coerceAtLeast(0L),
            totalItemsCleaned = current.totalItemsCleaned + addedItems.coerceAtLeast(0)
        )
    }
}

class AppSettingsPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(readSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _stats = MutableStateFlow(readStats())
    val stats: StateFlow<CleanupStats> = _stats.asStateFlow()

    fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        val next = transform(_settings.value)
        prefs.edit()
            .putInt(KEY_HAMMING, next.maxHammingDistance)
            .putInt(KEY_BLUR, next.blurryThreshold)
            .putInt(KEY_MEME, next.memeThreshold)
            .putInt(KEY_HEAVY_VIDEO_MB, next.heavyVideoMb)
            .putBoolean(KEY_NIGHTLY_INDEX, next.nightlyIndexEnabled)
            .putInt(KEY_SPACE_ALERT_MB, next.spaceAlertThresholdMb)
            .putInt(KEY_COMPRESS_QUALITY, next.compressionQuality)
            .putString(KEY_COMPRESS_FORMAT, next.compressionFormat.name)
            .putBoolean(KEY_KEEP_EXIF, next.keepExifOnCompress)
            .apply()
        _settings.value = next
        return next
    }

    fun recordCleanup(bytesFreed: Long, itemsCleaned: Int) {
        if (bytesFreed <= 0L && itemsCleaned <= 0) return
        val next = CleanupStatsCalculator.accumulate(_stats.value, bytesFreed, itemsCleaned)
        prefs.edit()
            .putLong(KEY_TOTAL_BYTES_FREED, next.totalBytesFreed)
            .putInt(KEY_TOTAL_ITEMS_CLEANED, next.totalItemsCleaned)
            .apply()
        _stats.value = next
    }

    private fun readSettings(): AppSettings {
        val formatName = prefs.getString(KEY_COMPRESS_FORMAT, CompressionFormat.JPEG.name)
        val format = runCatching { CompressionFormat.valueOf(formatName ?: "") }
            .getOrDefault(CompressionFormat.JPEG)
        return AppSettings(
            maxHammingDistance = prefs.getInt(KEY_HAMMING, 10).coerceIn(2, 20),
            blurryThreshold = prefs.getInt(KEY_BLUR, 80).coerceIn(20, 200),
            memeThreshold = prefs.getInt(KEY_MEME, 60).coerceIn(30, 90),
            heavyVideoMb = prefs.getInt(KEY_HEAVY_VIDEO_MB, 50).coerceIn(10, 500),
            nightlyIndexEnabled = prefs.getBoolean(KEY_NIGHTLY_INDEX, false),
            spaceAlertThresholdMb = prefs.getInt(KEY_SPACE_ALERT_MB, 500).coerceIn(100, 5000),
            compressionQuality = prefs.getInt(KEY_COMPRESS_QUALITY, 80).coerceIn(40, 95),
            compressionFormat = format,
            keepExifOnCompress = prefs.getBoolean(KEY_KEEP_EXIF, true)
        )
    }

    private fun readStats(): CleanupStats {
        return CleanupStats(
            totalBytesFreed = prefs.getLong(KEY_TOTAL_BYTES_FREED, 0L).coerceAtLeast(0L),
            totalItemsCleaned = prefs.getInt(KEY_TOTAL_ITEMS_CLEANED, 0).coerceAtLeast(0)
        )
    }

    companion object {
        private const val PREFS_NAME = "naphotoclean_app_settings"
        private const val KEY_HAMMING = "hamming"
        private const val KEY_BLUR = "blur"
        private const val KEY_MEME = "meme"
        private const val KEY_HEAVY_VIDEO_MB = "heavy_video_mb"
        private const val KEY_NIGHTLY_INDEX = "nightly_index_enabled"
        private const val KEY_SPACE_ALERT_MB = "space_alert_mb"
        private const val KEY_COMPRESS_QUALITY = "compress_quality"
        private const val KEY_COMPRESS_FORMAT = "compress_format"
        private const val KEY_KEEP_EXIF = "keep_exif"
        private const val KEY_TOTAL_BYTES_FREED = "total_bytes_freed"
        private const val KEY_TOTAL_ITEMS_CLEANED = "total_items_cleaned"
    }
}
