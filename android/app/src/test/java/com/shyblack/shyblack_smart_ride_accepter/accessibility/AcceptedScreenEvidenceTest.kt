package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AcceptedScreenEvidenceTest {
    private val inOrder = "com.rapido.rider.order.inorder.presentation.ui.InOrderActivity"

    @Test fun `Rapido in-ride screen is accepted-ride evidence (live 2026-12-20)`() {
        assertTrue(AcceptedScreenEvidence.isAcceptedRideScreen(RidePlatform.RAPIDO, "com.rapido.rider", inOrder))
    }

    @Test fun `other screens, packages and platforms are not evidence`() {
        assertFalse(AcceptedScreenEvidence.isAcceptedRideScreen(RidePlatform.RAPIDO, "com.rapido.rider", "com.rapido.rider.home.HomeActivity"))
        assertFalse(AcceptedScreenEvidence.isAcceptedRideScreen(RidePlatform.RAPIDO, "com.other.app", inOrder))
        assertFalse(AcceptedScreenEvidence.isAcceptedRideScreen(RidePlatform.OLA, "com.rapido.rider", inOrder))
        assertFalse(AcceptedScreenEvidence.isAcceptedRideScreen(RidePlatform.RAPIDO, null, inOrder))
        assertFalse(AcceptedScreenEvidence.isAcceptedRideScreen(RidePlatform.RAPIDO, "com.rapido.rider", null))
    }

    @Test fun `only a screen opened after the tap and soon after counts`() {
        assertTrue(AcceptedScreenEvidence.confirmsTap(openedAt = 1_400L, executedAt = 0L))
        assertFalse(AcceptedScreenEvidence.confirmsTap(openedAt = null, executedAt = 0L))
        assertFalse(AcceptedScreenEvidence.confirmsTap(openedAt = 900L, executedAt = 1_000L)) // already open before the tap
        assertFalse(AcceptedScreenEvidence.confirmsTap(openedAt = 25_000L, executedAt = 0L)) // too late
    }
}
