package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Uber offers missed live on 2026-12-13 (REAL DEVICE observation; these tests
 * are UNIT replays of the observed window geometry and card text, with the
 * rider addresses replaced by placeholders).
 *
 * U1 08:42:47 / 08:43:03: two portrait Uber cards (1080x903 at 0,1447), the
 *    first ₹67.43 with a 0.7 km pickup, each visible ~10 s, never recorded.
 *    Uber's card text is not in the accessibility tree, so the OCR idle gate
 *    key does not change with the card; one early "no offer" pass blocked it
 *    for 10 s.
 * U2 08:41:26: a landscape Uber card (2285x909 at 115,171 on a 2400x1080
 *    display) was cropped to its bottom 55 %, which cut off the fare row.
 */
class UberOfferVisibilityTest {
    private val minText = 20

    // ---- U1: idle gate ----

    @Test
    fun textBlindUberWindowIsRecheckedAtTheOcrRateLimit() {
        val gate = OcrIdleGate()
        val key = OcrIdleGate.key(41, WindowRect(0, 1447, 1080, 2350), "")
        gate.recordNoOffer(key, 1_000L)
        assertFalse(gate.shouldOcr(key, rootAvailable = true, now = 2_000L, textBlind = true))
        assertTrue(gate.shouldOcr(key, rootAvailable = true, now = 2_500L, textBlind = true))
        // Before the fix the same window waited 10 s, the card's whole life.
        assertFalse(gate.shouldOcr(key, rootAvailable = true, now = 10_900L))
    }

    @Test
    fun gateForWindowsWithTreeTextIsUnchanged() {
        val gate = OcrIdleGate()
        val key = OcrIdleGate.key(7, WindowRect(0, 1200, 1080, 2400), "rapido offer text")
        gate.recordNoOffer(key, 0L)
        assertFalse(gate.shouldOcr(key, rootAvailable = true, now = 9_999L))
        assertTrue(gate.shouldOcr(key, rootAvailable = true, now = 10_000L))
        // Root-less keeps its 3 s recheck.
        assertFalse(gate.shouldOcr(key, rootAvailable = false, now = 2_999L))
        assertTrue(gate.shouldOcr(key, rootAvailable = false, now = 3_000L))
    }

    @Test
    fun onlyUberWindowsWithoutTreeTextAreTextBlind() {
        assertTrue(OcrIdleGate.isTextBlind(RidePlatform.UBER, 0, minText))
        assertTrue(OcrIdleGate.isTextBlind(RidePlatform.UBER, minText - 1, minText))
        assertFalse(OcrIdleGate.isTextBlind(RidePlatform.UBER, minText, minText))
        assertFalse(OcrIdleGate.isTextBlind(RidePlatform.RAPIDO, 0, minText))
        assertFalse(OcrIdleGate.isTextBlind(RidePlatform.OLA, 0, minText))
        assertFalse(OcrIdleGate.isTextBlind(null, 0, minText))
    }

    // ---- U2: OCR crop ----

    private fun uberCandidate(bounds: WindowRect) = WindowCandidate(
        windowId = 41,
        windowType = 1,
        packageName = "com.ubercab.driver",
        platform = RidePlatform.UBER,
        bounds = bounds,
        rootAvailable = false,
        textLength = -1,
        isSelf = false,
    )

    @Test
    fun landscapeUberCardKeepsItsFareRow() {
        val card = WindowRect(115, 171, 2400, 1080)
        val plan = OcrTargetSelector.select(listOf(uberCandidate(card)), WindowRect(0, 0, 2400, 1080))!!
        assertEquals(card, plan.crop)
        // The fare "₹73.31" was drawn at about y=400-470 in the live screenshot.
        assertTrue(plan.crop.top <= 400)
    }

    @Test
    fun portraitCropRulesAreUnchanged() {
        val display = WindowRect(0, 0, 1080, 2400)
        val card = WindowRect(0, 1447, 1080, 2350)
        assertEquals(card, OcrTargetSelector.select(listOf(uberCandidate(card)), display)!!.crop)
        // A tall portrait window is still trimmed to its bottom band.
        val tall = WindowRect(0, 115, 1080, 2350)
        val crop = OcrTargetSelector.select(listOf(uberCandidate(tall)), display)!!.crop
        assertEquals(tall.bottomBand(OcrTargetSelector.BOTTOM_BAND_FRACTION), crop)
        // That band still contains the live 08:44 card (top 1516).
        assertTrue(crop.top <= 1516)
    }

    // ---- the missed card is eligible under the owner's settings ----

    private fun evaluate(text: String, action: String) = OfferEvaluator.evaluate(
        text,
        RidePlatform.UBER,
        UberOrderDetectionEngine.extract(text, true, action, true),
        4_200L,
        2.5,
        true,
    )

    @Test
    fun missedSaverCardIsEligibleOnceRead() {
        val text = """
            Saver | 0% Tax
            ₹67.43
            Cash payment
            4.83
            5 min (0.7 km)
            12 First St, Northarea, Chennai, 600001
            11 mins (5.5 km)
            Second Main Rd, Southarea, Chennai, 600002
            Match
        """.trimIndent()
        assertTrue(UberOrderDetectionEngine.isUberOrderText(text, true))
        val evaluation = evaluate(text, "Match")
        assertEquals(6_743L, evaluation.reading.farePaise)
        assertEquals(0.7, evaluation.pickup.distanceKm!!, 0.0001)
        assertEquals(Eligibility.ELIGIBLE, evaluation.eligibility)
    }

    @Test
    fun parcelCardWithFarPickupStaysRejected() {
        val text = """
            Parcel
            ₹73.31
            Cash payment
            4.43
            14 min (5.6 km)
            12 First St, Northarea, Chennai, 600001
            12 mins (5.3 km)
            Second Main Rd, Southarea, Chennai, 600002
            +₹8.00 Premium
            Match
        """.trimIndent()
        val evaluation = evaluate(text, "Match")
        assertEquals(7_331L, evaluation.reading.farePaise)
        assertEquals(5.6, evaluation.pickup.distanceKm!!, 0.0001)
        assertEquals(Eligibility.REJECTED, evaluation.eligibility)
    }

    // ---- U3: pre-tap indicator must not cover the re-captured label ----

    private val liveLabel = MatchButtonBounds.Box(497, 2215, 585, 2237)
    private val stroke = 8

    @Test
    fun indicatorInkStaysOffTheLabel() {
        // Live 09:04:52 / 09:06:02: boundsSource=label, so box == label.
        val win = TargetIndicatorGeometry.windowRect(
            TargetIndicatorGeometry.clearOf(liveLabel, liveLabel, stroke),
            stroke,
        )
        // Border and ticks are drawn only within inkDepth of the window edge.
        val d = TargetIndicatorGeometry.inkDepthPx(stroke)
        val inner = MatchButtonBounds.Box(win.left + d, win.top + d, win.right - d, win.bottom - d)
        assertTrue("label inside ink-free area", inner.contains(liveLabel))
        // Before the fix the window hugged the label.
        val old = TargetIndicatorGeometry.windowRect(liveLabel, stroke)
        val oldInner = MatchButtonBounds.Box(old.left + d, old.top + d, old.right - d, old.bottom - d)
        assertFalse(oldInner.contains(liveLabel))
    }

    @Test
    fun indicatorGeometryUnchangedWithoutALabelToKeepClear() {
        val button = MatchButtonBounds.Box(66, 2169, 1014, 2284)
        assertEquals(button, TargetIndicatorGeometry.clearOf(button, null, stroke))
        // A measured button already wide enough still encloses the label.
        val clear = TargetIndicatorGeometry.clearOf(button, liveLabel, stroke)
        assertTrue(clear.contains(button))
    }

    @Test
    fun borderOverTheLabelMakesTheFreshnessCheckFail() {
        // Why every Uber tap was cancelled: 88x22 white text on black,
        // then the 8 px green border drawn over its top and bottom rows.
        val w = 88
        val h = 22
        val ref = IntArray(w * h) { i -> if ((i % w) / 6 % 2 == 0 && (i / w) in 6..15) 235 else 18 }
        assertTrue(DispatchFreshnessPolicy.regionMatches(ref, ref.copyOf()))
        val covered = ref.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            if (y < stroke || y >= h - stroke || x < stroke || x >= w - stroke) covered[y * w + x] = 190
        }
        assertFalse(DispatchFreshnessPolicy.regionMatches(ref, covered))
    }

    // ---- U4: screenshot timestamp unit ----

    @Test
    fun millisecondScreenshotTimestampIsFreshRightAfterCapture() {
        // Live 10:36:17: uptime ~479,364,037 ms; the timestamp was uptime ms,
        // the old "/ 1_000_000" made it 479 ms and the age 479,363,558 ms.
        val now = 479_364_037L
        val raw = now - 40L
        assertEquals(479L, raw / 1_000_000L)
        val captured = DispatchFreshnessPolicy.captureUptimeMs(raw, now)
        assertEquals(raw, captured)
        assertTrue(DispatchFreshnessPolicy.fresh(captured, now))
    }

    @Test
    fun nanosecondScreenshotTimestampStillConverts() {
        val now = 479_364_037L
        val captured = DispatchFreshnessPolicy.captureUptimeMs((now - 40L) * 1_000_000L, now)
        assertEquals(now - 40L, captured)
        assertTrue(DispatchFreshnessPolicy.fresh(captured, now))
    }

    @Test
    fun staleCaptureIsStillRefused() {
        val now = 479_364_037L
        val old = DispatchFreshnessPolicy.captureUptimeMs(now - 250L, now)
        assertFalse(DispatchFreshnessPolicy.fresh(old, now))
        // A capture "in the future" is never fresh.
        assertFalse(DispatchFreshnessPolicy.fresh(now + 5L, now))
    }
}
