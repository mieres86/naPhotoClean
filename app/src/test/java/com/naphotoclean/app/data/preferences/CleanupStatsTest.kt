package com.naphotoclean.app.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class CleanupStatsTest {

    @Test
    fun `accumulates freed bytes and cleaned items safely`() {
        val initial = CleanupStats(totalBytesFreed = 10_000L, totalItemsCleaned = 2)
        val afterFirst = CleanupStatsCalculator.accumulate(initial, 50_000L, 5)
        assertEquals(60_000L, afterFirst.totalBytesFreed)
        assertEquals(7, afterFirst.totalItemsCleaned)

        // Negative values should never reduce historical totals
        val afterInvalid = CleanupStatsCalculator.accumulate(afterFirst, -500L, -3)
        assertEquals(60_000L, afterInvalid.totalBytesFreed)
        assertEquals(7, afterInvalid.totalItemsCleaned)
    }
}
