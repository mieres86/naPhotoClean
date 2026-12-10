package com.naphotoclean.app.domain.analyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DarkPhotoDetectorTest {

    @Test
    fun `classifies near-black pocket photo as dark`() {
        val darkPixels = IntArray(64) { 10 }
        assertEquals(10.0, DarkPhotoDetector.computeMeanLuminance(darkPixels), 0.01)
        assertTrue(DarkPhotoDetector.isDarkFromGrayscale(darkPixels, luminanceThreshold = 28.0))
    }

    @Test
    fun `does not classify normal lit photo as dark`() {
        val brightPixels = IntArray(64) { 145 }
        assertFalse(DarkPhotoDetector.isDarkFromGrayscale(brightPixels, luminanceThreshold = 28.0))
    }
}
