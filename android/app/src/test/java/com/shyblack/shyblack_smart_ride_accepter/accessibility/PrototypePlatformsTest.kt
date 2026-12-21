package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2026-12-20 prototype detection + accept for Porter, Namma Yatri and inDrive.
 * SIMULATED card texts (no live offer captured yet); driver rules ₹150 / 2 km.
 */
class PrototypePlatformsTest {
    private val minPaise = 15_000L
    private val maxKm = 2.0
    private val prototypes = listOf(RidePlatform.PORTER, RidePlatform.NAMMAYATRI, RidePlatform.INDRIVE)

    private fun eval(text: String, platform: RidePlatform) =
        OfferEvaluator.evaluateText(text, platform, minPaise, maxKm, false)

    private fun node(text: String?, desc: String? = null, clickable: Boolean = true, enabled: Boolean = true, i: Int = 0) =
        NodeSnapshot("android.widget.Button", null, text, desc, 0, 100 * i, 300, 100 * i + 80, clickable, enabled, true, 3)

    @Test fun `no platform is capture-only any more and all can act`() {
        for (p in prototypes) {
            assertFalse(OfferAdapters.isCaptureOnly(p))
            assertTrue(p in OfferAdapters.actionable)
        }
    }

    @Test fun `eligible card is detected, read and eligible on each platform`() {
        val cards = mapOf(
            RidePlatform.PORTER to "New order request\nTrip fare ₹600\nPickup 1 km\nDrop 8 km\nAccept",
            RidePlatform.NAMMAYATRI to "New ride request\n₹600\nPickup 1 km away\nDrop 8 km\nAccept",
            RidePlatform.INDRIVE to "New order\n₹600\nPickup 1 km\nDrop 8 km\nAccept for ₹600",
        )
        for ((p, text) in cards) {
            val r = eval(text, p)
            assertEquals("$p $r", true, r["looksLikeOffer"])
            assertEquals("$p $r", 60_000L, r["farePaise"])
            assertEquals("$p $r", 1.0, r["pickupDistanceKm"] as Double, 0.001)
            assertEquals("$p $r", "eligible", r["eligibility"])
        }
    }

    @Test fun `driver rules still apply - below minimum and pickup too far`() {
        for (p in prototypes) {
            assertEquals("ignored", eval("New ride request\nNew order\n₹120\nPickup 1 km\nDrop 8 km\nAccept", p)["eligibility"])
            assertEquals("rejected", eval("New ride request\nNew order\n₹600\nPickup 3 km\nDrop 8 km\nAccept", p)["eligibility"])
        }
    }

    @Test fun `an unlabelled distance is never guessed to be the pickup (fail closed)`() {
        for (p in prototypes) {
            val r = eval("New ride request\nNew order\n₹600\n1 km\n8 km\nAccept", p)
            assertNull("$p $r", r["pickupDistanceKm"])
        }
    }

    @Test fun `accept label allowlist and counter-bid safety`() {
        for (p in prototypes) {
            val a = OfferAdapters.forPlatform(p)
            assertEquals("CONFIRM", a.acceptLabel("Accept", null, 24))
            assertEquals("CONFIRM", a.acceptLabel("Accept order", null, 24))
            assertNull(a.acceptLabel("Decline", null, 24))
            assertNull(a.acceptLabel("Offer your fare", null, 24))
            assertNull(a.acceptLabel("+₹10", null, 24))
            assertNull(a.acceptLabel("Counter offer", null, 24))
        }
        val indrive = OfferAdapters.forPlatform(RidePlatform.INDRIVE)
        assertEquals("CONFIRM", indrive.acceptLabel("Accept for ₹600", null, 24))
        assertNull(indrive.acceptLabel("Accept for ₹600 +₹20", null, 24))
        assertNull(OfferAdapters.forPlatform(RidePlatform.PORTER).acceptLabel("Accept for ₹600", null, 24))
    }

    @Test fun `findAcceptNode picks the one Accept button and never a bid chip or disabled button`() {
        val a = OfferAdapters.forPlatform(RidePlatform.NAMMAYATRI)
        val nodes = listOf(node("+₹10", i = 0), node("+₹20", i = 1), node("Decline", i = 2), node("Accept", i = 3))
        assertEquals(3, a.findAcceptNode(nodes))
        assertNull(a.findAcceptNode(listOf(node("Accept", enabled = false))))
        assertNull(a.findAcceptNode(listOf(node("+₹10"), node("Offer your fare", i = 1))))
    }

    @Test fun `bid chips next to the fare make it ambiguous, so nothing is accepted`() {
        val r = eval("New order\n₹600\n₹650\n₹700\nPickup 1 km\nDrop 8 km\nAccept for ₹600", RidePlatform.INDRIVE)
        assertNotEquals("eligible", r["eligibility"])
    }
}
