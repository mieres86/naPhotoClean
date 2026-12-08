package com.naphotoclean.app.domain.analyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PerceptualHasherTest {

    @Test
    fun `horizontal decreasing gradient produces all 1 bits`() {
        // Every pixel is strictly brighter than the one to its right -> all 64 bits set
        val gray = IntArray(PerceptualHasher.HASH_WIDTH * PerceptualHasher.HASH_HEIGHT) { idx ->
            val x = idx % PerceptualHasher.HASH_WIDTH
            255 - x * 25
        }
        val hash = PerceptualHasher.computeDHashFromGrayscale9x8(gray)
        assertEquals(-1L, hash) // 0xFFFFFFFFFFFFFFFF
    }

    @Test
    fun `horizontal increasing gradient produces all 0 bits`() {
        val gray = IntArray(PerceptualHasher.HASH_WIDTH * PerceptualHasher.HASH_HEIGHT) { idx ->
            val x = idx % PerceptualHasher.HASH_WIDTH
            x * 25
        }
        val hash = PerceptualHasher.computeDHashFromGrayscale9x8(gray)
        assertEquals(0L, hash)
    }

    @Test
    fun `hamming distance measures differing bits accurately`() {
        assertEquals(0, PerceptualHasher.hammingDistance(0b101010L, 0b101010L))
        assertEquals(64, PerceptualHasher.hammingDistance(0L, -1L))
        assertEquals(2, PerceptualHasher.hammingDistance(0b1111L, 0b1001L))
    }

    @Test
    fun `small perturbation keeps hamming distance low`() {
        val base = IntArray(PerceptualHasher.HASH_WIDTH * PerceptualHasher.HASH_HEIGHT) { idx ->
            val x = idx % PerceptualHasher.HASH_WIDTH
            val y = idx / PerceptualHasher.HASH_WIDTH
            ((x * 30 + y * 10) % 255)
        }
        val perturbed = base.copyOf()
        perturbed[0] = 250 // flip only the very first comparison

        val hashA = PerceptualHasher.computeDHashFromGrayscale9x8(base)
        val hashB = PerceptualHasher.computeDHashFromGrayscale9x8(perturbed)
        val distance = PerceptualHasher.hammingDistance(hashA, hashB)

        assertTrue("Expected small distance, got $distance", distance in 1..2)
    }
}
