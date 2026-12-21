package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Whether ShyBlack hides its own floating panel (an untrusted
 * TYPE_APPLICATION_OVERLAY) before tapping a ride app's offer card.
 *
 * While the panel overlaps the card, the ride app's touches carry
 * FLAG_WINDOW_IS_PARTIALLY_OBSCURED and apps may drop them as tapjacking.
 * U8 (Uber) already hid it. REAL DEVICE 2026-12-20 21:24 (g45, Ola ₹174 /
 * 1.7 km): the panel window sat above Ola's card for the whole five-step chain
 * and Ola ignored every step. Hiding only our own window; nothing about the
 * ride app or other apps' windows is changed.
 */
object TapOverlayPolicy {
    private val hideFor = setOf(RidePlatform.UBER, RidePlatform.OLA)

    fun hidePanelBeforeTap(platform: RidePlatform?): Boolean = platform != null && platform in hideFor

    /** One accessibility window: id, z-layer, screen bounds, package (may be unknown). */
    data class WindowBox(
        val id: Int,
        val layer: Int,
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val pkg: String?,
    )

    /**
     * Windows drawn above the offer window that overlap it: the ones that make
     * the ride app's touches "partially obscured". Diagnostic only (logged before
     * the Ola chain); it never blocks or changes a tap.
     */
    fun coveringWindows(offer: WindowBox, all: List<WindowBox>): List<WindowBox> = all.filter {
        it.id != offer.id &&
            it.layer > offer.layer &&
            it.left < offer.right && offer.left < it.right &&
            it.top < offer.bottom && offer.top < it.bottom
    }
}
