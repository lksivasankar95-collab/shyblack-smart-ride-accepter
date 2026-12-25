package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** MC1 (UNIT; cases from the moto g45 on 2026-12-25). */
class OfferCardOnTopTest {
    private val uber = "com.ubercab.driver"
    private val rapido = "com.rapido.rider"
    private val ola = "com.olacabs.oladriver"
    private fun window(id: Int, pkg: String?, layer: Int, top: Int = 0) =
        DispatchWindow(id, pkg, 0, top, 720, 1600, layer)

    private fun onTop(
        windows: List<DispatchWindow>,
        platform: RidePlatform = RidePlatform.RAPIDO,
        id: Int = 7,
        active: String? = uber,
        screen: String? = null,
    ) = DispatchAuthorizationPolicy.offerCardOnTop(windows, platform, id, 360, 1300, active, screen)

    private val rapidoOverUber = listOf(window(1, uber, 1), window(7, rapido, 5, top = 800))

    @Test
    fun rapidoCardFloatingOverUberMayBeTapped() = assertTrue(onTop(rapidoOverUber))

    @Test
    fun cardBehindTheOtherAppStaysBlocked() =
        assertFalse(onTop(listOf(window(1, uber, 9), window(7, rapido, 5))))

    @Test
    fun anythingElseOverTheButtonStaysBlocked() {
        assertFalse(onTop(rapidoOverUber + window(8, "com.whatsapp", 9)))
        assertFalse(onTop(rapidoOverUber + window(8, null, 9)))
        assertFalse(onTop(rapidoOverUber + window(8, rapido, 9))) // another Rapido window, not this offer
    }

    @Test
    fun unknownOrGoneOfferWindowStaysBlocked() {
        assertFalse(onTop(rapidoOverUber, id = -1))
        assertFalse(onTop(rapidoOverUber, id = 6))
        assertFalse(onTop(emptyList()))
    }

    @Test
    fun aTripInTheOtherAppStaysBlocked() {
        val olaCard = listOf(window(1, rapido, 1), window(7, ola, 5))
        val trip = "com.rapido.rider.v2.ui.inorder.InOrderActivity"
        assertFalse(onTop(olaCard, RidePlatform.OLA, active = rapido, screen = trip))
        assertFalse(onTop(olaCard, RidePlatform.OLA, active = rapido, screen = null))
        assertTrue(onTop(olaCard, RidePlatform.OLA, active = rapido, screen = "com.rapido.rider.HomeActivity"))
        val rapidoCard = listOf(window(1, ola, 1), window(7, rapido, 5))
        assertFalse(onTop(rapidoCard, active = ola, screen = "x.BookingBaseActivity"))
        assertTrue(onTop(rapidoCard, active = ola, screen = "x.DashboardActivity"))
    }
}
