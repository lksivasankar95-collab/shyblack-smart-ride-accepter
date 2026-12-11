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
 */
object GestureSettlePolicy {
    /** Max movement (px) between two frames for the card to count as settled. */
    const val SETTLE_TOLERANCE_PX = 8

    /** Recheck frames before giving up (offer cards live for many seconds). */
    const val MAX_RECHECKS = 4

    enum class Decision { DISPATCH, RECHECK, CANCEL }

    data class Frame(
        val x: Int,
        val y: Int,
        val label: String,
    )

    fun decide(
        previous: Frame,
        current: Frame?,
        expectedFarePaise: Long?,
        currentFarePaise: Long?,
        recheck: Int,
    ): Decision {
        // Offer or accept control gone: never tap blind.
        if (current == null) return Decision.CANCEL
        if (current.label != previous.label) return Decision.CANCEL
        // A different (or unreadable) fare means another offer or a bad frame.
        if (expectedFarePaise == null || currentFarePaise != expectedFarePaise) {
            return if (currentFarePaise == null && recheck + 1 < MAX_RECHECKS) {
                Decision.RECHECK
            } else {
                Decision.CANCEL
            }
        }
        val settled = abs(current.x - previous.x) <= SETTLE_TOLERANCE_PX &&
            abs(current.y - previous.y) <= SETTLE_TOLERANCE_PX
        if (settled) return Decision.DISPATCH
        return if (recheck + 1 < MAX_RECHECKS) Decision.RECHECK else Decision.CANCEL
    }
}
