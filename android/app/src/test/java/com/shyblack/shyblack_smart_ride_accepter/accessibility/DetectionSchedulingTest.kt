package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.DiagnosticsBatcher
import com.shyblack.shyblack_smart_ride_accepter.database.WriteThrottle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** H1, H2 and H6 regression tests (UNIT). */
class DetectionSchedulingTest {
    // ---- H1: root-less window attribution ----

    @Test
    fun `root-less ride window is attributed from its event package`() {
        val registry = WindowPackageRegistry(ttlMs = 10_000L)
        registry.record(windowId = 42, packageName = "com.ubercab.driver", now = 1_000L)
        val resolved = WindowPackageRegistry.resolve(null, registry.packageFor(42, 2_000L))
        assertEquals("com.ubercab.driver", resolved)
    }

    @Test
    fun `root package always wins over the registry`() {
        assertEquals(
            "com.rapido.rider",
            WindowPackageRegistry.resolve("com.rapido.rider", "com.ubercab.driver"),
        )
    }

    @Test
    fun `non ride packages and stale entries are never attributed`() {
        val registry = WindowPackageRegistry(ttlMs = 10_000L)
        registry.record(7, "com.whatsapp", 1_000L)
        assertNull(registry.packageFor(7, 1_500L))
        registry.record(8, "com.olacabs.oladriver", 1_000L)
        assertNull(registry.packageFor(8, 20_000L))
        // A later non-ride event for the same window id replaces the attribution.
        registry.record(9, "com.ubercab.driver", 1_000L)
        registry.record(9, "com.android.systemui", 1_100L)
        assertNull(registry.packageFor(9, 1_200L))
    }

    @Test
    fun `windows that disappeared are forgotten`() {
        val registry = WindowPackageRegistry()
        registry.record(1, "com.ubercab.driver", 0L)
        registry.record(2, "com.rapido.rider", 0L)
        registry.retainOnly(setOf(2))
        assertNull(registry.packageFor(1, 10L))
        assertNotNull(registry.packageFor(2, 10L))
        registry.record(-1, "com.ubercab.driver", 0L)
        assertNull(registry.packageFor(-1, 10L))
    }

    // ---- H2: adaptive cadence, unchanged-screen OCR gate, OCR watchdog ----

    @Test
    fun `while monitoring every phase checks at least once per second`() {
        // Behaviour change 2026-12-18 (owner speed fix): warm/idle/quiet were
        // 2 s / 5 s / 3 s; an offer drawn without an accessibility event could
        // wait up to 5 s. Now <= 1 s in every phase while monitoring runs.
        val c = AdaptiveInspectionCadence
        assertEquals(800L, c.intervalFor(0L))
        assertEquals(800L, c.intervalFor(10_000L))
        assertEquals(1_000L, c.intervalFor(60_000L))
        assertEquals(1_000L, c.intervalFor(5 * 60_000L))
        assertEquals(1_000L, c.intervalFor(11 * 60_000L))
        assertEquals(1_000L, c.intervalFor(54 * 60_000L))
        assertEquals(1_000L, c.intervalFor(null))
        for (t in listOf<Long?>(null, 0L, 15_001L, 120_001L, 600_001L, 3_600_000L)) {
            assertTrue("t=$t", c.intervalFor(t) <= c.MONITORING_MAX_INTERVAL_MS)
        }
        assertEquals("active", c.phase(5 * 60_000L))
        assertEquals("quiet", c.phase(11 * 60_000L))
        assertEquals("quiet", c.phase(null))
    }

    @Test
    fun `monitoring off keeps only a slow service-heal beat`() {
        val c = AdaptiveInspectionCadence
        for (t in listOf<Long?>(null, 0L, 60_000L, 54 * 60_000L)) {
            assertEquals(c.NOT_MONITORING_INTERVAL_MS, c.intervalFor(t, monitoring = false))
        }
        assertEquals(5_000L, c.NOT_MONITORING_INTERVAL_MS)
    }

    @Test
    fun `a card arriving after a long quiet period is inspected within one second`() {
        // Live 10:25:35-10:25:54 (19 s), 54 min after the last ride event.
        val tick = AdaptiveInspectionCadence.intervalFor(54 * 60_000L)
        assertTrue(tick <= 1_000L)
    }

    @Test
    fun `cadence ticks in a one hour idle period are bounded`() {
        // Simulated hour after the last ride event while monitoring. 2026-12-18:
        // about 3,600 ticks/h (was ~1,170). Each tick without a large ride window
        // only lists windows (logged p50 40-45 ms); OCR has its own gates.
        var t = 0L
        var ticks = 0
        while (t < 3_600_000L) {
            val next = AdaptiveInspectionCadence.intervalFor(t)
            ticks++
            t += next
        }
        assertTrue("ticks=$ticks", ticks in 3_000..3_700)
        // Monitoring off: about 720 ticks/h, no inspection.
        var off = 0
        t = 0L
        while (t < 3_600_000L) {
            t += AdaptiveInspectionCadence.intervalFor(t, monitoring = false)
            off++
        }
        assertEquals(720, off)
    }

    @Test
    fun `unchanged rejected screen is not re-ocrd until the recheck interval`() {
        val gate = OcrIdleGate(recheckMs = 10_000L, rootlessRecheckMs = 3_000L)
        val bounds = WindowRect(0, 0, 1080, 2400)
        val key = OcrIdleGate.key(5, bounds, "uber home map")
        assertTrue(gate.shouldOcr(key, true, 0L))
        gate.recordNoOffer(key, 0L)
        assertFalse(gate.shouldOcr(key, true, 5_000L))
        assertTrue(gate.shouldOcr(key, true, 10_000L))
    }

    @Test
    fun `changed text or a new window is ocrd immediately`() {
        val gate = OcrIdleGate()
        val bounds = WindowRect(0, 0, 1080, 2400)
        val idle = OcrIdleGate.key(5, bounds, "uber home map")
        gate.recordNoOffer(idle, 0L)
        assertTrue(gate.shouldOcr(OcrIdleGate.key(5, bounds, "new trip request"), true, 100L))
        assertTrue(gate.shouldOcr(OcrIdleGate.key(6, bounds, "uber home map"), true, 100L))
        assertTrue(gate.shouldOcr(OcrIdleGate.key(5, WindowRect(0, 1200, 1080, 2400), "uber home map"), true, 100L))
    }

    @Test
    fun `rootless windows are rechecked sooner`() {
        val gate = OcrIdleGate(recheckMs = 10_000L, rootlessRecheckMs = 3_000L)
        val key = OcrIdleGate.key(9, WindowRect(0, 1400, 1080, 2400), null)
        gate.recordNoOffer(key, 0L)
        assertFalse(gate.shouldOcr(key, false, 2_000L))
        assertTrue(gate.shouldOcr(key, false, 3_000L))
    }

    @Test
    fun `an offer clears the idle gate`() {
        val gate = OcrIdleGate()
        val key = OcrIdleGate.key(1, WindowRect(0, 0, 10, 10), "x")
        gate.recordNoOffer(key, 0L)
        gate.recordOffer(key)
        assertTrue(gate.shouldOcr(key, true, 1L))
    }

    @Test
    fun `stuck ocr job times out instead of blocking forever`() {
        val tracker = OcrInFlightTracker(timeoutMs = 6_000L)
        val first = tracker.tryStart(0L)!!
        assertNull(tracker.tryStart(1_000L))
        val second = tracker.tryStart(6_000L)
        assertNotNull(second)
        // The late callback of the timed-out job is ignored.
        assertFalse(tracker.isCurrent(first))
        assertFalse(tracker.finish(first))
        assertTrue(tracker.inFlight)
        assertTrue(tracker.finish(second!!))
        assertFalse(tracker.inFlight)
    }

    @Test
    fun `cancel discards an in-flight ocr job`() {
        val tracker = OcrInFlightTracker()
        val job = tracker.tryStart(0L)!!
        tracker.cancel()
        assertFalse(tracker.isCurrent(job))
        assertFalse(tracker.inFlight)
        assertNotNull(tracker.tryStart(1L))
    }

    // ---- H6: batched diagnostics ----

    @Test
    fun `diagnostics are flushed at most once per interval`() {
        val batcher = DiagnosticsBatcher(flushIntervalMs = 5_000L)
        repeat(500) { batcher.onEvent("com.whatsapp", 2048, it.toLong(), relevant = false, ride = false) }
        val first = batcher.drainIfDue(0L)!!
        assertEquals(500L, first.eventCount)
        assertNull(first.lastRelevantPackage)
        repeat(200) { batcher.onEvent("com.whatsapp", 2048, 10L, false, false) }
        assertNull(batcher.drainIfDue(1_000L))
        batcher.onEvent("com.ubercab.driver", 32, 20L, relevant = true, ride = true)
        val second = batcher.drainIfDue(5_000L)!!
        assertEquals(201L, second.eventCount)
        assertEquals(1L, second.rideEventCount)
        assertEquals("com.ubercab.driver", second.lastRelevantPackage)
    }

    @Test
    fun `forced flush ignores the interval and empty batches are skipped`() {
        val batcher = DiagnosticsBatcher(flushIntervalMs = 5_000L)
        assertNull(batcher.drainIfDue(0L, force = true))
        batcher.onEvent("com.ubercab.driver", 1, 0L, true, true)
        assertNotNull(batcher.drainIfDue(0L))
        batcher.onEvent("com.ubercab.driver", 1, 1L, true, true)
        assertNotNull(batcher.drainIfDue(1L, force = true))
    }

    @Test
    fun `write throttle allows changes immediately and repeats once per interval`() {
        val throttle = WriteThrottle(5_000L)
        assertTrue(throttle.shouldWrite("k", "a", 0L))
        assertFalse(throttle.shouldWrite("k", "a", 1_000L))
        assertTrue(throttle.shouldWrite("k", "b", 1_100L))
        assertFalse(throttle.shouldWrite("k", "b", 2_000L))
        assertTrue(throttle.shouldWrite("k", "b", 6_100L))
    }
}
