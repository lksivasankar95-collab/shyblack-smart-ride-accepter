package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TapOverlayPolicyTest {
    @Test fun `panel is hidden before Ola taps (regression 2026-12-20)`() {
        assertTrue(TapOverlayPolicy.hidePanelBeforeTap(RidePlatform.OLA))
    }

    @Test fun `panel is still hidden before Uber taps (U8)`() {
        assertTrue(TapOverlayPolicy.hidePanelBeforeTap(RidePlatform.UBER))
    }

    @Test fun `Rapido node click and unknown platforms are unchanged`() {
        assertFalse(TapOverlayPolicy.hidePanelBeforeTap(RidePlatform.RAPIDO))
        assertFalse(TapOverlayPolicy.hidePanelBeforeTap(null))
    }

    private fun box(id: Int, layer: Int, l: Int, t: Int, r: Int, b: Int, pkg: String? = null) =
        TapOverlayPolicy.WindowBox(id, layer, l, t, r, b, pkg)

    @Test fun `covering windows are the higher overlapping ones only`() {
        // Live 2026-12-20 21:24: Ola card 0,77-720,754; ShyBlack panel 26,223-335,392 above it.
        val ola = box(138, 5, 0, 77, 720, 754, "com.olacabs.oladriver")
        val panel = box(120, 9, 26, 223, 335, 392)
        val below = box(13, 1, 0, 0, 720, 1600, "com.motorola.launcher3")
        val aboveElsewhere = box(7, 8, 0, 1400, 720, 1600)
        val touchingEdgeOnly = box(8, 8, 0, 754, 720, 900)
        val covering = TapOverlayPolicy.coveringWindows(ola, listOf(ola, panel, below, aboveElsewhere, touchingEdgeOnly))
        org.junit.Assert.assertEquals(listOf(120), covering.map { it.id })
    }
}
