package com.naphotoclean.app.domain.analyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SharpnessCalculatorTest {

    @Test
    fun `uniform image has zero laplacian variance`() {
        val width = 16
        val height = 16
        val flat = IntArray(width * height) { 128 }

        val variance = SharpnessCalculator.computeLaplacianVariance(flat, width, height)
        assertEquals(0.0, variance, 0.0001)
    }

    @Test
    fun `checkerboard pattern has much higher variance than smooth gradient`() {
        val width = 16
        val height = 16
        val checkerboard = IntArray(width * height) { idx ->
            val x = idx % width
            val y = idx / width
            if ((x + y) % 2 == 0) 0 else 255
        }
        val smooth = IntArray(width * height) { idx ->
            val x = idx % width
            x * 16
        }

        val sharpScore = SharpnessCalculator.computeLaplacianVariance(checkerboard, width, height)
        val smoothScore = SharpnessCalculator.computeLaplacianVariance(smooth, width, height)

        assertTrue("Expected sharp score ($sharpScore) >> smooth score ($smoothScore)", sharpScore > 1000.0 && sharpScore > smoothScore)
    }
}
