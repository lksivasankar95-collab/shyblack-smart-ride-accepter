package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Platform-screen proof of an accepted ride, from the screen class Android
 * reports in TYPE_WINDOW_STATE_CHANGED (no screen text needed).
 *
 * REAL DEVICE 2026-12-20 21:15 and 21:22 (g45): after ShyBlack's CONFIRM tap
 * on Rapido's pop-up card, Rapido opened
 * `com.rapido.rider.order.inorder.presentation.ui.InOrderActivity` (its
 * in-ride screen), but its text matched no confirmation phrase, so both
 * rides stayed "result unknown" and the dashboard's Accepted count stayed 0.
 *
 * Only a screen OPENED AFTER the tap and within [MAX_AFTER_TAP_MS] counts; an
 * in-ride screen that was already open before the tap proves nothing.
 */
object AcceptedScreenEvidence {
    const val MAX_AFTER_TAP_MS = 20_000L
    const val EVIDENCE = "rapido_in_order_screen_opened"

    fun isAcceptedRideScreen(platform: RidePlatform, pkg: String?, className: String?): Boolean {
        if (pkg == null || className == null) return false
        return when (platform) {
            RidePlatform.RAPIDO -> pkg == "com.rapido.rider" && className.contains(".order.inorder.")
            else -> false
        }
    }

    /** [openedAt] and [executedAt] on the same monotonic clock. */
    fun confirmsTap(openedAt: Long?, executedAt: Long): Boolean =
        openedAt != null && openedAt >= executedAt && openedAt - executedAt <= MAX_AFTER_TAP_MS
}
