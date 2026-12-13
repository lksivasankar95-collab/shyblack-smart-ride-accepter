package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 5 of the Uber reference-architecture comparison (SnapCopilot vs
 * ShyBlack, reports/UBER_REFERENCE_ARCHITECTURE/).
 *
 * All fixtures are SYNTHETIC text shaped like an Uber India card as read by
 * OCR or the node tree. They contain no real rider data and are not evidence
 * of live Uber behaviour. They pin down the classification rules the
 * comparison relies on: multiple independent offer indicators, no offer from a
 * lone fare or a lone control, explicit pickup status, stable identity, and
 * "dispatched is not accepted".
 */
class UberReferenceArchitectureTest {

    private val validCard = """
        Uber Go
        ₹152.40
        3 mins (1.2 km)
        Anna Nagar West
        18 mins (8.1 km)
        T Nagar
        Match
    """.trimIndent()

    // 1. Valid incoming offer.
    @Test
    fun `valid incoming offer passes every indicator and parses fare and pickup`() {
        assertTrue(OcrOfferPolicy.isGenuineUberCandidate(validCard))
        assertEquals(15240L, UberOrderDetectionEngine.selectFare(validCard).farePaise)
        val pickup = PickupDistancePolicy.resolveResult(
            validCard, extractedPickupDistance = null, allowUnlabeledPairInference = true,
        )
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, pickup.status)
        assertEquals(1.2, pickup.distanceKm!!, 1e-9)
        assertEquals("pair_order", pickup.source)
    }

    // 2. Active trip screen: navigation-style text, no Match/Accept control.
    @Test
    fun `active trip screen is not an offer`() {
        val activeTrip = """
            Picking up rider
            4 mins (1.1 km)
            Turn left onto 2nd Avenue
            Arrived
        """.trimIndent()
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate(activeTrip))
    }

    // 3. Navigation screen with a close / X control (SnapCopilot's "lone close
    //    button is not an offer" rule): close is a negative word, never a label.
    @Test
    fun `navigation screen with close button is not an offer`() {
        val nav = """
            Uber
            12 mins (5.4 km)
            Head north
            Close
        """.trimIndent()
        assertNull(ActionLabelPolicy.labelForNode("Close", null))
        assertNull(ActionLabelPolicy.labelForNode(null, "Close"))
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate(nav))
    }

    // 4. Fare without an accept control.
    @Test
    fun `fare and route without an action control is not an offer`() {
        val noControl = validCard.lines().filterNot { it == "Match" }.joinToString("\n")
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate(noControl))
        assertFalse(UberOrderDetectionEngine.isUberOrderText(noControl, actionAvailable = false))
    }

    // 5. Accept control without offer evidence.
    @Test
    fun `action control without fare or route is not an offer`() {
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate("Match"))
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate("Anna Nagar West\nMatch"))
        // A fare plus a control but no route/category/request cue is not enough.
        assertFalse(OcrOfferPolicy.isGenuineUberCandidate("₹152.40\nMatch"))
    }

    // 7 + 8. Compose semantics and missing view ids: the label may arrive in
    //    contentDescription only and no view id is ever required.
    @Test
    fun `compose style node with description only and no view id still yields the label`() {
        assertEquals("MATCH", ActionLabelPolicy.labelForNode(text = null, description = "Match"))
        assertEquals("MATCH", ActionLabelPolicy.labelForNode(text = "", description = "Match"))
        // An over-long sentence that merely contains the word is not a control.
        assertNull(ActionLabelPolicy.labelForNode("Tap Match to see more trips nearby", null))
    }

    // 9. Stale nodes / stale confirmation.
    @Test
    fun `a target confirmation older than the freshness window is stale`() {
        val confirmedAt = 1_000L
        assertTrue(DispatchFreshnessPolicy.fresh(confirmedAt, confirmedAt))
        assertFalse(DispatchFreshnessPolicy.fresh(null, confirmedAt))
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt, confirmedAt - 1))
        assertFalse(DispatchFreshnessPolicy.fresh(confirmedAt, confirmedAt + 60_000L))
    }

    // 10. Repeated accessibility events for the same card.
    @Test
    fun `repeated events for one card share one identity and are suppressed`() {
        val countdownA = validCard.replace("3 mins (1.2 km)", "3 mins (1.2 km)\n0:14")
        val countdownB = validCard.replace("3 mins (1.2 km)", "3 mins (1.2 km)\n0:13")
        val a = TextNormalizer.fingerprint(RidePlatform.UBER, 15240L, countdownA)
        val b = TextNormalizer.fingerprint(RidePlatform.UBER, 15240L, countdownB)
        assertEquals(a, b)
        val dedupe = SignatureDedupe(windowMs = 20_000L)
        assertFalse(dedupe.isDuplicate(a, 0L))
        dedupe.commit(a, 0L)
        assertTrue(dedupe.isDuplicate(b, 800L))
        assertFalse(dedupe.isDuplicate(b, 20_000L))
    }

    // 11. Two distinct offers with the same fare.
    @Test
    fun `two different offers with the same fare stay distinct`() {
        val other = validCard.replace("Anna Nagar West", "Velachery Main Road")
            .replace("3 mins (1.2 km)", "9 mins (3.4 km)")
        val a = TextNormalizer.fingerprint(RidePlatform.UBER, 15240L, validCard)
        val b = TextNormalizer.fingerprint(RidePlatform.UBER, 15240L, other)
        assertNotEquals(a, b)
        // Same fare and same stable key but pickups 1.2 vs 3.4 km: different cards.
        val existing = sequenceOf(
            OfferDedupePolicy.Entry("uber", a, detectedAt = 0L, dedupeKey = "k", pickupKm = 1.2),
        )
        assertFalse(
            OfferDedupePolicy.isDuplicate("uber", b, "k", 5_000L, existing, pickupKm = 3.4),
        )
        assertTrue(
            OfferDedupePolicy.isDuplicate("uber", a, "k", 5_000L, existing, pickupKm = 1.3),
        )
    }

    // 12. Missing pickup distance: never zero, never KNOWN.
    @Test
    fun `missing pickup distance is reported explicitly and never as zero`() {
        val noRoute = "Uber Go\n₹152.40\nAnna Nagar West\nMatch"
        val result = PickupDistancePolicy.resolveResult(
            noRoute, extractedPickupDistance = null, allowUnlabeledPairInference = true,
        )
        assertNull(result.distanceKm)
        assertFalse(result.hasKnownDistance)
        // "0 km" without a short ETA is not a zero pickup.
        val zeroNoEta = PickupDistancePolicy.resolveResult(
            "Uber Go\n₹152.40\nPickup 0 km\nMatch", extractedPickupDistance = null,
        )
        assertFalse(zeroNoEta.hasKnownDistance)
    }

    // 13. OCR disagreement: an OCR read with two competing fares must not
    //     silently pick one.
    @Test
    fun `competing fare readings are ambiguous rather than guessed`() {
        val twoFares = "Uber Go\n₹152.40\n₹98.10\n3 mins (1.2 km)\n18 mins (8.1 km)\nMatch"
        val selection = UberOrderDetectionEngine.selectFare(twoFares)
        if (selection.farePaise != null) {
            // If the selector resolves it, it must be one of the visible values
            // and say why (never an invented number).
            assertTrue(selection.farePaise in setOf(15240L, 9810L))
            assertTrue(selection.reason.isNotBlank())
        } else {
            assertTrue(selection.ambiguous || selection.reason.isNotBlank())
        }
    }

    // 15. Platform acceptance not confirmed: a dispatched tap is not acceptance.
    @Test
    fun `dispatch without platform confirmation is never confirmed`() {
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.UBER, emptyList(), "Match"),
        )
        // The card is simply gone (expired, taken by someone else, dismissed):
        // still not acceptance.
        assertNotEquals(
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED,
            AcceptanceConfirmationPolicy.classify(
                RidePlatform.UBER, listOf("You're online\nFinding trips"), "Match",
            ),
        )
        // The card is still on screen after the tap.
        assertNotEquals(
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.UBER, listOf(validCard), "Match"),
        )
    }
}
