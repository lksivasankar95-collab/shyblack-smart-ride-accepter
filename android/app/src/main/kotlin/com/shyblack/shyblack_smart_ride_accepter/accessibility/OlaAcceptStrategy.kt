package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Ola-only accept fallback chain (owner request 2026-12-14). Pure: no Android
 * types, so the ordering, stop rules and gesture geometry are unit-tested.
 *
 * The service runs one step at a time. Before every step it re-runs the full
 * dispatch gate (authorization, call, foreground, node freshness, package,
 * visibility, label; window ownership for gestures). After a step that ran it
 * reads the Ola windows and asks [next] what to do:
 *  - CONFIRMED            → stop, confirmed.
 *  - PLATFORM_FAILED      → stop, failed (explicit failure text; never tap again).
 *  - OFFER_GONE           → stop, unverified (never tap again).
 *  - STILL_OFFERING / NOT_RUN → next step, unless the plan is exhausted or the
 *    chain has run for [MAX_CHAIN_MS] (then stop, failed).
 *
 * Uber and Rapido never use this chain.
 */
object OlaAcceptStrategy {
    const val VERIFY_DELAY_MS = 450L
    const val MAX_CHAIN_MS = 4000L
    const val TAP_DURATION_MS = 150L
    const val SWIPE_DURATION_MS = 200L
    const val RETRY_DELAY_MS = 150L
    const val MAX_PARENT_LEVELS = 3

    /**
     * OLA-3: while Ola's "ACCEPT IN <n>" button is disabled the chain re-runs
     * the whole gate every [ENABLE_POLL_MS] until the node is enabled, the
     * offer goes, or [MAX_CHAIN_MS]. A disabled node is never tapped.
     */
    const val ENABLE_POLL_MS = 150L
    const val NOT_ENABLED_REASON = "failed_node_not_enabled"
    const val WAIT_ENABLED_LOG = "ola_wait_enabled"

    /** Keep waiting for a disabled accept node only inside the chain time cap. */
    fun shouldWaitForEnabled(gateReason: String?, elapsedMs: Long): Boolean =
        gateReason == NOT_ENABLED_REASON && elapsedMs + ENABLE_POLL_MS <= MAX_CHAIN_MS

    /** Swipe start/end as a fraction of the button width. */
    const val SWIPE_START_FRACTION = 0.15
    const val SWIPE_END_FRACTION = 0.90

    enum class OlaAcceptStep(
        val wireName: String,
        val isGesture: Boolean,
        /** Steps that act on the node itself require it to be clickable. */
        val requiresClickableNode: Boolean,
    ) {
        NODE_CLICK("a_node_click", isGesture = false, requiresClickableNode = true),
        FOCUS_SELECT_CLICK("b_focus_select_click", isGesture = false, requiresClickableNode = true),
        PARENT_CLICK("c_parent_click", isGesture = false, requiresClickableNode = false),
        CENTER_TAP("d_center_tap", isGesture = true, requiresClickableNode = false),
        SWIPE("e_swipe", isGesture = true, requiresClickableNode = false),
        RETRY_TAP_AND_CLICK("f_retry_tap_click", isGesture = true, requiresClickableNode = false),
    }

    enum class StepOutcome { CONFIRMED, STILL_OFFERING, OFFER_GONE, PLATFORM_FAILED, NOT_RUN }

    sealed class Decision {
        data class RunNext(val index: Int) : Decision()
        data class StopConfirmed(val reason: String) : Decision()
        data class StopUnverified(val reason: String) : Decision()
        data class StopFailed(val reason: String) : Decision()
    }

    const val REASON_CONFIRMED = "ola_chain_confirmed"
    const val REASON_OFFER_GONE = "ola_offer_gone_unconfirmed"
    const val REASON_PLATFORM_FAILED = "ola_platform_failed"
    const val REASON_EXHAUSTED = "ola_all_steps_exhausted"
    const val REASON_TIME_CAP = "ola_time_cap"

    private val NORMAL_PLAN = listOf(
        OlaAcceptStep.NODE_CLICK,
        OlaAcceptStep.FOCUS_SELECT_CLICK,
        OlaAcceptStep.PARENT_CLICK,
        OlaAcceptStep.CENTER_TAP,
        OlaAcceptStep.SWIPE,
        OlaAcceptStep.RETRY_TAP_AND_CLICK,
    )

    private val SWIPE_PLAN = listOf(
        OlaAcceptStep.NODE_CLICK,
        OlaAcceptStep.SWIPE,
        OlaAcceptStep.CENTER_TAP,
        OlaAcceptStep.FOCUS_SELECT_CLICK,
        OlaAcceptStep.PARENT_CLICK,
        OlaAcceptStep.RETRY_TAP_AND_CLICK,
    )

    /** [touchOnly]: a fast tap method is on, so accessibility node clicks are left out. */
    fun plan(swipeButton: Boolean, touchOnly: Boolean = false): List<OlaAcceptStep> =
        (if (swipeButton) SWIPE_PLAN else NORMAL_PLAN).filter { !touchOnly || it.isGesture }

    /** True when any of [labels] reads like a swipe/slide-to-accept control. */
    fun isSwipeLabel(vararg labels: CharSequence?): Boolean = labels.any { label ->
        val lower = label?.toString()?.lowercase().orEmpty()
        lower.contains("swipe") || lower.contains("slide")
    }

    fun next(outcome: StepOutcome, index: Int, planSize: Int, elapsedMs: Long): Decision = when (outcome) {
        StepOutcome.CONFIRMED -> Decision.StopConfirmed(REASON_CONFIRMED)
        StepOutcome.PLATFORM_FAILED -> Decision.StopFailed(REASON_PLATFORM_FAILED)
        StepOutcome.OFFER_GONE -> Decision.StopUnverified(REASON_OFFER_GONE)
        StepOutcome.STILL_OFFERING, StepOutcome.NOT_RUN -> when {
            index >= planSize - 1 -> Decision.StopFailed(REASON_EXHAUSTED)
            elapsedMs >= MAX_CHAIN_MS -> Decision.StopFailed(REASON_TIME_CAP)
            else -> Decision.RunNext(index + 1)
        }
    }

    /**
     * Maps a post-step screen classification to a chain outcome. No Ola
     * window, or an Ola window with neither the accept control nor a
     * confirmation, means the offer is gone: the chain must not tap again.
     */
    fun fromVerification(
        outcome: AcceptanceConfirmationPolicy.Outcome,
        olaWindowCount: Int,
        acceptNodeStillLive: Boolean = false,
    ): StepOutcome = when {
        outcome == AcceptanceConfirmationPolicy.Outcome.CONFIRMED -> StepOutcome.CONFIRMED
        outcome == AcceptanceConfirmationPolicy.Outcome.FAILED -> StepOutcome.PLATFORM_FAILED
        olaWindowCount <= 0 -> StepOutcome.OFFER_GONE
        outcome == AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING -> StepOutcome.STILL_OFFERING
        // OLA-3: the real Ola card ("ACCEPT IN 6", no "pickup"/"request" words)
        // never reads as STILL_OFFERING to the shared text rule; the accept node
        // itself still being live, visible and labelled is the Ola evidence.
        acceptNodeStillLive -> StepOutcome.STILL_OFFERING
        else -> StepOutcome.OFFER_GONE
    }

    /** How long to wait after a step ran before reading the screen. */
    fun verifyWaitMs(step: OlaAcceptStep): Long = VERIFY_DELAY_MS + gestureDurationMs(step)

    fun gestureDurationMs(step: OlaAcceptStep): Long = when (step) {
        OlaAcceptStep.CENTER_TAP, OlaAcceptStep.RETRY_TAP_AND_CLICK -> TAP_DURATION_MS
        OlaAcceptStep.SWIPE -> SWIPE_DURATION_MS
        else -> 0L
    }

    data class Point(val x: Int, val y: Int)

    /** Bounds that can carry a gesture (non-empty). */
    fun usableBounds(left: Int, top: Int, right: Int, bottom: Int): Boolean =
        right > left && bottom > top

    /** Center of the node bounds; always inside them. */
    fun centerPoint(left: Int, top: Int, right: Int, bottom: Int): Point = Point(
        (left + (right - left) / 2).coerceIn(left, right - 1),
        (top + (bottom - top) / 2).coerceIn(top, bottom - 1),
    )

    /** Horizontal swipe 15% → 90% of the width at mid-height; both points inside the bounds. */
    fun swipePoints(left: Int, top: Int, right: Int, bottom: Int): Pair<Point, Point> {
        val width = right - left
        val y = (top + (bottom - top) / 2).coerceIn(top, bottom - 1)
        val startX = (left + (width * SWIPE_START_FRACTION).toInt()).coerceIn(left, right - 1)
        val endX = (left + (width * SWIPE_END_FRACTION).toInt()).coerceIn(left, right - 1)
        return Point(startX, y) to Point(endX, y)
    }

    /** Every point a step will touch (gesture steps only; empty for node steps). */
    fun gesturePoints(step: OlaAcceptStep, left: Int, top: Int, right: Int, bottom: Int): List<Point> =
        when (step) {
            OlaAcceptStep.CENTER_TAP, OlaAcceptStep.RETRY_TAP_AND_CLICK ->
                listOf(centerPoint(left, top, right, bottom))
            OlaAcceptStep.SWIPE -> swipePoints(left, top, right, bottom).toList()
            else -> emptyList()
        }
}
