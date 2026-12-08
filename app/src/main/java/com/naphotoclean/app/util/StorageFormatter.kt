package com.naphotoclean.app.util

import java.util.Locale

object StorageFormatter {

    private const val KB = 1024.0
    private const val MB = KB * 1024.0
    private const val GB = MB * 1024.0

    fun formatBytes(bytes: Long): String {
        val safeBytes = bytes.coerceAtLeast(0L).toDouble()
        return when {
            safeBytes >= GB -> String.format(Locale.getDefault(), "%.2f GB", safeBytes / GB)
            safeBytes >= MB -> String.format(Locale.getDefault(), "%.1f MB", safeBytes / MB)
            safeBytes >= KB -> String.format(Locale.getDefault(), "%.0f KB", safeBytes / KB)
            else -> "${bytes.coerceAtLeast(0L)} B"
        }
    }
}
