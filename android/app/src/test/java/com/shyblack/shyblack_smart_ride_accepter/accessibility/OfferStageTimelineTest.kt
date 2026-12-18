package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** UNIT (2026-12-18): per-offer stage timeline; numbers only. */
class OfferStageTimelineTest {
    private fun timeline(ocrAt: Long? = null) = OfferStageTimeline(
        recordId = "r1",
        platform = "uber",
        appearedAt = OfferStageTimeline.appearedAt(eventAt = 1_000L, deliveryMs = 150L),
        detectedAt = 1_000L,
        ocrAt = ocrAt,
        fareReadAt = 1_300L,
        fareValidatedAt = 1_302L,
    )

    @Test
    fun `every stage gap is reported`() {
        val t = timeline(ocrAt = 1_280L)
        t.markSafety(1_320L)
        t.markAttempt(1_900L)
        assertTrue(t.markResult(2_500L, "CONFIRMED:verified"))
        val line = t.line()
        for (part in listOf(
            "appearedToDetectedMs=150", "detectedToOcrMs=280", "detectedToFareReadMs=300",
            "fareReadToValidatedMs=2", "validatedToSafetyMs=18", "safetyToAttemptMs=580",
            "attemptToResultMs=600", "appearedToAttemptMs=1050", "appearedToResultMs=1650",
            "result=CONFIRMED:verified",
        )) {
            assertTrue(part, line.contains(part))
        }
    }

    @Test
    fun `blocked offer reports missing stages as -1 and keeps the first result`() {
        val t = timeline()
        assertTrue(t.markResult(1_400L, "blocked:phone_call"))
        assertFalse(t.markResult(1_500L, "CONFIRMED:x"))
        val line = t.line()
        assertTrue(line.contains("detectedToOcrMs=-1"))
        assertTrue(line.contains("safetyToAttemptMs=-1"))
        assertTrue(line.contains("result=blocked:phone_call"))
        assertFalse(line.contains("CONFIRMED"))
    }

    @Test
    fun `unknown delivery delay means appeared equals detected`() {
        assertEquals(500L, OfferStageTimeline.appearedAt(500L, -1L))
        assertEquals(500L, OfferStageTimeline.appearedAt(500L, 0L))
        assertEquals(400L, OfferStageTimeline.appearedAt(500L, 100L))
    }
}
