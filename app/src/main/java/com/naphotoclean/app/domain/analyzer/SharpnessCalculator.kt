package com.naphotoclean.app.domain.analyzer

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Estimates image sharpness using the variance of the discrete 3x3 Laplacian operator.
 * Lower values indicate blurrier images; higher values indicate sharper edges.
 */
object SharpnessCalculator {

    private const val ANALYSIS_MAX_DIM = 128

    fun computeSharpness(bitmap: Bitmap): Double {
        val maxSide = maxOf(bitmap.width, bitmap.height)
        val working = if (maxSide > ANALYSIS_MAX_DIM) {
            val scale = ANALYSIS_MAX_DIM.toFloat() / maxSide.toFloat()
            val w = (bitmap.width * scale).toInt().coerceAtLeast(3)
            val h = (bitmap.height * scale).toInt().coerceAtLeast(3)
            Bitmap.createScaledBitmap(bitmap, w, h, true)
        } else {
            bitmap
        }

        return try {
            val w = working.width
            val h = working.height
            if (w < 3 || h < 3) return 0.0

            val pixels = IntArray(w * h)
            working.getPixels(pixels, 0, w, 0, 0, w, h)
            val gray = IntArray(pixels.size) { i ->
                val p = pixels[i]
                (299 * Color.red(p) + 587 * Color.green(p) + 114 * Color.blue(p)) / 1000
            }
            computeLaplacianVariance(gray, w, h)
        } finally {
            if (working !== bitmap) {
                working.recycle()
            }
        }
    }

    /**
     * Pure-Kotlin variance of the 3x3 Laplacian response over a grayscale image buffer.
     */
    fun computeLaplacianVariance(gray: IntArray, width: Int, height: Int): Double {
        if (width < 3 || height < 3) return 0.0
        require(gray.size == width * height) {
            "Expected ${width * height} grayscale pixels, got ${gray.size}"
        }

        var count = 0L
        var mean = 0.0
        var m2 = 0.0

        for (y in 1 until height - 1) {
            val row = y * width
            val prevRow = (y - 1) * width
            val nextRow = (y + 1) * width
            for (x in 1 until width - 1) {
                val laplacian = (
                    gray[prevRow + x] +
                        gray[nextRow + x] +
                        gray[row + x - 1] +
                        gray[row + x + 1] -
                        4 * gray[row + x]
                    ).toDouble()

                // Welford's online variance algorithm for numerical stability
                count++
                val delta = laplacian - mean
                mean += delta / count
                val delta2 = laplacian - mean
                m2 += delta * delta2
            }
        }

        return if (count > 1) m2 / count else 0.0
    }
}
