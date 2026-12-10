package com.naphotoclean.app.domain.analyzer

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Detects accidental dark / pocket photos by computing mean grayscale luminance (0..255).
 */
object DarkPhotoDetector {

    fun isDarkPhoto(bitmap: Bitmap, luminanceThreshold: Double = 28.0): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false

        val step = (maxOf(w, h) / 64).coerceAtLeast(1)
        val sampled = ArrayList<Int>((w / step + 1) * (h / step + 1))
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val p = bitmap.getPixel(x, y)
                val gray = (299 * Color.red(p) + 587 * Color.green(p) + 114 * Color.blue(p)) / 1000
                sampled.add(gray)
                x += step
            }
            y += step
        }

        return isDarkFromGrayscale(sampled.toIntArray(), luminanceThreshold)
    }

    fun computeMeanLuminance(grayPixels: IntArray): Double {
        if (grayPixels.isEmpty()) return 255.0
        var sum = 0L
        for (g in grayPixels) {
            sum += g.coerceIn(0, 255)
        }
        return sum.toDouble() / grayPixels.size.toDouble()
    }

    fun isDarkFromGrayscale(grayPixels: IntArray, luminanceThreshold: Double = 28.0): Boolean {
        return computeMeanLuminance(grayPixels) < luminanceThreshold
    }
}
