package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * PT1 (REAL DEVICE 2026-12-24 19:34, Uber Rs 127.09 twice): an approved offer
 * was given up at the first pre-tap block (failed_stale_action_node, then
 * failed_stale_offer_window) although the first card stayed on screen.
 *
 * Nothing has been tapped when these reasons occur, so the same attempt may
 * look again. Every new look repeats all checks on a fresh screenshot (label,
 * fare, position, window ownership, authorization, freshness) and needs the
 * very same window. A refusal by authorization, package or foreground checks,
 * changed label pixels (possibly another offer: two in a row had the same
 * fare) or anything after a tap was sent is never retried: unknown reasons are
 * final (fail closed).
 */
object PreTapRetryPolicy {
    const val MAX_GESTURE_RETRIES = 2
    const val RETRY_DELAY_MS = 400L
    const val STALE_WINDOW = "failed_stale_offer_window"

    /** The accessibility node is unusable; the on-screen button may still be there. */
    private val nodeReasons = setOf(
        "failed_stale_action_node",
        "failed_node_not_actionable",
        "failed_action_label_stale",
        STALE_WINDOW,
    )

    /** The card was covered or could not be captured for a moment. */
    private val gestureReasons = setOf(
        STALE_WINDOW,
        DispatchFreshnessPolicy.CAPTURE_REASON,
    )

    fun nodeFallsBack(reason: String): Boolean = reason in nodeReasons

    fun gestureRetries(reason: String, retriesUsed: Int): Boolean =
        reason in gestureReasons && retriesUsed in 0 until MAX_GESTURE_RETRIES
}
