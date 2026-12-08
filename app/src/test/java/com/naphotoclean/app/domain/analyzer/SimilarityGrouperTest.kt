package com.naphotoclean.app.domain.analyzer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class SimilarityGrouperTest {

    @Test
    fun `groups similar photos within threshold and picks sharpest as best`() {
        val candidates = listOf(
            // Group A (distance 2 between 1 and 2, distance 3 between 1 and 3)
            SimilarityCandidate(mediaStoreId = 1L, dHash = 0b0000_0000L, sharpnessScore = 120.0, sizeBytes = 1000L),
            SimilarityCandidate(mediaStoreId = 2L, dHash = 0b0000_0011L, sharpnessScore = 285.5, sizeBytes = 1000L),
            SimilarityCandidate(mediaStoreId = 3L, dHash = 0b0000_0111L, sharpnessScore = 90.0, sizeBytes = 1000L),
            // Singleton (completely different hash)
            SimilarityCandidate(mediaStoreId = 4L, dHash = -1L, sharpnessScore = 300.0, sizeBytes = 1000L),
            // Group B (2 identical hashes)
            SimilarityCandidate(mediaStoreId = 5L, dHash = 0x0F0F_0F0F_0000_0000L, sharpnessScore = 50.0, sizeBytes = 500L),
            SimilarityCandidate(mediaStoreId = 6L, dHash = 0x0F0F_0F0F_0000_0001L, sharpnessScore = 180.0, sizeBytes = 800L)
        )

        val groups = SimilarityGrouper.groupSimilar(candidates, maxHammingDistance = 10)
        assertEquals(2, groups.size)

        val groupA = groups.first { it.memberIds.size == 3 }
        assertEquals(2L, groupA.bestPhotoId)
        assertEquals(listOf(2L, 1L, 3L), groupA.memberIds)

        val groupB = groups.first { it.memberIds.size == 2 }
        assertEquals(6L, groupB.bestPhotoId)
        assertEquals(listOf(6L, 5L), groupB.memberIds)

        val assignments = SimilarityGrouper.buildGroupAssignments(candidates, maxHammingDistance = 10)
        assertNotNull(assignments[1L])
        assertEquals(assignments[1L], assignments[2L])
        assertEquals(assignments[1L], assignments[3L])
        assertNull(assignments[4L])
        assertEquals(assignments[5L], assignments[6L])
    }

    @Test
    fun `returns empty groups when all photos exceed hamming threshold`() {
        val candidates = listOf(
            SimilarityCandidate(mediaStoreId = 1L, dHash = 0x0000_0000_0000_0000L, sharpnessScore = 100.0),
            SimilarityCandidate(mediaStoreId = 2L, dHash = 0x7FFF_0000_0000_0000L, sharpnessScore = 100.0),
            SimilarityCandidate(mediaStoreId = 3L, dHash = 0x0000_FFFF_0000_0000L, sharpnessScore = 100.0)
        )

        val groups = SimilarityGrouper.groupSimilar(candidates, maxHammingDistance = 10)
        assertEquals(0, groups.size)
    }
}
