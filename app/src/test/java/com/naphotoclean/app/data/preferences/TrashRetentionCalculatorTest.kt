package com.naphotoclean.app.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashRetentionCalculatorTest {

    private val daySec = 86_400L

    @Test
    fun `estimates trashed timestamp from Android 30-day DATE_EXPIRES`() {
        val now = 1_700_000_000L
        val dateExpires = now + 25 * daySec // trashed 5 days ago
        val trashedAt = TrashRetentionCalculator.estimateTrashedAtSeconds(dateExpires, dateModifiedSeconds = 0L)
        assertEquals(now - 5 * daySec, trashedAt)
    }

    @Test
    fun `calculates remaining days and expiration for custom retention`() {
        val now = 1_700_000_000L
        val trashed5DaysAgo = now - 5 * daySec

        // With 7-day retention -> 2 days remaining, not expired
        assertEquals(2, TrashRetentionCalculator.daysRemainingForRetention(trashed5DaysAgo, 7, now))
        assertFalse(TrashRetentionCalculator.isExpiredForRetention(trashed5DaysAgo, 7, now))

        // With 3-day retention -> 0 days remaining, expired
        assertEquals(0, TrashRetentionCalculator.daysRemainingForRetention(trashed5DaysAgo, 3, now))
        assertTrue(TrashRetentionCalculator.isExpiredForRetention(trashed5DaysAgo, 3, now))
    }
}
