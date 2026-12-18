package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.CrossPlatformFareArbiter.Decision
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Test

/** SIMULATED: timings and fares are made up; no device involved. */
class CrossPlatformFareArbiterTest {
    private val uber = RidePlatform.UBER
    private val ola = RidePlatform.OLA
    private val rapido = RidePlatform.RAPIDO

    @Test
    fun singleOfferProceedsWithoutDelay() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(rapido, 12_000, eligible = true, now = 1_000)
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 12_000, 1_010, holdUsed = false))
    }

    @Test
    fun lowerFareIsOutbidByHigherEligibleFareOnAnotherPlatform() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 25_000, eligible = true, now = 1_000)
        arbiter.evaluated(rapido, 12_000, eligible = true, now = 1_050)
        assertEquals(Decision.Outbid(uber, 25_000), arbiter.decide(rapido, 12_000, 1_060, false))
        assertEquals(Decision.Proceed, arbiter.decide(uber, 25_000, 1_070, false))
    }

    @Test
    fun highestOfThreePlatformsWins() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 20_000, eligible = true, now = 1_000)
        arbiter.evaluated(ola, 30_000, eligible = true, now = 1_000)
        arbiter.evaluated(rapido, 15_000, eligible = true, now = 1_000)
        assertEquals(Decision.Outbid(ola, 30_000), arbiter.decide(rapido, 15_000, 1_100, false))
        assertEquals(Decision.Outbid(ola, 30_000), arbiter.decide(uber, 20_000, 1_100, false))
        assertEquals(Decision.Proceed, arbiter.decide(ola, 30_000, 1_100, false))
    }

    @Test
    fun ineligibleHigherFareDoesNotBlock() {
        // e.g. Uber ₹300 but pickup too far: Rapido ₹120 may still be accepted.
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 30_000, eligible = false, now = 1_000)
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 12_000, 1_100, false))
    }

    @Test
    fun equalFaresFirstOneProceeds() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 15_000, eligible = true, now = 1_000)
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 15_000, 1_100, false))
    }

    @Test
    fun unreadOfferOnAnotherPlatformHoldsOnceThenProceeds() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.offerSeen(ola, 1_000)
        assertEquals(
            Decision.Hold(CrossPlatformFareArbiter.HOLD_MS, ola),
            arbiter.decide(rapido, 12_000, 1_010, holdUsed = false),
        )
        // Still unread after the hold: no second wait.
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 12_000, 1_410, holdUsed = true))
    }

    @Test
    fun offerReadDuringHoldDecidesTheWinner() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.offerSeen(ola, 1_000)
        arbiter.decide(rapido, 12_000, 1_010, false)
        arbiter.evaluated(ola, 18_000, eligible = true, now = 1_200)
        assertEquals(Decision.Outbid(ola, 18_000), arbiter.decide(rapido, 12_000, 1_410, true))
    }

    @Test
    fun offerThatLeftTheScreenNoLongerCompetes() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 30_000, eligible = true, now = 1_000)
        val later = 1_000 + CrossPlatformFareArbiter.LIVE_MS + 1
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 12_000, later, false))
    }

    @Test
    fun readingFromAPreviousOfferDoesNotCountForANewOne() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 30_000, eligible = true, now = 1_000)
        // Uber card gone, a new Uber card appears later and is not read yet.
        val newRun = 1_000 + CrossPlatformFareArbiter.LIVE_MS + 500
        arbiter.offerSeen(uber, newRun)
        assertEquals(
            Decision.Hold(CrossPlatformFareArbiter.HOLD_MS, uber),
            arbiter.decide(rapido, 12_000, newRun + 10, false),
        )
    }

    @Test
    fun winnerLocksOtherPlatformsUntilReleasedOrExpired() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.committed(uber, "rec-1", 1_000)
        assertEquals(Decision.Locked(uber), arbiter.decide(rapido, 50_000, 2_000, false))
        // Same platform is not locked by this arbiter (other guards handle it).
        assertEquals(Decision.Proceed, arbiter.decide(uber, 10_000, 2_000, false))
        arbiter.release("other-record")
        assertEquals(Decision.Locked(uber), arbiter.decide(rapido, 50_000, 2_100, false))
        arbiter.release("rec-1")
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 50_000, 2_200, false))

        arbiter.committed(ola, "rec-2", 3_000)
        val expired = 3_000 + CrossPlatformFareArbiter.LOCK_MS
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 50_000, expired, false))
    }

    @Test
    fun arbitrationReasonsAreRecordedAsBlockedNotFailed() {
        assertEquals(
            AcceptanceLifecycle.ACTION_BLOCKED.wireName,
            ActionClaimLifecyclePolicy.blockedState(CrossPlatformFareArbiter.OUTBID_REASON),
        )
        assertEquals(
            AcceptanceLifecycle.ACTION_BLOCKED.wireName,
            ActionClaimLifecyclePolicy.blockedState(CrossPlatformFareArbiter.LOCKED_REASON),
        )
    }

    @Test
    fun uberStaysOnScreenBetweenOcrPassesOthersUseTheShortWindow() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.offerSeen(uber, 1_000)
        arbiter.offerSeen(rapido, 1_000)
        // Live 2026-12-16: Uber OCR re-saw its card every 1.8-2.2 s.
        assertEquals(setOf(uber), arbiter.livePlatforms(3_200))
        assertEquals(setOf(uber, rapido), arbiter.livePlatforms(2_400))
        assertEquals(emptySet<RidePlatform>(), arbiter.livePlatforms(4_100))
        // An explicit age still applies to every platform.
        assertEquals(emptySet<RidePlatform>(), arbiter.livePlatforms(2_600, maxAgeMs = 1_500))
    }

    @Test
    fun runStartMarksEachNewOfferForTheClickerCount() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.offerSeen(rapido, 1_000)
        arbiter.offerSeen(rapido, 1_800)
        assertEquals(1_000L, arbiter.runStartedAt(rapido, 2_000))
        // Gone (not live): no run.
        assertEquals(null, arbiter.runStartedAt(rapido, 4_000))
        // A later sighting after the gap is a new offer run.
        arbiter.offerSeen(rapido, 6_000)
        assertEquals(6_000L, arbiter.runStartedAt(rapido, 6_100))
    }

    @Test
    fun simultaneousUberWithAmbiguousFareDoesNotOutbidRapido() {
        // 2026-12-18: an Uber card whose fare could not be confirmed is not
        // eligible, so a simultaneous eligible Rapido offer still proceeds.
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, null, eligible = false, now = 1_000)
        arbiter.evaluated(rapido, 15_000, eligible = true, now = 1_010)
        assertEquals(Decision.Proceed, arbiter.decide(rapido, 15_000, 1_020, holdUsed = false))
    }

    @Test
    fun simultaneousOffersStillLockToOneTap() {
        val arbiter = CrossPlatformFareArbiter()
        arbiter.evaluated(uber, 30_000, eligible = true, now = 1_000)
        arbiter.evaluated(ola, 30_000, eligible = true, now = 1_005)
        assertEquals(Decision.Proceed, arbiter.decide(uber, 30_000, 1_010, holdUsed = false))
        arbiter.committed(uber, "u1", 1_011)
        assertEquals(Decision.Locked(uber), arbiter.decide(ola, 30_000, 1_020, holdUsed = false))
    }
}
