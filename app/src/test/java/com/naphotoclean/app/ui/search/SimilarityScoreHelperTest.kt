package com.naphotoclean.app.ui.search

import org.junit.Assert.assertEquals
import org.junit.Test

class SimilarityScoreHelperTest {

    @Test
    fun `converts hamming distance to similarity percentage`() {
        assertEquals(100, SimilarityScoreHelper.similarityPercent(0))
        assertEquals(0, SimilarityScoreHelper.similarityPercent(64))
        assertEquals(50, SimilarityScoreHelper.similarityPercent(32))
        assertEquals(84, SimilarityScoreHelper.similarityPercent(10))
    }

    @Test
    fun `converts minimum similarity percentage to max hamming distance`() {
        assertEquals(0, SimilarityScoreHelper.maxHammingDistanceForPercent(100))
        assertEquals(32, SimilarityScoreHelper.maxHammingDistanceForPercent(50))
        assertEquals(10, SimilarityScoreHelper.maxHammingDistanceForPercent(85))
    }
}
