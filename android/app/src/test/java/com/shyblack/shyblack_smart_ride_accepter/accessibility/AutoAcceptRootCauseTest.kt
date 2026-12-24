package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AR1 (2026-12-13), UNIT: the `blocked_duplicate_action` investigation
 * (Rapido ₹108, eligible, approved, refused by the single-flight guard).
 *
 * The guard's identity (platform + fare) is unchanged and still fails closed.
 * What changed is the claim's lifecycle: an attempt that sent no tap, or whose
 * tap the platform rejected, releases its claim; a claim from before a reboot
 * is discarded; dispatch status is recorded. Each test simulates the service's
 * calls (tryClaim -> markDispatched/release) in the order the service makes them.
 */
class AutoAcceptRootCauseTest {
    private class MemoryStore : ActionSingleFlightGuard.ClaimStore {
        var saved: Map<String, ActionSingleFlightGuard.Claim> = emptyMap()
        override fun load() = saved
        override fun save(claims: Map<String, ActionSingleFlightGuard.Claim>) {
            saved = claims.toMap()
        }
    }

    private val rapido108 = OfferActionKey.of(RidePlatform.RAPIDO, 10_800L)
    private val hold = ActionSingleFlightGuard.DEFAULT_HOLD_MS

    private fun granted(r: ActionSingleFlightGuard.Result) = r as ActionSingleFlightGuard.Result.Granted
    private fun isGranted(r: ActionSingleFlightGuard.Result) = r is ActionSingleFlightGuard.Result.Granted
    private fun isRefused(r: ActionSingleFlightGuard.Result) = r is ActionSingleFlightGuard.Result.Refused

    // 1. New eligible offer after a previous offer (different fare).
    @Test
    fun t01_newOfferAfterPreviousOfferIsGranted() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = granted(guard.tryClaim(OfferActionKey.of(RidePlatform.RAPIDO, 9_400L), 0L))
        guard.markDispatched(OfferActionKey.of(RidePlatform.RAPIDO, 9_400L), first.actionEventId, true)
        assertTrue(isGranted(guard.tryClaim(rapido108, 5_000L)))
    }

    // 2. Repeated frames of the same offer: one grant only.
    @Test
    fun t02_repeatedFramesOfOneOfferGetOneGrant() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val results = (0 until 30).map { guard.tryClaim(rapido108, it * 800L) }
        assertEquals(1, results.count(::isGranted))
        assertTrue(isGranted(results.first()))
    }

    // 3. The same offer seen through the accessibility tree and OCR (pickup
    // read differently): the action key ignores the source and the pickup.
    @Test
    fun t03_sameOfferFromTwoSourcesIsOneClaim() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val fromNode = OfferActionKey.of(RidePlatform.RAPIDO, 10_800L)
        val fromOcr = OfferActionKey.of(RidePlatform.RAPIDO, 10_800L)
        assertTrue(isGranted(guard.tryClaim(fromNode, 1_000L)))
        assertTrue(isRefused(guard.tryClaim(fromOcr, 1_300L)))
    }

    // 4. Previous attempt failed BEFORE any tap: the claim is released and a
    // later, fully re-validated attempt may claim again. (The defect: it was
    // refused with blocked_duplicate_action for the offer's whole lifetime.)
    @Test
    fun t04_preTapFailureReleasesTheLock() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = granted(guard.tryClaim(rapido108, 0L))
        for (reason in listOf(
            "failed_stale_action_node",
            "failed_action_label_stale",
            "failed_node_not_actionable",
            "failed_phone_call_active",
            "failed_offer_not_stable_or_gone",
            "failed_confirmation_stale:ageMs=135 attempt=2",
            "failed_foreground_platform_conflict:com.ubercab.driver",
            "failed_dispatch_not_authorized",
            "blocked_by_compliance_gate",
        )) {
            assertTrue(reason, ActionClaimLifecyclePolicy.releaseAfterBlock(reason))
        }
        // Before AR1 (no release) the retry 2 s later was refused:
        assertTrue(isRefused(ActionSingleFlightGuard(MemoryStore().apply {
            save(mapOf(rapido108.value to ActionSingleFlightGuard.Claim(
                rapido108.value, "old", 0L, 0L, ActionSingleFlightGuard.Status.CLAIMED,
            )))
        }).tryClaim(rapido108, 2_000L)))
        // After AR1:
        assertTrue(guard.release(rapido108, first.actionEventId))
        assertTrue(isGranted(guard.tryClaim(rapido108, 2_000L)))
    }

    // 5. Previous action succeeded (tap delivered): duplicates stay suppressed
    // and the claim is never released by a non-failure verification.
    @Test
    fun t05_deliveredTapKeepsSuppressingDuplicates() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = granted(guard.tryClaim(rapido108, 0L))
        guard.markDispatched(rapido108, first.actionEventId, true)
        for (outcome in listOf(
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED,
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING,
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED,
        )) {
            assertFalse(outcome.name, ActionClaimLifecyclePolicy.releaseAfterVerification(outcome))
        }
        val again = guard.tryClaim(rapido108, 3_000L) as ActionSingleFlightGuard.Result.Refused
        assertEquals(first.actionEventId, again.heldBy)
        assertEquals(ActionSingleFlightGuard.Status.DISPATCHED, again.heldStatus)
        // A refusal is never a reason to release anyone's claim.
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock(ActionClaimLifecyclePolicy.REFUSED_REASON))
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock("failed_duplicate_dispatch_suppressed"))
    }

    // 6. A new offer after the previous offer's hold has timed out.
    @Test
    fun t06_newOfferAfterHoldTimeoutIsGranted() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = granted(guard.tryClaim(rapido108, 0L))
        guard.markDispatched(rapido108, first.actionEventId, true)
        assertTrue(isRefused(guard.tryClaim(rapido108, hold - 1)))
        // The refusal above was a sighting: the hold counts from it.
        assertTrue(isRefused(guard.tryClaim(rapido108, 2 * hold - 2)))
        // 2026-12-24 (intentional change, live Uber re-tap): a delivered tap
        // also holds for DISPATCHED_HOLD_MS after the claim, so the timeout
        // is the later of the two.
        val afterDeliveredHold = ActionSingleFlightGuard.DISPATCHED_HOLD_MS + hold
        assertTrue(isRefused(guard.tryClaim(rapido108, 3 * hold)))
        assertTrue(isGranted(guard.tryClaim(rapido108, afterDeliveredHold)))
    }

    // 6b. An attempt that never delivered a tap keeps the normal hold only.
    @Test
    fun t06b_undeliveredAttemptTimesOutAfterTheNormalHold() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        granted(guard.tryClaim(rapido108, 0L))
        assertTrue(isRefused(guard.tryClaim(rapido108, hold - 1)))
        assertTrue(isGranted(guard.tryClaim(rapido108, 3 * hold)))
    }

    // 7. Two different offers with identical fares inside the hold window
    // after a delivered tap: still refused (fail closed, documented cost).
    // After the first attempt sent no tap, the second is granted.
    @Test
    fun t07_identicalFaresDifferentOffers() {
        val tapped = ActionSingleFlightGuard(MemoryStore())
        val a = granted(tapped.tryClaim(rapido108, 0L))
        tapped.markDispatched(rapido108, a.actionEventId, true)
        assertTrue(isRefused(tapped.tryClaim(rapido108, 20_000L)))

        val notTapped = ActionSingleFlightGuard(MemoryStore())
        val b = granted(notTapped.tryClaim(rapido108, 0L))
        assertTrue(notTapped.release(rapido108, b.actionEventId))
        assertTrue(isGranted(notTapped.tryClaim(rapido108, 20_000L)))
    }

    // 8. Same fare, different pickup distance: the action key does not use
    // pickup, so one key; a different platform is a different key.
    @Test
    fun t08_sameFareDifferentPickupIsOneActionKey() {
        // The pickup (1.8 km vs 1.3 km) never enters the key.
        assertEquals(OfferActionKey.of(RidePlatform.RAPIDO, 10_800L), rapido108)
        assertTrue(OfferActionKey.of(RidePlatform.UBER, 10_800L) != rapido108)
        val guard = ActionSingleFlightGuard(MemoryStore())
        assertTrue(isGranted(guard.tryClaim(rapido108, 0L)))
        assertTrue(isRefused(guard.tryClaim(rapido108, 4_000L)))
        assertTrue(isGranted(guard.tryClaim(OfferActionKey.of(RidePlatform.UBER, 10_800L), 4_000L)))
    }

    // 9. Dispatch rejected by the platform API (click returned false, gesture
    // cancelled): unknown whether a touch landed, so it is held (no retry).
    // Explicit platform failure after the tap (verify FAILED) releases it.
    @Test
    fun t09_platformRejection() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = granted(guard.tryClaim(rapido108, 0L))
        guard.markDispatched(rapido108, first.actionEventId, false)
        val refused = guard.tryClaim(rapido108, 1_000L) as ActionSingleFlightGuard.Result.Refused
        assertEquals(ActionSingleFlightGuard.Status.DISPATCH_FAILED, refused.heldStatus)
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock("click_executed"))
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock("gesture_cancelled"))

        assertTrue(ActionClaimLifecyclePolicy.releaseAfterVerification(AcceptanceConfirmationPolicy.Outcome.FAILED))
        assertTrue(guard.release(rapido108, first.actionEventId))
        assertTrue(isGranted(guard.tryClaim(rapido108, 9_000L)))
    }

    // 10. Timeout and safe retry: an unverified tap is never retried inside
    // the hold; a stale claim from before a reboot (elapsedRealtime restarted)
    // no longer locks the key until the clock catches up.
    @Test
    fun t10_timeoutAndRebootSafeRetry() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = granted(guard.tryClaim(rapido108, 0L))
        guard.markDispatched(rapido108, first.actionEventId, true)
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterVerification(AcceptanceConfirmationPolicy.Outcome.UNVERIFIED))
        assertTrue(isRefused(guard.tryClaim(rapido108, 8_000L)))

        // Claim written 8 days into the previous boot; now 5 s after reboot.
        val store = MemoryStore()
        store.save(mapOf(rapido108.value to ActionSingleFlightGuard.Claim(
            rapido108.value, "pre-reboot", 700_000_000L, 700_000_000L,
            ActionSingleFlightGuard.Status.DISPATCHED,
        )))
        assertTrue(isGranted(ActionSingleFlightGuard(store).tryClaim(rapido108, 5_000L)))

        // A few ms of cross-thread skew is NOT a reboot: still refused.
        val skew = ActionSingleFlightGuard(MemoryStore())
        skew.tryClaim(rapido108, 10_005L)
        assertTrue(isRefused(skew.tryClaim(rapido108, 10_000L)))
    }

    @Test
    fun releaseNeverTouchesAnotherAttemptsClaim() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val owner = granted(guard.tryClaim(rapido108, 0L))
        assertFalse(guard.release(rapido108, "someone-else"))
        assertTrue(isRefused(guard.tryClaim(rapido108, 100L)))
        assertTrue(guard.release(rapido108, owner.actionEventId))
        assertFalse(guard.release(rapido108, owner.actionEventId))
    }

    @Test
    fun unknownOrEmptyReasonsKeepTheClaim() {
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock(null))
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock(""))
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock("something_new"))
        assertFalse(ActionClaimLifecyclePolicy.releaseAfterBlock("verify_failed"))
    }

    @Test
    fun refusalIsRecordedAsBlockedNotFailed() {
        assertEquals("actionBlocked", ActionClaimLifecyclePolicy.blockedState(ActionClaimLifecyclePolicy.REFUSED_REASON))
        assertEquals("acceptanceFailed", ActionClaimLifecyclePolicy.blockedState("failed_stale_action_node"))
        assertEquals("blocked_duplicate_action", ShyBlackAccessibilityService.SINGLE_FLIGHT_REFUSED_REASON)
    }
}
