package com.naphotoclean.app.domain.analyzer

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.util.Size

/**
 * Loads memory-safe rescaled thumbnails (~224x224 px) from MediaStore using
 * [ContentResolver.loadThumbnail] on Android 10+ with an [BitmapFactory.Options.inSampleSize]
 * fallback for older devices or unsupported formats.
 *
 * Callers are responsible for recycling the returned [Bitmap].
 */
class ThumbnailLoader(
    private val contentResolver: ContentResolver
) {

    fun loadThumbnail(
        contentUriString: String,
        targetSizePx: Int = 224,
        cancellationSignal: CancellationSignal? = null
    ): Bitmap? {
        val uri = Uri.parse(contentUriString)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val loaded = runCatching {
                contentResolver.loadThumbnail(
                    uri,
                    Size(targetSizePx, targetSizePx),
                    cancellationSignal
                )
            }.getOrNull()

            if (loaded != null) {
                return ensureArgb8888AndBounded(loaded, targetSizePx)
            }
        }

        return decodeSampledBitmap(uri, targetSizePx)
    }

    private fun decodeSampledBitmap(uri: Uri, targetSizePx: Int): Bitmap? {
        val boundsOptions = BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOptions)
            }
        }.onFailure { return null }

        val srcWidth = boundsOptions.outWidth
        val srcHeight = boundsOptions.outHeight
        if (srcWidth <= 0 || srcHeight <= 0) return null

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(srcWidth, srcHeight, targetSizePx, targetSizePx)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }

        val decoded = runCatching {
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOptions)
            }
        }.getOrNull() ?: return null

        return ensureArgb8888AndBounded(decoded, targetSizePx)
    }

    private fun ensureArgb8888AndBounded(bitmap: Bitmap, maxDimension: Int): Bitmap {
        var current = bitmap

        val maxSide = maxOf(current.width, current.height)
        if (maxSide > maxDimension * 2) {
            val scale = maxDimension.toFloat() / maxSide.toFloat()
            val newW = (current.width * scale).toInt().coerceAtLeast(1)
            val newH = (current.height * scale).toInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(current, newW, newH, true)
            if (scaled !== current) {
                current.recycle()
                current = scaled
            }
        }

        if (current.config != Bitmap.Config.ARGB_8888) {
            val converted = current.copy(Bitmap.Config.ARGB_8888, false)
            if (converted != null && converted !== current) {
                current.recycle()
                current = converted
            }
        }

        return current
    }

    private fun calculateInSampleSize(
        width: Int,
        height: Int,
        reqWidth: Int,
        reqHeight: Int
    ): Int {
        var inSampleSize = 1
        if (height > reqHeight || width > reqWidth) {
            val halfHeight = height / 2
            val halfWidth = width / 2
            while ((halfHeight / inSampleSize) >= reqHeight &&
                (halfWidth / inSampleSize) >= reqWidth
            ) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }
}
