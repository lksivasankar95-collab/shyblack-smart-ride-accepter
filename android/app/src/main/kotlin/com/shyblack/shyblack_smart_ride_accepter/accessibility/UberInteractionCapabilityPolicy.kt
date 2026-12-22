package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * UC1 (2026-12-13): stop sending Uber taps that Uber demonstrably ignores.
 *
 * REAL DEVICE evidence (com.ubercab.driver 4.608–4.609, API 37):
 * - Uber's offer card has no accessibility node for Match/Confirm (one
 *   UberComposeView, card text readable only by OCR), so ACTION_CLICK is
 *   impossible and only the gesture path can be used.
 * - 9 completed gesture taps (12-11 … 12-13 12:14, floating panel already
 *   hidden during the tap since U8): 0 CONFIRMED, 5 STILL_OFFERING (card still
 *   on screen after every verify pass), 4 UNVERIFIED. Earlier: 17/17 ignored.
 * - The driver's own finger tap worked on the same cards.
 *
 * Owner decision 2026-12-23: the driver may also turn on fast tap methods
 * (Settings, Fast tap). The streak is kept per method, so this same limit
 * applies to each of them. After [REJECTION_THRESHOLD] consecutive taps that
 * Uber left on screen, Uber taps stop and the driver is told to accept by hand.
 * Fresh trial when the Uber app version changes or the driver re-confirms auto
 * accept in Settings. Rapido and Ola are never affected.
 *
 * Only STILL_OFFERING counts as a rejection (the card provably stayed after the
 * tap). UNVERIFIED and FAILED are not evidence either way; CONFIRMED resets.
 */
object UberInteractionCapabilityPolicy {
    const val REJECTION_THRESHOLD = 3
    const val BLOCK_REASON = "blocked_platform_ignored_taps"

    data class State(
        val rejectedStreak: Int = 0,
        /** Uber app versionCode the streak was measured on; -1 = none yet. */
        val appVersionCode: Long = -1L,
    )

    enum class Capability { SUPPORTED, UNKNOWN, REJECTED_BY_PLATFORM }

    fun capability(state: State, platform: RidePlatform, appVersionCode: Long): Capability = when {
        platform != RidePlatform.UBER -> Capability.SUPPORTED
        state.appVersionCode != appVersionCode -> Capability.UNKNOWN
        state.rejectedStreak >= REJECTION_THRESHOLD -> Capability.REJECTED_BY_PLATFORM
        else -> Capability.UNKNOWN
    }

    /** True when a tap may still be sent (all other gates apply unchanged). */
    fun mayDispatch(state: State, platform: RidePlatform, appVersionCode: Long): Boolean =
        capability(state, platform, appVersionCode) != Capability.REJECTED_BY_PLATFORM

    /** Fold one FINAL verification outcome of a tap that was really delivered. */
    fun afterVerification(
        state: State,
        platform: RidePlatform,
        appVersionCode: Long,
        outcome: AcceptanceConfirmationPolicy.Outcome,
    ): State {
        if (platform != RidePlatform.UBER) return state
        val base = if (state.appVersionCode == appVersionCode) state else State(appVersionCode = appVersionCode)
        return when (outcome) {
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED -> base.copy(rejectedStreak = 0)
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING ->
                base.copy(rejectedStreak = (base.rejectedStreak + 1).coerceAtMost(REJECTION_THRESHOLD))
            else -> base
        }
    }
}
