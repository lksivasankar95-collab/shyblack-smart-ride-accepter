package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * OLA-4 (2026-12-15, REAL DEVICE 06:55:04–06:55:10): one Ola popup produced
 * five History rows. Two causes, both handled here (Ola only):
 *
 *  1. The first read was approved but had no accept button yet
 *     (no_action_target), and was written as a terminal actionBlocked row.
 *     The later read that found the button became a second row. Such a read
 *     now stays open ([awaitingActionTarget]): the next read of the same card
 *     that finds the button dispatches under the original record through the
 *     existing one-shot re-evaluation claim. If none arrives within
 *     [TARGET_WAIT_MS] the original row is written as actionBlocked as before.
 *
 *  2. OCR reads of the same card had no readable fare (no identity) and
 *     became "rejected" rows. A fare-less Ola read is dropped when a
 *     fare-bearing Ola offer was seen within [REPEAT_WINDOW_MS] and, if both
 *     pickups are known, they are compatible ([isRepeatFarelessFrame]).
 *     Fail-safe: a fare-less read can never be accepted; only the false row
 *     is dropped. Mirrors RapidoExitFramePolicy.
 */
object OlaOfferFramePolicy {
    /** Ola's popup counts down ~10 s; a fare-less read within this is the same card. */
    const val REPEAT_WINDOW_MS = 15_000L

    /** How long an approved, button-less Ola read waits for a read that finds the button. */
    const val TARGET_WAIT_MS = 12_000L

    /** OLA-8: History reason when Ola withdrew the card during its countdown. */
    const val WITHDRAWN_REASON = "ola_withdrawn_during_countdown"

    /** The card counts as withdrawn only if it vanished this soon after a countdown read. */
    const val WITHDRAWN_GAP_MS = 2_000L

    /**
     * OLA-8 (2026-12-15): reason written when an approved, button-less Ola
     * offer times out. REAL DEVICE 08:05/08:07/08:12 (1.0.21): the card was
     * read with "ACCEPT IN n" (disabled) ~1 s apart and vanished ~2.6 s in;
     * the driver confirmed Ola withdrew it. "No button found" was misleading.
     * Withdrawn only when: the button was never seen enabled, the card was
     * seen counting down, and it vanished within [WITHDRAWN_GAP_MS] of that.
     * Anything else keeps [originalReason].
     */
    fun expiryReason(
        originalReason: String,
        countdownLastSeenAt: Long?,
        enabledSeen: Boolean,
        cardGoneAt: Long?,
    ): String {
        if (enabledSeen || countdownLastSeenAt == null || cardGoneAt == null) return originalReason
        val gap = cardGoneAt - countdownLastSeenAt
        return if (gap in 0..WITHDRAWN_GAP_MS) WITHDRAWN_REASON else originalReason
    }

    /**
     * OLA-5: the eligible alert for an Ola offer ShyBlack is tapping (or about
     * to tap once the button is readable) must not pop over the Ola card.
     */
    fun quietAlert(platform: RidePlatform, tapRequested: Boolean, awaitingButton: Boolean): Boolean =
        platform == RidePlatform.OLA && (tapRequested || awaitingButton)

    private val safeButtonPattern = Regex("""^[A-Za-z ]{1,16}[0-9]{0,3}[sS]?$""")

    /** OLA-5 probe: a short button-like text, else only its length (never screen text). */
    fun safeButtonText(raw: String): String {
        val text = raw.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return "-"
        return if (safeButtonPattern.matches(text)) "\"$text\"" else "len${text.length}"
    }

    fun isRepeatFarelessFrame(
        platform: RidePlatform,
        farePaise: Long?,
        pickupKm: Double?,
        nowMs: Long,
        recent: Sequence<OfferDedupePolicy.Entry>,
    ): Boolean {
        if (platform != RidePlatform.OLA || farePaise != null) return false
        return recent.any { entry ->
            entry.platform == RidePlatform.OLA.wireName &&
                entry.dedupeKey.isNotBlank() &&
                nowMs - entry.referenceAt in 0L..REPEAT_WINDOW_MS &&
                OfferDedupePolicy.pickupCompatible(entry.pickupKm, pickupKm)
        }
    }

    /**
     * An approved Ola read that only lacks the accept button: keep it open
     * for a later read of the same card instead of a terminal actionBlocked.
     */
    fun awaitingActionTarget(
        platform: RidePlatform,
        testMode: Boolean,
        eligibility: Eligibility,
        decision: AutoAcceptDecision,
        hasActionTarget: Boolean,
        offerExpired: Boolean,
    ): Boolean = platform == RidePlatform.OLA &&
        !testMode &&
        eligibility == Eligibility.ELIGIBLE &&
        decision.autoAcceptDecision &&
        !decision.duplicate &&
        !decision.realPlatformActionBlocked &&
        !hasActionTarget &&
        !offerExpired
}
