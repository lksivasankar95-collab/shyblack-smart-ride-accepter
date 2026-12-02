package com.shyblack.shyblack_smart_ride_accepter.accessibility

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DetectionCadenceTest {
    @Test
    fun doesNotTickBeforeStart() {
        val cadence = DetectionCadence(tickIntervalMs = 100L, ocrMinIntervalMs = 50L)

        assertFalse(cadence.onTick(1_000L))
        assertFalse(cadence.canOcr(1_000L))
        assertFalse(cadence.isRunning)
    }

    @Test
    fun ticksImmediatelyThenRespectsInterval() {
        val cadence = DetectionCadence(tickIntervalMs = 100L, ocrMinIntervalMs = 50L)
        cadence.start(1_000L)

        assertTrue(cadence.onTick(1_000L))
        assertFalse(cadence.onTick(1_050L))
        assertTrue(cadence.onTick(1_100L))
        assertTrue(cadence.isRunning)
    }

    @Test
    fun stopStopsTicksAndOcr() {
        val cadence = DetectionCadence(tickIntervalMs = 100L, ocrMinIntervalMs = 50L)
        cadence.start(1_000L)
        assertTrue(cadence.onTick(1_000L))

        cadence.stop()

        assertFalse(cadence.onTick(2_000L))
        assertFalse(cadence.canOcr(2_000L))
        assertFalse(cadence.isRunning)
    }

    @Test
    fun restartResetsTickBaseline() {
        val cadence = DetectionCadence(tickIntervalMs = 100L, ocrMinIntervalMs = 50L)
        cadence.start(1_000L)
        assertTrue(cadence.onTick(1_000L))
        cadence.stop()

        cadence.start(5_000L)

        assertTrue(cadence.onTick(5_000L))
    }

    @Test
    fun ocrIsThrottled() {
        val cadence = DetectionCadence(tickIntervalMs = 100L, ocrMinIntervalMs = 1_500L)
        cadence.start(1_000L)

        assertTrue(cadence.canOcr(1_000L))
        cadence.markOcr(1_000L)
        assertFalse(cadence.canOcr(1_499L))
        assertTrue(cadence.canOcr(2_500L))
    }

    @Test
    fun resetOcrAllowsImmediateOcrAgain() {
        val cadence = DetectionCadence(tickIntervalMs = 100L, ocrMinIntervalMs = 1_500L)
        cadence.start(1_000L)
        cadence.markOcr(1_000L)

        cadence.resetOcr()

        assertTrue(cadence.canOcr(1_100L))
    }

    @Test
    fun duplicateSignatureIsSuppressedWithinWindow() {
        val dedupe = SignatureDedupe(windowMs = 20_000L)
        dedupe.commit("offer-a", 1_000L)

        assertTrue(dedupe.isDuplicate("offer-a", 20_999L))
        assertFalse(dedupe.isDuplicate("offer-a", 21_000L))
        assertFalse(dedupe.isDuplicate("offer-b", 1_001L))
    }

    @Test
    fun resetClearsSignature() {
        val dedupe = SignatureDedupe(windowMs = 20_000L)
        dedupe.commit("offer-a", 1_000L)

        dedupe.reset()

        assertFalse(dedupe.isDuplicate("offer-a", 1_001L))
    }

    @Test
    fun blankSignatureIsNeverDeduplicated() {
        val dedupe = SignatureDedupe(windowMs = 20_000L)
        dedupe.commit("", 1_000L)

        assertFalse(dedupe.isDuplicate("", 1_001L))
    }
}
