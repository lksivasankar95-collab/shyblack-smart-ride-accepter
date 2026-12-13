package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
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
    /** Configured limits ₹50 / 2.0 km, passed explicitly (single source). */
    private fun evalRapido(text: String, minimumPaise: Long = 5_000L, maxKm: Double = 2.0): OfferEvaluation =
        OfferEvaluator.evaluate(text, RidePlatform.RAPIDO, null, minimumPaise, maxKm, false)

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

    // ---- fare and pickup eligibility (configured ₹50, 2.0 km) ----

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
        // F1 (owner request 2026-12-13): a frame with neither fare nor pickup
        // seconds after a fare-bearing card is that card's closing frame...
        assertTrue(exit(null, null, 12_000L))
        // ...but only within the short no-pickup window.
        assertFalse(exit(null, null, 10_000L + RapidoExitFramePolicy.NO_PICKUP_WINDOW_MS + 1))
        assertFalse(exit(null, 1.1, 12_000L, RidePlatform.OLA)) // Rapido only
        val fareless = seen.copy(dedupeKey = "")
        assertFalse(RapidoExitFramePolicy.isExitFrame(RidePlatform.RAPIDO, null, 1.1, 12_000L, sequenceOf(fareless)))
    }

    // ---- unauthorized dispatch ----

    @Test
    fun originalFlagOnDispatchesRapidoInTheShippedBuildButNeverWithGateOff() {
        // Gate re-enabled 2026-12-13 (owner instruction).
        assertTrue(ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED)
        val flag = true // the original automatic_acceptance_enabled switched ON
        assertTrue(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.RAPIDO, flag))
        assertTrue(AutoAcceptPolicy.realActionsAuthorized(testMode = false, testRealActionsAllowed = false, productionEnabled = flag))
        assertTrue(
            DispatchAuthorizationPolicy.isAuthorized(
                monitoringActive = true, secureAppActive = false, upiProtectionActive = false,
                testMode = false, testRealActionsAllowed = false, productionEnabled = flag, entitlementValid = true,
            ),
        )
        // Switch OFF: nothing is dispatched.
        assertFalse(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.RAPIDO, false))
        // Gate OFF: the forced decision is only simulated.
        assertFalse(PlatformInteractionPolicy.productionEnabledFor(RidePlatform.RAPIDO, flag, complianceAuthorized = false))
        val forced = AutoAcceptPolicy.evaluate(
            Eligibility.ELIGIBLE, RidePlatform.RAPIDO, 8_000L, 1.4, 2.0,
            decisionEnabled = true, duplicate = false, offerExpired = false,
            realPlatformActionsAllowed = true, hasActionTarget = true,
        )
        val outcome = AcceptancePipeline.dispatchOutcome(forced, hasActionTarget = true, complianceAuthorized = false)!!
        assertFalse(outcome.realDispatch)
        assertEquals("simulated_not_executed:${ComplianceGate.BLOCKED_REASON}", outcome.reason)
        assertTrue(AcceptancePipeline.dispatchOutcome(forced, hasActionTarget = true)!!.realDispatch)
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
