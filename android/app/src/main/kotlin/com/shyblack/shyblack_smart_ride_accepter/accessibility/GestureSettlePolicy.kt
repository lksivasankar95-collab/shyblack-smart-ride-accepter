package com.shyblack.shyblack_smart_ride_accepter.accessibility

import kotlin.math.abs

/**
 * Decides when an OCR-located accept control may be tapped (Uber Match fix,
 * 2026-12-11).
 *
 * Live evidence: Uber's offer card slides up from the bottom. ShyBlack's first
 * OCR frame located Match at y=2267 while the settled button was at y≈2226,
 * and the tap fell inside the entrance animation; Uber took no action. A
 * single-frame target is therefore never tapped. The same window is captured
 * again and the tap is allowed only when the same single accept label is found
 * at the same position (card settled) for the same fare. If the label or offer
 * disappears the tap is cancelled; if the card is still moving it is checked
 * again. One decision chain per offer, so at most one tap.
 *
 * Speed fix 2026-12-18 (owner request): fare readings are compared by a
 * bounded vote ([fareVerdict]) instead of "one different reading cancels".
 * REAL DEVICE 12-11 07:54 / 21:40: settle frames whose fare re-read did not
 * match were rechecked until the budget ran out and the offer was lost. A
 * single disagreeing OCR reading now asks for another frame; two disagreeing
 * readings, or no agreeing reading within [MAX_RECHECKS], still cancel. A tap
 * always needs the detection fare plus at least one independent agreeing
 * reading, and more agreeing than disagreeing readings: never an uncertain fare.
 */
object GestureSettlePolicy {
    /** Max movement (px) between two frames for the card to count as settled. */
    const val SETTLE_TOLERANCE_PX = 8

    /** Recheck frames before giving up (offer cards live for many seconds). */
    const val MAX_RECHECKS = 4

    /** Disagreeing fare readings that make the fare ambiguous (cancel). */
    const val MAX_FARE_CONFLICTS = 2

    /** A prior frame older than this cannot prove the card has settled. */
    const val PRIOR_FRAME_MAX_AGE_MS = 1_000L

    enum class Decision { DISPATCH, RECHECK, CANCEL }

    enum class FareVerdict { CONFIRMED, PENDING, AMBIGUOUS }

    data class Frame(
        val x: Int,
        val y: Int,
        val label: String,
    )

    /**
     * [expectedFarePaise] is the detection frame's fare (eligible, unambiguous).
     * [readings] are the readable fares of the later frames of the same card,
     * oldest first; unreadable frames are simply absent.
     */
    fun fareVerdict(expectedFarePaise: Long?, readings: List<Long>): FareVerdict {
        if (expectedFarePaise == null) return FareVerdict.AMBIGUOUS
        val agree = readings.count { it == expectedFarePaise }
        val conflict = readings.size - agree
        return when {
            conflict >= MAX_FARE_CONFLICTS -> FareVerdict.AMBIGUOUS
            agree >= 1 && agree > conflict -> FareVerdict.CONFIRMED
            else -> FareVerdict.PENDING
        }
    }

    fun decide(
        previous: Frame,
        current: Frame?,
        expectedFarePaise: Long?,
        fareReadings: List<Long>,
        recheck: Int,
    ): Decision {
        // Offer or accept control gone: never tap blind.
        if (current == null) return Decision.CANCEL
        if (current.label != previous.label) return Decision.CANCEL
        val verdict = fareVerdict(expectedFarePaise, fareReadings)
        if (verdict == FareVerdict.AMBIGUOUS) return Decision.CANCEL
        val settled = isSettled(previous, current)
        if (verdict == FareVerdict.CONFIRMED && settled) return Decision.DISPATCH
        return if (recheck + 1 < MAX_RECHECKS) Decision.RECHECK else Decision.CANCEL
    }

    /** Single-reading form (the reading of [current] only). */
    fun decide(
        previous: Frame,
        current: Frame?,
        expectedFarePaise: Long?,
        currentFarePaise: Long?,
        recheck: Int,
    ): Decision = decide(previous, current, expectedFarePaise, listOfNotNull(currentFarePaise), recheck)

    fun isSettled(a: Frame, b: Frame): Boolean =
        abs(a.x - b.x) <= SETTLE_TOLERANCE_PX && abs(a.y - b.y) <= SETTLE_TOLERANCE_PX

    /**
     * Uber screenshot sequencing (2026-12-18): the intermediate settle
     * screenshot can be skipped only when an earlier detection frame of the
     * same window, at most [PRIOR_FRAME_MAX_AGE_MS] older, already shows the
     * same label at the same position with the same readable fare. Those two
     * frames prove what the settle frame would prove (settled card, same
     * offer). The final confirmation screenshot before the tap is never
     * skipped.
     */
    fun canSkipSettle(
        prior: Frame?,
        priorFarePaise: Long?,
        priorAgeMs: Long?,
        current: Frame,
        expectedFarePaise: Long?,
    ): Boolean {
        if (prior == null || priorFarePaise == null || priorAgeMs == null || expectedFarePaise == null) return false
        if (priorAgeMs < 0L || priorAgeMs > PRIOR_FRAME_MAX_AGE_MS) return false
        if (prior.label != current.label) return false
        if (fareVerdict(expectedFarePaise, listOf(priorFarePaise)) != FareVerdict.CONFIRMED) return false
        return isSettled(prior, current)
    }
}
