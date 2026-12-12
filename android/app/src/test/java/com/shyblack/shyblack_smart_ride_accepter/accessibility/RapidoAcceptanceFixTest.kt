package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.PlatformLimits
import com.shyblack.shyblack_smart_ride_accepter.platform.RapidoConfig
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * RAPIDO ACCEPTANCE FIX (2026-12-12). UNIT, synthetic text shaped like the
 * genuine Rapido card seen live (addresses replaced). Nothing here is
 * device evidence and nothing here performs a platform action.
 */
class RapidoAcceptanceFixTest {
    private val card = "Auto Xtra duty\n₹50 + ₹25\n1.4 km\nArea One - Main Rd\n" +
        "0.8 km\nArea Two - Cross St\nAccept"
    private val rapido = RapidoConfig(enabled = true)

    private fun evalRapido(text: String, config: RapidoConfig = rapido): OfferEvaluation {
        val limits = PlatformLimits.forPlatform(RidePlatform.RAPIDO, 4_200L, 2.0, config)
        return OfferEvaluator.evaluate(
            text, RidePlatform.RAPIDO, null, limits.minimumFarePaise, limits.maxPickupDistanceKm, false,
        )
    }

    private fun card(fare: String, pickupKm: String) =
        "Auto Xtra duty\n$fare\n$pickupKm km\nArea One\n0.8 km\nArea Two\nAccept"

    // ---- detection ----

    @Test
    fun genuineRapidoCardIsDetected() {
        assertTrue(FareExtractor.looksLikeOffer(card, RidePlatform.RAPIDO))
    }

    @Test
    fun nonOfferRapidoScreensAreNotOffers() {
        assertFalse(FareExtractor.looksLikeOffer("Go to pickup\nMessage customer\nArrived", RidePlatform.RAPIDO))
        assertFalse(FareExtractor.looksLikeOffer("Earnings today\nRides 4", RidePlatform.RAPIDO))
    }

    // ---- accept button identification ----

    @Test
    fun rapidoAcceptControlIsIdentified() {
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("Accept", null))
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode(null, "Accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("Accept", "Accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelForNode(ActionLabelPolicy.TAMIL_ACCEPT, null))
    }

    @Test
    fun wrongButtonsAreRejected() {
        for (label in listOf("Decline", "Reject", "Skip", "Don't accept", "Close", "Go offline", "Accept later")) {
            assertNull(label, ActionLabelPolicy.labelForNode(label, null))
        }
        // A long sentence mentioning "accept" is not a control.
        assertNull(ActionLabelPolicy.labelForNode("Tap below to accept this ride request now", null))
    }

    @Test
    fun exactlyOneDistinctTargetIsRequired() {
        fun c(bounds: String) = ActionTargetSelector.Candidate("CONFIRM", bounds, bounds)
        assertTrue(ActionTargetSelector.select(listOf(c("72,640,1036,708"))) is ActionTargetSelector.Result.Selected)
        // Same control reported twice (node + copy) is still one target.
        assertTrue(
            ActionTargetSelector.select(listOf(c("72,640,1036,708"), c("72,640,1036,708")))
                is ActionTargetSelector.Result.Selected,
        )
        // Two different Accept controls: ambiguous, nothing is tapped.
        val two = ActionTargetSelector.select(listOf(c("72,640,1036,708"), c("72,1640,1036,1708")))
        assertEquals(ActionTargetSelector.Result.Ambiguous(2), two)
    }

    @Test
    fun missingAccessibilityNodeMeansNoTarget() {
        assertEquals(ActionTargetSelector.Result.None, ActionTargetSelector.select(emptyList<ActionTargetSelector.Candidate<Any>>()))
    }

    // ---- OCR fallback ----

    @Test
    fun ocrFallbackRecognisesTheCardAndLabelOnly() {
        assertTrue(OcrOfferPolicy.isGenuineCandidate(card, RidePlatform.RAPIDO))
        assertEquals("CONFIRM", OcrOfferPolicy.actionLabel(card))
        // OCR is requested only for a production run with a missing target;
        // never in test mode and never for an expired offer.
        assertTrue(OcrAssistPolicy.needsAssist(true, false, true, Eligibility.ELIGIBLE, false, 1.4, false))
        assertFalse(OcrAssistPolicy.needsAssist(true, true, true, Eligibility.ELIGIBLE, false, 1.4, false))
        assertFalse(OcrAssistPolicy.needsAssist(true, false, true, Eligibility.ELIGIBLE, false, 1.4, true))
    }

    // ---- fare and pickup eligibility (Rapido limits: ₹50, 2.0 km) ----

    @Test
    fun rapidoMinimumFareBoundaryIsFiftyRupees() {
        assertEquals(Eligibility.ELIGIBLE, evalRapido(card("₹50", "1.4")).eligibility)
        assertEquals(Eligibility.IGNORED, evalRapido(card("₹49.99", "1.4")).eligibility)
    }

    @Test
    fun rapidoPickupBoundaryIsInclusive() {
        assertEquals(Eligibility.ELIGIBLE, evalRapido(card("₹80", "2.0")).eligibility)
        assertEquals(Eligibility.REJECTED, evalRapido(card("₹80", "2.1")).eligibility)
    }

    @Test
    fun missingPickupDistanceNeverAutoAccepts() {
        val e = evalRapido("₹80\n1.4 km\nArea One\nAccept")
        assertNull(e.pickup.distanceKm)
        val d = AutoAcceptPolicy.evaluate(
            e.eligibility, RidePlatform.RAPIDO, e.reading.farePaise, e.pickup.distanceKm, 2.0,
            decisionEnabled = true, duplicate = false, offerExpired = false,
            realPlatformActionsAllowed = true, hasActionTarget = true,
        )
        assertFalse(d.autoAcceptDecision)
        assertFalse(d.realPlatformActionPerformed)
    }

    @Test
    fun invalidOrAmbiguousFareIsRejected() {
        assertNull(evalRapido("₹50\n₹75\n1.4 km\n0.8 km\nAccept").reading.farePaise)
        // R2 regression: "₹" without digits must not borrow the pickup distance.
        assertEquals(Eligibility.REJECTED, evalRapido(card("₹", "1.4")).eligibility)
    }

    @Test
    fun distanceOnTheNextLineIsNeverReadAsARapidoFare() {
        // R2: "₹" with its digits missing, then the pickup row.
        val broken = "Auto Xtra duty\n₹\n1.4 km\nArea One\n0.8 km\nArea Two\nAccept"
        assertNull(FareExtractor.extract(broken, RidePlatform.RAPIDO, false).farePaise)
        assertEquals(Eligibility.REJECTED, evalRapido(broken).eligibility)
        assertNull(FareExtractor.extract("₹\n2 min away\nAccept", RidePlatform.RAPIDO, true).farePaise)
        // A genuine fare split across nodes still reads.
        assertEquals(5_000L, FareExtractor.extract("₹\n50\n1.4 km\n0.8 km\nAccept", RidePlatform.RAPIDO, false).farePaise)
        // Same line, no break: unchanged.
        assertEquals(5_000L, FareExtractor.extract("₹50\n1.4 km\nAccept", RidePlatform.RAPIDO, false).farePaise)
        // Ola (shared extractor) keeps its previous behaviour.
        assertEquals(140L, FareExtractor.extract(broken, RidePlatform.OLA, false).farePaise)
    }

    // ---- duplicate and stale ----

    @Test
    fun repeatedRapidoFramesAreDuplicates() {
        val entry = OfferDedupePolicy.Entry("rapido", "fp", 1_000L, dedupeKey = "k1:abc", pickupKm = 1.4)
        assertTrue(OfferDedupePolicy.isDuplicate("rapido", "fp2", "k1:abc", 5_000L, sequenceOf(entry), pickupKm = 1.5))
        // Same fare but a clearly different pickup is a different offer.
        assertFalse(OfferDedupePolicy.isDuplicate("rapido", "fp2", "k1:abc", 5_000L, sequenceOf(entry), pickupKm = 2.4))
    }

    @Test
    fun staleOffersAndTargetsAreRejected() {
        assertTrue(FareExtractor.hasExpiredSignal("Offer expired\n₹80\nAccept"))
        assertTrue(DispatchFreshnessPolicy.fresh(confirmedAt = 1_000L, now = 1_050L))
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt = 1_000L, now = 1_200L))
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt = null, now = 1_000L))
    }

    @Test
    fun rapidoExitFrameOfARecentOfferIsNotANewOffer() {
        val seen = OfferDedupePolicy.Entry("rapido", "fp", 10_000L, dedupeKey = "k1:abc", pickupKm = 1.1)
        fun exit(fare: Long?, km: Double?, now: Long, p: RidePlatform = RidePlatform.RAPIDO) =
            RapidoExitFramePolicy.isExitFrame(p, fare, km, now, sequenceOf(seen))
        assertTrue(exit(null, 1.1, 12_000L))
        assertTrue(exit(null, 1.3, 12_000L)) // within the 0.3 km tolerance
        assertFalse(exit(5_000L, 1.1, 12_000L)) // a readable fare is never skipped
        assertFalse(exit(null, 2.0, 12_000L)) // different pickup
        assertFalse(exit(null, 1.1, 10_000L + RapidoExitFramePolicy.WINDOW_MS + 1)) // too late
        assertFalse(exit(null, null, 12_000L)) // nothing to match on
        assertFalse(exit(null, 1.1, 12_000L, RidePlatform.OLA)) // Rapido only
        val fareless = seen.copy(dedupeKey = "")
        assertFalse(RapidoExitFramePolicy.isExitFrame(RidePlatform.RAPIDO, null, 1.1, 12_000L, sequenceOf(fareless)))
    }

    // ---- configuration isolation ----

    @Test
    fun rapidoDefaultsMatchTheOwnerDecision() {
        val d = RapidoConfig(enabled = true)
        assertEquals(5_000L, d.minimumFarePaise)
        assertEquals(2.0, d.maxPickupDistanceKm, 0.0)
        assertFalse(d.autoAcceptEnabled)
        assertTrue(d.duplicateProtection)
        assertTrue(d.acceptanceConfirmationRequired)
    }

    @Test
    fun invalidStoredRapidoValuesFallBackToDefaults() {
        val c = RapidoConfig.fromStored(true, false, minimumFarePaise = 0L, maxPickupDistanceKm = Double.NaN)
        assertEquals(RapidoConfig.DEFAULT_MINIMUM_FARE_PAISE, c.minimumFarePaise)
        assertEquals(RapidoConfig.DEFAULT_MAX_PICKUP_KM, c.maxPickupDistanceKm, 0.0)
        val stored = RapidoConfig.fromStored(true, false, 7_500L, 3.5)
        assertEquals(7_500L, stored.minimumFarePaise)
        assertEquals(3.5, stored.maxPickupDistanceKm, 0.0)
    }

    @Test
    fun rapidoLimitsNeverReachUberOrOla() {
        val custom = RapidoConfig(enabled = true, autoAcceptEnabled = true, minimumFarePaise = 9_900L, maxPickupDistanceKm = 0.5)
        for (p in listOf(RidePlatform.UBER, RidePlatform.OLA)) {
            assertEquals(PlatformLimits.Limits(4_200L, 2.0), PlatformLimits.forPlatform(p, 4_200L, 2.0, custom))
            assertTrue(PlatformLimits.productionFlag(p, true, RapidoConfig(enabled = false)))
            assertFalse(PlatformLimits.productionFlag(p, false, custom))
        }
        assertEquals(PlatformLimits.Limits(9_900L, 0.5), PlatformLimits.forPlatform(RidePlatform.RAPIDO, 4_200L, 2.0, custom))
    }

    @Test
    fun rapidoNeedsItsOwnOptInAndToBeEnabled() {
        assertFalse(PlatformLimits.productionFlag(RidePlatform.RAPIDO, true, rapido))
        assertFalse(PlatformLimits.productionFlag(RidePlatform.RAPIDO, true, RapidoConfig(enabled = false, autoAcceptEnabled = true)))
        assertFalse(PlatformLimits.productionFlag(RidePlatform.RAPIDO, false, rapido.copy(autoAcceptEnabled = true)))
        assertTrue(PlatformLimits.productionFlag(RidePlatform.RAPIDO, true, rapido.copy(autoAcceptEnabled = true)))
    }

    // ---- unauthorized dispatch ----

    @Test
    fun everyRapidoOptInStillCannotDispatchWithoutPlatformAuthorization() {
        assertFalse(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        val flag = PlatformLimits.productionFlag(RidePlatform.RAPIDO, true, rapido.copy(autoAcceptEnabled = true))
        assertFalse(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.RAPIDO, flag))
        assertFalse(AutoAcceptPolicy.realActionsAuthorized(testMode = false, testRealActionsAllowed = false, productionEnabled = flag))
        assertFalse(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true, secureAppActive = false, upiProtectionActive = false,
                testMode = false, testRealActionsAllowed = false, productionEnabled = flag,
            ),
        )
        val forced = AutoAcceptPolicy.evaluate(
            Eligibility.ELIGIBLE, RidePlatform.RAPIDO, 8_000L, 1.4, 2.0,
            decisionEnabled = true, duplicate = false, offerExpired = false,
            realPlatformActionsAllowed = true, hasActionTarget = true,
        )
        val outcome = AcceptancePipeline.dispatchOutcome(forced, hasActionTarget = true)!!
        assertFalse(outcome.realDispatch)
        assertEquals("simulated_not_executed:${ComplianceGate.BLOCKED_REASON}", outcome.reason)
    }

    // ---- independent acceptance confirmation ----

    @Test
    fun onlyRapidosInOrderScreenConfirms() {
        val inOrder = "Go to pickup\nCustomer Verified Location\nMessage customer"
        assertTrue(AcceptanceConfirmationPolicy.isConfirmedFor(RidePlatform.RAPIDO, inOrder))
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(inOrder), "Accept"),
        )
        // The offer card itself, or a missed order, is never a confirmation.
        assertFalse(AcceptanceConfirmationPolicy.isConfirmedFor(RidePlatform.RAPIDO, card))
        val missed = "You missed the order\nSorry, this order was accepted by another captain"
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.FAILED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, listOf(missed), "Accept"),
        )
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.RAPIDO, emptyList(), "Accept"),
        )
    }
}
