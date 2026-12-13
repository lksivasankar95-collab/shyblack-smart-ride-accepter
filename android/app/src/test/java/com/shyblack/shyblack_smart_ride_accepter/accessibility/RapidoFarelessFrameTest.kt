package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F1/F2 (2026-12-13): fare-less Rapido frames must not become "rejected"
 * history rows when they belong to a fare-bearing card, while a genuinely
 * unreadable card keeps its row. Timings replay the REAL DEVICE logcat of
 * reports/USB_E2E_LIVE_20261213 (times in ms within the minute shown).
 */
class RapidoFarelessFrameTest {
    private fun fareBearing(at: Long, km: Double?, platform: String = "rapido", lastSeen: Long = at) =
        OfferDedupePolicy.Entry(platform, "fp$at", at, dedupeKey = "key$at", lastSeenAt = lastSeen, pickupKm = km)

    /** A persisted fare-less row: blank dedupe key (no fare, no identity). */
    private fun fareless(at: Long, km: Double?) =
        OfferDedupePolicy.Entry("rapido", "fl$at", at, dedupeKey = "", pickupKm = km)

    private fun exit(fare: Long?, km: Double?, now: Long, vararg recent: OfferDedupePolicy.Entry, p: RidePlatform = RidePlatform.RAPIDO) =
        RapidoExitFramePolicy.isExitFrame(p, fare, km, now, recent.asSequence())

    private fun entry(fare: Long?, km: Double?, frameAt: Long, now: Long, vararg recent: OfferDedupePolicy.Entry, p: RidePlatform = RidePlatform.RAPIDO) =
        RapidoExitFramePolicy.isEntryFrame(p, fare, km, frameAt, now, recent.asSequence())

    // ---- F1: closing frames with neither fare nor pickup ----

    @Test
    fun liveClosingFramesWithoutPickupAreExitFrames() {
        // 07:57:28.528 ₹108 1.3 km, then OCR frames at +4.27 s and +6.01 s.
        val card = fareBearing(28_528L, 1.3)
        assertTrue(exit(null, null, 32_799L, card))
        assertTrue(exit(null, null, 34_542L, card))
        // 08:15:38.957 ₹183 1.7 km, then +3.42 s and +4.91 s.
        val card2 = fareBearing(38_957L, 1.7)
        assertTrue(exit(null, null, 42_379L, card2))
        assertTrue(exit(null, null, 43_870L, card2))
    }

    @Test
    fun noPickupWindowIsMeasuredFromTheLastSighting() {
        // The ₹139 card stayed 25 s; duplicate sightings refresh lastSeenAt.
        val card = fareBearing(12_982L, 2.0, lastSeen = 33_491L)
        assertTrue(exit(null, null, 38_000L, card))
        assertFalse(exit(null, null, 33_491L + RapidoExitFramePolicy.NO_PICKUP_WINDOW_MS + 1, card))
    }

    @Test
    fun noPickupFrameWithoutARecentFareBearingCardIsNotAnExitFrame() {
        assertFalse(exit(null, null, 50_000L)) // nothing seen
        assertFalse(exit(null, null, 50_000L, fareless(48_000L, null))) // only another fare-less row
        assertFalse(exit(null, null, 50_000L, fareBearing(48_000L, null, platform = "uber")))
        assertFalse(exit(null, null, 47_000L, fareBearing(48_000L, 1.0))) // card seen later, not before
    }

    @Test
    fun readableFaresAndOtherPlatformsAreNeverExitFrames() {
        val card = fareBearing(10_000L, 1.3)
        assertFalse(exit(5_800L, null, 12_000L, card))
        assertFalse(exit(null, null, 12_000L, card, p = RidePlatform.UBER))
        assertFalse(exit(null, null, 12_000L, card, p = RidePlatform.OLA))
    }

    @Test
    fun pickupKnownExitRuleIsUnchanged() {
        val card = fareBearing(10_000L, 1.1)
        assertTrue(exit(null, 1.1, 12_000L, card))
        assertFalse(exit(null, 2.0, 12_000L, card)) // different pickup stays a separate row
        assertTrue(exit(null, 1.1, 10_000L + RapidoExitFramePolicy.WINDOW_MS, card))
        assertFalse(exit(null, 1.1, 10_000L + RapidoExitFramePolicy.WINDOW_MS + 1, card))
    }

    // ---- F2: opening frames held, then dropped or persisted ----

    @Test
    fun onlyFarelessRapidoFramesAreHeldAndNeverTwice() {
        assertTrue(RapidoExitFramePolicy.shouldDefer(RidePlatform.RAPIDO, null, alreadyDeferred = false))
        assertFalse(RapidoExitFramePolicy.shouldDefer(RidePlatform.RAPIDO, null, alreadyDeferred = true))
        assertFalse(RapidoExitFramePolicy.shouldDefer(RidePlatform.RAPIDO, 13_900L, alreadyDeferred = false))
        assertFalse(RapidoExitFramePolicy.shouldDefer(RidePlatform.UBER, null, alreadyDeferred = false))
        assertFalse(RapidoExitFramePolicy.shouldDefer(RidePlatform.OLA, null, alreadyDeferred = false))
        assertEquals(3_000L, RapidoExitFramePolicy.ENTRY_HOLD_MS)
    }

    @Test
    fun liveOpeningFramesAreDroppedOnceTheFareAppears() {
        // 08:09:11.223 and 08:09:12.397 (2.0 km, no fare); ₹139 at 08:09:12.982.
        val card = fareBearing(12_982L, 2.0)
        val hold = RapidoExitFramePolicy.ENTRY_HOLD_MS
        assertTrue(entry(null, 2.0, 11_223L, 11_223L + hold, card))
        assertTrue(entry(null, 2.0, 12_397L, 12_397L + hold, card))
        assertTrue(entry(null, null, 11_223L, 11_223L + hold, card)) // unknown pickup never splits a card
    }

    @Test
    fun unreadableCardKeepsItsRejectedRow() {
        val hold = RapidoExitFramePolicy.ENTRY_HOLD_MS
        // No fare ever appeared: persisted as before.
        assertFalse(entry(null, 2.0, 20_000L, 20_000L + hold))
        assertFalse(entry(null, 2.0, 20_000L, 20_000L + hold, fareless(20_500L, 2.0)))
        // A different card (pickup 0.9 vs 2.0 km) does not absorb it.
        assertFalse(entry(null, 2.0, 20_000L, 20_000L + hold, fareBearing(21_000L, 0.9)))
        // A card seen before the frame is the exit rule's business, not entry.
        assertFalse(entry(null, 2.0, 20_000L, 20_000L + hold, fareBearing(19_000L, 2.0)))
        // A card first seen after the hold ended does not count.
        assertFalse(entry(null, 2.0, 20_000L, 20_000L + hold, fareBearing(20_000L + hold + 1, 2.0)))
    }

    @Test
    fun entryRuleIgnoresReadableFaresAndOtherPlatforms() {
        val card = fareBearing(12_982L, 2.0)
        assertFalse(entry(13_900L, 2.0, 11_223L, 14_223L, card))
        assertFalse(entry(null, 2.0, 11_223L, 14_223L, card, p = RidePlatform.UBER))
        assertFalse(entry(null, 2.0, 11_223L, 14_223L, fareBearing(12_982L, 2.0, platform = "ola"), p = RidePlatform.OLA))
    }
}
