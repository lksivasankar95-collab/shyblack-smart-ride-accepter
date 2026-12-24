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

    // Live 2026-12-24 07:29:58 accepted Uber ₹77.25 in window 587; the rider
    // cancelled and Uber re-posted it at 07:30:32 in bottom card 594 (top 1495
    // of 2400). That re-post must be accepted.
    private val uber7725 = OfferActionKey.of(RidePlatform.UBER, 7_725L)

    @Test fun `a re-posted order in a new bottom card is granted`() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = guard.tryClaim(uber7725, 1_000L, windowId = 587) as ActionSingleFlightGuard.Result.Granted
        guard.markDispatched(uber7725, first.actionEventId, success = true)
        val repost = guard.tryClaim(uber7725, 35_000L, windowId = 594) { RepostPolicy.isBottomCard(1495, 2400) }
        assertTrue(repost is ActionSingleFlightGuard.Result.Granted)
        // ...and that new card itself is not tapped twice.
        assertTrue(guard.tryClaim(uber7725, 36_000L, windowId = 594) { true } is ActionSingleFlightGuard.Result.Refused)
    }

    @Test fun `the full-screen trip screen of the accepted ride stays refused`() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = guard.tryClaim(uber7463, 1_000L, windowId = 328) as ActionSingleFlightGuard.Result.Granted
        guard.markDispatched(uber7463, first.actionEventId, success = true)
        // 06:40:55 window 336, top 115 of 2400.
        val trip = guard.tryClaim(uber7463, 175_000L, windowId = 336) { RepostPolicy.isBottomCard(115, 2400) }
        assertTrue(trip is ActionSingleFlightGuard.Result.Refused)
    }

    @Test fun `the same card window is never tapped twice, and an untapped claim is not a repost`() {
        val guard = ActionSingleFlightGuard(MemoryStore())
        val first = guard.tryClaim(uber7725, 1_000L, windowId = 587) as ActionSingleFlightGuard.Result.Granted
        assertTrue(guard.tryClaim(uber7725, 2_000L, windowId = 594) { true } is ActionSingleFlightGuard.Result.Refused)
        guard.markDispatched(uber7725, first.actionEventId, success = true)
        assertTrue(guard.tryClaim(uber7725, 3_000L, windowId = 587) { true } is ActionSingleFlightGuard.Result.Refused)
        assertTrue(guard.tryClaim(uber7725, 4_000L, windowId = null) { true } is ActionSingleFlightGuard.Result.Refused)
    }

    @Test fun `claims saved by 1_0_52 (no window) still decode and round-trip`() {
        val old = "uber|7725\tid1\t10\t20\tDISPATCHED"
        val decoded = ActionClaimCodec.decode(old).getValue("uber|7725")
        assertTrue(decoded.windowId == null && decoded.status == ActionSingleFlightGuard.Status.DISPATCHED)
        val withWindow = decoded.copy(windowId = 594)
        assertTrue(ActionClaimCodec.decode(ActionClaimCodec.encode(mapOf("uber|7725" to withWindow)))["uber|7725"] == withWindow)
    }
}
