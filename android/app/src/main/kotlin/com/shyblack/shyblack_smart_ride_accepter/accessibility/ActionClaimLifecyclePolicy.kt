package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * AR1 (auto-accept root cause, 2026-12-13): when may an [ActionSingleFlightGuard]
 * claim end before its hold expires?
 *
 * Before AR1 a granted claim was held for 60 s after its last sighting
 * whatever happened next. An attempt that the service stopped *before* any
 * tap (stale node, label changed, phone call, offer moved, ...) therefore
 * refused every later attempt at the same platform and fare with
 * `blocked_duplicate_action`, although nothing had been tapped.
 *
 * Rules (fail closed):
 *  - A pre-tap block ends the claim: no physical action was sent.
 *  - The two refusals that mean "another attempt owns or already used this
 *    offer" never end a claim (it is not theirs, or a tap was already sent).
 *  - After a delivered tap the claim ends only on a verified FAILED outcome
 *    (explicit platform failure text). STILL_OFFERING, UNVERIFIED and
 *    CONFIRMED keep it: the tap may still be accepted, so it is never repeated.
 *  - Unknown or empty reasons keep the claim.
 */
object ActionClaimLifecyclePolicy {
    /** D1: dispatch refused because this offer already had an action attempt. */
    const val REFUSED_REASON = "blocked_duplicate_action"

    /** Reasons recorded through the blocked path that do NOT mean "nothing tapped". */
    private val holdReasons = setOf(
        // The claim belongs to another attempt; this one never had it.
        REFUSED_REASON,
        // gestureDispatchedOffers: a tap was already sent for this record.
        "failed_duplicate_dispatch_suppressed",
    )

    /** Reason prefixes that describe a tap that was sent (never a pre-tap block). */
    private val tapPrefixes = listOf("click_", "gesture_", "verify_")

    /**
     * True when an attempt that was stopped with [reason] sent no tap, so its
     * claim may be released for a later, fully re-validated attempt.
     */
    fun releaseAfterBlock(reason: String?): Boolean {
        val code = reason?.trim().orEmpty()
        if (code.isEmpty()) return false
        if (code in holdReasons) return false
        if (tapPrefixes.any { code.startsWith(it) }) return false
        // Every blocked reason the service records before a tap is a
        // "failed_*" / "blocked_*" refusal (see ShyBlackAccessibilityService
        // recordDispatchBlocked call sites).
        return code.startsWith("failed_") || code.startsWith("blocked_")
    }

    /** True only when the platform showed the delivered tap did not take. */
    fun releaseAfterVerification(outcome: AcceptanceConfirmationPolicy.Outcome): Boolean =
        outcome == AcceptanceConfirmationPolicy.Outcome.FAILED

    /**
     * The lifecycle state for a dispatch refusal. A single-flight refusal is
     * a duplicate suppression, not a failed action; it is recorded as
     * actionBlocked ("Action blocked") instead of acceptanceFailed.
     */
    fun blockedState(reason: String): String =
        // UC1: a refused tap was never sent, like a single-flight refusal.
        // Cross-platform fare arbitration also stops before any tap.
        if (reason == REFUSED_REASON ||
            reason == UberInteractionCapabilityPolicy.BLOCK_REASON ||
            reason == CrossPlatformFareArbiter.OUTBID_REASON ||
            reason == CrossPlatformFareArbiter.LOCKED_REASON
        ) {
            AcceptanceLifecycle.ACTION_BLOCKED.wireName
        } else {
            AcceptanceLifecycle.ACCEPTANCE_FAILED.wireName
        }
}
