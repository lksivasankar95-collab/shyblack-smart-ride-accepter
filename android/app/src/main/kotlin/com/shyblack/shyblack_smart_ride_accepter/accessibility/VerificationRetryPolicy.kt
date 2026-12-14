package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * When to look at the screen again after an accept action.
 *
 * Fast phase: [FAST_ATTEMPTS] checks [FAST_RETRY_MS] apart while the screen is
 * mid-transition (STILL_OFFERING or UNVERIFIED).
 *
 * Late phase: Rapido shows its offer over the lock screen, but its in-order
 * screen is hidden by the keyguard once the ride is accepted (live 22:21:54).
 * When the fast phase ends with no platform window at all, keep checking every
 * [LATE_RETRY_MS] until [LATE_WINDOW_MS] after the action, so the driver
 * unlocking the phone lets the real screen be classified.
 *
 * Fix 2 (2026-12-14): a visible platform window whose text proves nothing
 * (UNVERIFIED, e.g. Rapido's 11-character loading screen, live ₹76 07:55:35)
 * no longer ends the check after the fast phase: it is re-read every
 * [LATE_RETRY_MS] until [LATE_VISIBLE_WINDOW_MS] after the action. A final
 * STILL_OFFERING reading still ends at once. Only CONFIRMED/FAILED text or a
 * timed-out UNVERIFIED reading is recorded, never a guess.
 */
object VerificationRetryPolicy {
    const val FAST_ATTEMPTS = 10
    const val FAST_RETRY_MS = 300L
    const val LATE_RETRY_MS = 2_000L
    const val LATE_WINDOW_MS = 60_000L
    const val LATE_VISIBLE_WINDOW_MS = 20_000L

    /** Delay before the next check, or null when [outcome] is final. */
    fun nextDelayMs(
        outcome: AcceptanceConfirmationPolicy.Outcome,
        attempt: Int,
        platformWindowCount: Int,
        sinceActionMs: Long,
    ): Long? {
        if (outcome == AcceptanceConfirmationPolicy.Outcome.CONFIRMED ||
            outcome == AcceptanceConfirmationPolicy.Outcome.FAILED
        ) {
            return null
        }
        if (attempt + 1 < FAST_ATTEMPTS) return FAST_RETRY_MS
        if (outcome != AcceptanceConfirmationPolicy.Outcome.UNVERIFIED || sinceActionMs < 0) return null
        val limit = if (platformWindowCount == 0) LATE_WINDOW_MS else LATE_VISIBLE_WINDOW_MS
        return if (sinceActionMs + LATE_RETRY_MS <= limit) LATE_RETRY_MS else null
    }

    /**
     * Fix 2: whether this node-path attempt is one that may OCR, so it must
     * run on the main thread (window candidates, screenshot). Every other
     * node-path attempt reads accessibility text off the main thread.
     */
    fun isNodeOcrAttempt(attempt: Int): Boolean =
        attempt >= NODE_OCR_FIRST_ATTEMPT && attempt % NODE_OCR_EVERY == 0

    /**
     * Fix 2: the reason recorded for a final outcome. A final UNVERIFIED is
     * always the end of the allowed time, so it is recorded as a timeout,
     * never as acceptance.
     */
    fun finalReason(outcome: AcceptanceConfirmationPolicy.Outcome): String =
        if (outcome == AcceptanceConfirmationPolicy.Outcome.UNVERIFIED) {
            REASON_TIMEOUT
        } else {
            "verify_${outcome.name.lowercase()}"
        }

    const val REASON_TIMEOUT = "verify_timeout"
    const val REASON_SUPERSEDED = "verify_superseded"

    /** First fast attempt (≈1 s after the action) that may OCR a visible window. */
    const val NODE_OCR_FIRST_ATTEMPT = 3
    const val NODE_OCR_EVERY = 3

    /**
     * Whether an UNVERIFIED accessibility reading should be re-read with OCR.
     * The gesture path (Uber) already OCRs every check. On the node path a
     * visible platform window whose accessibility text proves nothing (Rapido's
     * in-order screen, live 22:47) is OCR'd on attempts 3, 6, 9 only, so a
     * transition gets time to settle and OCR stays rare. The OCR text is
     * classified by the same phrase rules.
     */
    fun shouldOcrVerify(
        gestureOcr: Boolean,
        outcome: AcceptanceConfirmationPolicy.Outcome,
        platformWindowCount: Int,
        attempt: Int,
    ): Boolean {
        if (outcome != AcceptanceConfirmationPolicy.Outcome.UNVERIFIED) return false
        if (gestureOcr) return true
        return platformWindowCount > 0 && isNodeOcrAttempt(attempt)
    }
}
