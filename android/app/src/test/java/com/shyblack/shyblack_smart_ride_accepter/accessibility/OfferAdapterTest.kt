package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OfferAdapter framework (2026-12-16). UNIT, synthetic text.
 * Rapido/Uber/Ola must behave exactly as before the refactor; Porter is
 * capture-only and must never be evaluated, accepted or tapped.
 */
class OfferAdapterTest {
    private val rapido = "Auto Xtra duty\n₹74.00\n1.4 km\nArea One\n0.8 km\nArea Two\nAccept"
    private val uber = "Uber\nSaver\n₹74.00\n4 min (1.4 km)\n18 min (8.1 km)\nMatch"
    private val ola = "Ride request\n₹74.00\nPickup: 1.4 km\nDrop 6 km\nAccept"

    private fun node(
        text: String?,
        left: Int = 0,
        top: Int = 0,
        clickable: Boolean = true,
        enabled: Boolean = true,
        desc: String? = null,
    ) = NodeSnapshot("android.widget.Button", null, text, desc, left, top, left + 100, top + 50, clickable, enabled, true, 3)

    @Test
    fun onlyRideAppsAreActionableAndPorterIsCaptureOnly() {
        assertEquals(setOf(RidePlatform.RAPIDO, RidePlatform.UBER, RidePlatform.OLA), OfferAdapters.actionable)
        assertTrue(OfferAdapters.isCaptureOnly(RidePlatform.PORTER))
        assertEquals(RidePlatform.PORTER, RidePlatform.fromPackage("com.theporter.android.driverapp"))
        // A guessed package must not resolve to Porter.
        assertNull(RidePlatform.fromPackage("com.theporter.android.customerapp"))
    }

    @Test
    fun existingAdaptersReturnTheSameFareAndOfferDecisionAsBefore() {
        for ((platform, text) in listOf(RidePlatform.RAPIDO to rapido, RidePlatform.OLA to ola)) {
            val adapter = OfferAdapters.forPlatform(platform)
            assertEquals(FareExtractor.extract(text, platform, allowMisreadRecovery = false), adapter.parseFare(text, false))
            assertEquals(FareExtractor.extract(text, platform, allowMisreadRecovery = true), adapter.parseFare(text, true))
            assertEquals(FareExtractor.looksLikeOffer(text, platform), adapter.detectOffer(text, emptyList(), true))
        }
        val u = OfferAdapters.forPlatform(RidePlatform.UBER)
        assertEquals(UberOrderDetectionEngine.toFareReading(uber, allowMisreadRecovery = false), u.parseFare(uber, false))
        assertEquals(UberOrderDetectionEngine.isUberOrderText(uber, true), u.detectOffer(uber, emptyList(), true))
        assertEquals(UberOrderDetectionEngine.isUberOrderText(uber, false), u.detectOffer(uber, emptyList(), false))
        assertEquals(1.4, OfferAdapters.forPlatform(RidePlatform.RAPIDO).parsePickup(rapido, null).distanceKm!!, 1e-9)
        assertEquals(1.4, OfferAdapters.forPlatform(RidePlatform.OLA).parsePickup(ola, null).distanceKm!!, 1e-9)
    }

    @Test
    fun findAcceptNodeNeedsExactlyOneEnabledClickableControl() {
        val adapter = OfferAdapters.forPlatform(RidePlatform.RAPIDO)
        assertEquals(1, adapter.findAcceptNode(listOf(node("₹74"), node("Accept", top = 600))))
        // The same control twice (same bounds) is still one control.
        assertEquals(0, adapter.findAcceptNode(listOf(node("Accept", top = 600), node("Accept", top = 600))))
        assertNull(adapter.findAcceptNode(listOf(node("Accept", top = 600), node("Accept", top = 900))))
        assertNull(adapter.findAcceptNode(listOf(node("Accept", enabled = false))))
        assertNull(adapter.findAcceptNode(listOf(node("Accept", clickable = false))))
        assertNull(adapter.findAcceptNode(listOf(node("Profile"))))
    }

    @Test
    fun porterAdapterNeverGuesses() {
        val porter = OfferAdapters.forPlatform(RidePlatform.PORTER)
        val text = "New order ₹450 Pickup 1.2 km Accept"
        assertFalse(porter.detectOffer(text, listOf(node("Accept")), true))
        val fare = porter.parseFare(text, false)
        assertNull(fare.farePaise)
        assertTrue(fare.ambiguous)
        assertNull(porter.parsePickup(text, null).distanceKm)
        assertNull(porter.acceptLabel("Accept", null, 24))
        assertNull(porter.findAcceptNode(listOf(node("Accept"))))
        assertFalse(porter.confirmAccepted("Trip started Navigate to pickup"))
        // The evaluator fails closed on Porter text.
        val evaluation = OfferEvaluator.evaluate(text, RidePlatform.PORTER, null, 5_000L, 5.0, false)
        assertTrue(evaluation.eligibility != Eligibility.ELIGIBLE)
    }

    @Test
    fun porterIsNeverAutoEvenWithEverySwitchOn() {
        val p = RidePlatform.PORTER
        assertFalse(PlatformInteractionPolicy.autoSupported(p, complianceAuthorized = true))
        assertEquals(PlatformInteractionPolicy.Mode.MANUAL, PlatformInteractionPolicy.mode(p, productionEnabled = true, testMode = false, complianceAuthorized = true))
        val decision = AutoAcceptPolicy.evaluate(
            eligibility = Eligibility.ELIGIBLE,
            platform = p,
            farePaise = 50_000L,
            pickupDistanceKm = 1.0,
            maxPickupDistanceKm = 5.0,
            decisionEnabled = true,
            duplicate = false,
            offerExpired = false,
            realPlatformActionsAllowed = true,
            hasActionTarget = true,
        )
        assertFalse(decision.realPlatformActionPerformed)
        assertFalse(decision.autoAcceptDecision)
    }

    @Test
    fun counterBidControlsAreNeverAccept() {
        for (label in listOf("Offer your fare", "Counter offer", "Propose price", "+ ₹10", "Raise", "Your price", "Bid")) {
            assertTrue(label, BidSafety.isCounterBidLabel(label))
        }
        for (label in listOf("Accept", "Accept for ₹120", "Match", "Confirm")) {
            assertFalse(label, BidSafety.isCounterBidLabel(label))
        }
        assertEquals(AcceptModel.FIXED_FARE, OfferAdapters.forPlatform(RidePlatform.PORTER).acceptModel)
    }

    @Test
    fun captureDumpOncePerDistinctScreenThrottledAndCapped() {
        val policy = CaptureDumpPolicy()
        val a = listOf(node("Home"))
        val b = listOf(node("₹450"), node("Accept", top = 600))
        assertTrue(policy.shouldDump(RidePlatform.PORTER, a, 0L))
        assertFalse("same screen", policy.shouldDump(RidePlatform.PORTER, a, 5_000L))
        assertFalse("throttled", policy.shouldDump(RidePlatform.PORTER, b, 500L))
        assertTrue(policy.shouldDump(RidePlatform.PORTER, b, 1_500L))
        assertFalse("empty", policy.shouldDump(RidePlatform.PORTER, emptyList(), 9_000L))
        // Per-minute cap.
        val capped = CaptureDumpPolicy()
        var dumps = 0
        for (i in 0 until 40) if (capped.shouldDump(RidePlatform.PORTER, listOf(node("t$i")), i * 1_000L)) dumps++
        assertEquals(CaptureDumpPolicy.MAX_PER_MINUTE, dumps)
    }

    @Test
    fun captureLineCarriesEveryRequestedField() {
        val n = NodeSnapshot(
            "android.widget.TextView", "com.theporter.android.driverapp:id/fare", "₹450\nCash", "Fare",
            10, 20, 110, 70, clickable = false, enabled = true, visible = true, depth = 4,
        )
        assertEquals(
            "dump=x i=2 d=4 cls=TextView id=fare text=\"₹450 Cash\" desc=\"Fare\" b=10,20,110,70 click=false en=true vis=true",
            CaptureDumpPolicy.line("x", 2, n),
        )
        val header = CaptureDumpPolicy.header("x", RidePlatform.PORTER, "com.theporter.android.driverapp", 7, listOf(n))
        assertTrue(header, header.contains("platform=porter") && header.contains("rupee=true") && header.contains("nodes=1"))
    }

    @Test
    fun nammaYatriAndInDriveAreCaptureOnlyAndNeverAuto() {
        assertEquals(RidePlatform.NAMMAYATRI, RidePlatform.fromPackage("in.juspay.nammayatripartner"))
        // inDrive's real package has capitals; matching ignores case, lookups keep it.
        assertEquals(RidePlatform.INDRIVE, RidePlatform.fromPackage("sinet.startup.inDriver"))
        assertEquals(RidePlatform.INDRIVE, RidePlatform.fromPackage("sinet.startup.indriver"))
        assertEquals("sinet.startup.inDriver", RidePlatform.INDRIVE.packageNames.first())
        assertNull(RidePlatform.fromPackage("in.juspay.nammayatri"))
        assertEquals(AcceptModel.BID_ACCEPT_SHOWN_FARE_ONLY, OfferAdapters.forPlatform(RidePlatform.INDRIVE).acceptModel)
        for (p in listOf(RidePlatform.NAMMAYATRI, RidePlatform.INDRIVE)) {
            assertTrue(OfferAdapters.isCaptureOnly(p))
            assertFalse(p in OfferAdapters.actionable)
            assertFalse(PlatformInteractionPolicy.autoSupported(p, complianceAuthorized = true))
            val adapter = OfferAdapters.forPlatform(p)
            val text = "Ride request ₹180 Pickup 0.9 km Accept"
            assertFalse(adapter.detectOffer(text, listOf(node("Accept")), true))
            assertNull(adapter.parseFare(text, false).farePaise)
            assertNull(adapter.findAcceptNode(listOf(node("Accept"))))
            val evaluation = OfferEvaluator.evaluate(text, p, null, 5_000L, 5.0, false)
            assertTrue(evaluation.eligibility != Eligibility.ELIGIBLE)
            val decision = AutoAcceptPolicy.evaluate(
                eligibility = Eligibility.ELIGIBLE,
                platform = p,
                farePaise = 50_000L,
                pickupDistanceKm = 1.0,
                maxPickupDistanceKm = 5.0,
                decisionEnabled = true,
                duplicate = false,
                offerExpired = false,
                realPlatformActionsAllowed = true,
                hasActionTarget = true,
            )
            assertFalse(decision.autoAcceptDecision)
            assertFalse(decision.realPlatformActionPerformed)
        }
    }

    @Test
    fun captureOnlyAppInForegroundNeverBlocksARideAppAccept() {
        for (pkg in listOf("in.juspay.nammayatripartner", "sinet.startup.inDriver", "com.theporter.android.driverapp")) {
            for (p in OfferAdapters.actionable) {
                assertFalse("$pkg vs $p", DispatchAuthorizationPolicy.foregroundConflicts(pkg, p))
            }
        }
        // Unchanged: another real ride app in the foreground still conflicts.
        assertTrue(DispatchAuthorizationPolicy.foregroundConflicts("com.ubercab.driver", RidePlatform.RAPIDO))
        assertFalse(DispatchAuthorizationPolicy.foregroundConflicts("com.rapido.rider", RidePlatform.RAPIDO))
        assertFalse(DispatchAuthorizationPolicy.foregroundConflicts("com.whatsapp", RidePlatform.RAPIDO))
    }
}
