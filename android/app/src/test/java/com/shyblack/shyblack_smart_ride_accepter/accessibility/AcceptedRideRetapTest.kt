package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Live 2026-12-24 06:38 / 06:40 (REAL DEVICE log, Uber ₹74.63): the offer was
 * tapped and confirmed at 06:38:02; 2 min 54 s later Uber's trip screen showed
 * the same fare with a "Confirm" label and ShyBlack tapped it again because
 * the 60 s hold had run out. UNIT reproduction of the fixed guard.
 */
class AcceptedRideRetapTest {
    private class MemoryStore : ActionSingleFlightGuard.ClaimStore {
        private var claims: Map<String, ActionSingleFlightGuard.Claim> = emptyMap()
        override fun load() = claims
        override fun save(claims: Map<String, ActionSingleFlightGuard.Claim>) { this.claims = claims }
    }

    private val uber7463 = OfferActionKey.of(RidePlatform.UBER, 7_463L)

    @Test fun `a delivered tap blocks the same ride for 30 minutes`() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = guard.tryClaim(uber7463, 1_000L) as ActionSingleFlightGuard.Result.Granted
        guard.markDispatched(uber7463, first.actionEventId, success = true)
        // 06:38:01 -> 06:40:55 (174 s later, card unseen in between): refused now.
        assertTrue(guard.tryClaim(uber7463, 1_000L + 174_000L) is ActionSingleFlightGuard.Result.Refused)
        assertTrue(guard.tryClaim(uber7463, 1_000L + 29 * 60_000L) is ActionSingleFlightGuard.Result.Refused)
        // After the 30 min hold a new offer with that fare can be accepted again.
        assertTrue(guard.tryClaim(uber7463, 1_000L + 31 * 60_000L + 60_000L) is ActionSingleFlightGuard.Result.Granted)
    }

    @Test fun `an attempt that never tapped still frees the key after the normal hold`() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        guard.tryClaim(uber7463, 1_000L)
        assertTrue(guard.tryClaim(uber7463, 1_000L + 61_000L) is ActionSingleFlightGuard.Result.Granted)
    }

    @Test fun `other fares are not affected`() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = guard.tryClaim(uber7463, 1_000L) as ActionSingleFlightGuard.Result.Granted
        guard.markDispatched(uber7463, first.actionEventId, success = true)
        assertTrue(
            guard.tryClaim(OfferActionKey.of(RidePlatform.UBER, 9_000L), 5_000L) is ActionSingleFlightGuard.Result.Granted,
        )
    }
}
