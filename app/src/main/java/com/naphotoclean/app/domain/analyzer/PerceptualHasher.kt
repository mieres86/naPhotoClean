package com.naphotoclean.app.domain.analyzer

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Computes a 64-bit difference hash (dHash) from a 9x8 grayscale thumbnail
 * and measures visual similarity via Hamming distance.
 */
object PerceptualHasher {

    const val HASH_WIDTH = 9
    const val HASH_HEIGHT = 8

    /**
     * Scales [bitmap] to 9x8, converts to grayscale luminance, and computes its 64-bit dHash.
     */
    fun computeDHash(bitmap: Bitmap): Long {
        val scaled = Bitmap.createScaledBitmap(bitmap, HASH_WIDTH, HASH_HEIGHT, true)
        return try {
            val pixels = IntArray(HASH_WIDTH * HASH_HEIGHT)
            scaled.getPixels(pixels, 0, HASH_WIDTH, 0, 0, HASH_WIDTH, HASH_HEIGHT)
            val gray = IntArray(pixels.size) { index ->
                val pixel = pixels[index]
                val r = Color.red(pixel)
                val g = Color.green(pixel)
                val b = Color.blue(pixel)
                ((299 * r + 587 * g + 114 * b) / 1000)
            }
            computeDHashFromGrayscale9x8(gray)
        } finally {
            if (scaled !== bitmap) {
                scaled.recycle()
            }
        }
    }

    /**
     * Pure-Kotlin 64-bit dHash over a row-major 9x8 grayscale luminance buffer (72 ints).
     */
    fun computeDHashFromGrayscale9x8(grayPixels: IntArray): Long {
        require(grayPixels.size == HASH_WIDTH * HASH_HEIGHT) {
            "Expected ${HASH_WIDTH * HASH_HEIGHT} grayscale pixels, got ${grayPixels.size}"
        }
        var hash = 0L
        var bitIndex = 0
        for (y in 0 until HASH_HEIGHT) {
            val rowOffset = y * HASH_WIDTH
            for (x in 0 until HASH_HEIGHT) { // 8 comparisons per row
                if (grayPixels[rowOffset + x] > grayPixels[rowOffset + x + 1]) {
                    hash = hash or (1L shl bitIndex)
                }
                bitIndex++
            }
        }
        return hash
    }

    /**
     * Number of differing bits between two 64-bit perceptual hashes (0 = identical, 64 = opposite).
     */
    fun hammingDistance(hashA: Long, hashB: Long): Int {
        return java.lang.Long.bitCount(hashA xor hashB)
    }
}
