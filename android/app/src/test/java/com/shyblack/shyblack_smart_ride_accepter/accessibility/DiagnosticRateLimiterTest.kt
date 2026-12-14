package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fix 3 (UNIT): high-frequency diagnostics are summarised, not dropped. */
class DiagnosticRateLimiterTest {
    @Test
    fun summaryOncePerWindowWithCorrectStats() {
        val s = DiagnosticRateLimiter.LatencySummary("rapido-event-late", outlierMs = 1_000, windowMs = 5_000)
        val values = listOf(120L, 524L, 300L, 2_318L, 900L)
        var line: String? = null
        values.forEachIndexed { i, v -> line = s.add(v, now = i * 1_000L) ?: line }
        assertNull(line) // window (0..4 s) not closed yet
        val summary = s.add(200, now = 5_000)
        assertNotNull(summary)
        assertTrue(summary!!.startsWith("rapido-event-late-summary count=6 "))
        assertTrue(summary.contains("max=2318"))
        assertTrue(summary.contains("p50=524"))
        assertNull(s.add(150, now = 5_001)) // new window starts
    }

    @Test
    fun outliersAreFlagged() {
        val s = DiagnosticRateLimiter.LatencySummary("slow-inspection", outlierMs = 200)
        assertTrue(s.isOutlier(607))
        assertFalse(s.isOutlier(58))
    }

    @Test
    fun liveVolumeIsReduced() {
        // Live 07:50–08:00: 993 late events (~1.65/s). One summary per 5 s
        // plus outliers (≥ 1 s) replaces the per-event lines.
        val s = DiagnosticRateLimiter.LatencySummary("rapido-event-late", outlierMs = 1_000)
        var lines = 0
        for (i in 0 until 993) {
            val v = if (i % 10 == 0) 1_500L else 400L
            if (s.isOutlier(v)) lines++
            if (s.add(v, now = i * 604L) != null) lines++
        }
        assertTrue("lines=$lines", lines < 993 / 4)
    }

    @Test
    fun memoryIsBounded() {
        val s = DiagnosticRateLimiter.LatencySummary("x", outlierMs = 1_000, windowMs = Long.MAX_VALUE, maxSamples = 8)
        repeat(100_000) { s.add(it.toLong(), now = 0) }
        val field = s.javaClass.getDeclaredField("samples").apply { isAccessible = true }
        assertEquals(8, (field.get(s) as List<*>).size)
    }

    @Test
    fun changeOnlyCountsRepeats() {
        val c = DiagnosticRateLimiter.ChangeOnly()
        assertEquals(0, c.changed(9719, "selected|a"))
        assertNull(c.changed(9719, "selected|a"))
        assertNull(c.changed(9719, "selected|a"))
        assertEquals(2, c.changed(9719, "none|"))
        assertEquals(0, c.changed(9720, "selected|a"))
    }

    @Test
    fun changeOnlyKeysAreBounded() {
        val c = DiagnosticRateLimiter.ChangeOnly(maxKeys = 4)
        for (k in 0 until 100) c.changed(k, "s")
        // The oldest keys were evicted, so key 0 logs again.
        assertEquals(0, c.changed(0, "s"))
    }
}
