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
 * unlocking the phone lets the real screen be classified. A visible platform
 * window ends the late phase: only CONFIRMED/FAILED text or a final
 * UNVERIFIED/STILL_OFFERING reading is recorded, never a guess.
 */
object VerificationRetryPolicy {
    const val FAST_ATTEMPTS = 10
    const val FAST_RETRY_MS = 300L
    const val LATE_RETRY_MS = 2_000L
    const val LATE_WINDOW_MS = 60_000L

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
        val noPlatformWindow = outcome == AcceptanceConfirmationPolicy.Outcome.UNVERIFIED &&
            platformWindowCount == 0
        if (noPlatformWindow && sinceActionMs >= 0 && sinceActionMs + LATE_RETRY_MS <= LATE_WINDOW_MS) {
            return LATE_RETRY_MS
        }
        return null
    }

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
        return platformWindowCount > 0 &&
            attempt >= NODE_OCR_FIRST_ATTEMPT &&
            attempt % NODE_OCR_EVERY == 0
    }
}
