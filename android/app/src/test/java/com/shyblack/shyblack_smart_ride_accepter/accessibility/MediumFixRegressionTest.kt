package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.database.OfferIdentity
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** M2, M3, M4, M5 and M7 regression datasets (UNIT). */
class MediumFixRegressionTest {
    // ---- M2: fare false positives ----

    @Test
    fun `street number after a literal 7 is not a fare`() {
        val reading = FareExtractor.extract(
            "New ride request\nPickup 7 100 Feet Road, Indiranagar\nAccept",
            RidePlatform.RAPIDO,
        )
        assertNull(reading.fare)
    }

    @Test
    fun `spaced seven before a duration or distance is not a fare`() {
        assertNull(FareExtractor.extract("Ride request\nArriving 7 12 min\nAccept", RidePlatform.OLA).fare)
        assertNull(FareExtractor.extract("Ride request\nPickup 7 25 km away\nAccept", RidePlatform.OLA).fare)
    }

    @Test
    fun `spaced misread needs supporting context`() {
        // Amount alone on its line: accepted (OCR of "₹ 85").
        assertEquals(
            8_500L,
            FareExtractor.extract("Ride request\n7 85\nAccept ride", RidePlatform.RAPIDO).farePaise,
        )
        // Fare label on the previous line: accepted.
        assertEquals(
            9_000L,
            FareExtractor.extract("Ride request\nTotal fare\n7 90 cash\nAccept", RidePlatform.RAPIDO).farePaise,
        )
        // Plain prose with no fare context: rejected.
        assertNull(
            FareExtractor.extract("Ride request\nGate 7 45 near tower\nAccept", RidePlatform.RAPIDO).fare,
        )
    }

    @Test
    fun `accessibility text never applies misread recovery`() {
        val reading = FareExtractor.extract(
            "New ride request. Total fare 7 58. Accept ride.",
            RidePlatform.RAPIDO,
            allowMisreadRecovery = false,
        )
        assertNull(reading.fare)
        // Uber: with recovery off, a glued "761.91" is read literally (the
        // accessibility string is authoritative) instead of being rewritten
        // to 61.91 by the OCR-only correction.
        val text = "uber\nBike | 0% Tax\n761.91\n15.48/km est.\nPickup: 11 min (2.1 km)\n" +
            "Drop: 9 mins (4.0 km)\nMatch"
        assertEquals(6_191L, UberOrderDetectionEngine.toFareReading(text).farePaise)
        assertNotEquals(
            6_191L,
            UberOrderDetectionEngine.toFareReading(text, allowMisreadRecovery = false).farePaise,
        )
    }

    @Test
    fun `uber fare sharing a line with a duration is still read`() {
        val reading = UberOrderDetectionEngine.toFareReading(
            "Uber\nSaver\n₹145.20 · 7 min away\n3 min (0.9 km)\n18 min (8.1 km)\nMatch",
        )
        assertEquals(14_520L, reading.farePaise)
    }

    @Test
    fun `minimum fare label still excludes an amount`() {
        val reading = UberOrderDetectionEngine.toFareReading(
            "Uber\nSaver\nMinimum fare ₹50.00\n₹132.40\n3 min (0.9 km)\nMatch",
        )
        assertEquals(13_240L, reading.farePaise)
    }

    @Test
    fun `loose decimal followed by a unit is never a fare`() {
        val reading = UberOrderDetectionEngine.toFareReading(
            "Uber\nBike\n12.40 km\n18.25 min\nPickup: 3 min (0.9 km)\nMatch",
        )
        assertNull(reading.farePaise)
    }

    // ---- M3: action target selection ----

    @Test
    fun `negative or cancel labels are never accept controls`() {
        assertNull(ActionLabelPolicy.labelFor("Confirm cancel"))
        assertNull(ActionLabelPolicy.labelFor("Cancel"))
        assertNull(ActionLabelPolicy.labelFor("Don't accept"))
        assertNull(ActionLabelPolicy.labelFor("Do not accept"))
        assertNull(ActionLabelPolicy.labelFor("Decline match"))
        assertNull(ActionLabelPolicy.labelFor("Go offline"))
        assertNull(ActionLabelPolicy.labelFor("Accept later"))
        assertNull(ActionLabelPolicy.labelFor("Match history"))
    }

    @Test
    fun `allowlisted accept labels are recognised`() {
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("ACCEPT RIDE"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Tap to accept"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Confirm"))
        assertEquals("MATCH", ActionLabelPolicy.labelFor("Match"))
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor(ActionLabelPolicy.TAMIL_ACCEPT))
    }

    @Test
    fun `several distinct candidates are ambiguous`() {
        val one = ActionTargetSelector.Candidate("CONFIRM", "0,2000,1080,2200", "a")
        val sameBounds = ActionTargetSelector.Candidate("CONFIRM", "0,2000,1080,2200", "b")
        val other = ActionTargetSelector.Candidate("CONFIRM", "0,400,1080,600", "c")
        assertEquals(ActionTargetSelector.Result.None, ActionTargetSelector.select(emptyList<ActionTargetSelector.Candidate<String>>()))
        val selected = ActionTargetSelector.select(listOf(one, sameBounds))
        assertTrue(selected is ActionTargetSelector.Result.Selected)
        assertEquals("a", (selected as ActionTargetSelector.Result.Selected).candidate.handle)
        assertEquals(ActionTargetSelector.Result.Ambiguous(2), ActionTargetSelector.select(listOf(one, other)))
    }

    // ---- M4: post-action verification ----

    @Test
    fun `generic call or message controls do not confirm`() {
        assertFalse(AcceptanceConfirmationPolicy.isConfirmed("Call support\nMessage centre"))
        assertFalse(AcceptanceConfirmationPolicy.isConfirmed("Call rider"))
        assertFalse(AcceptanceConfirmationPolicy.isConfirmedFor(RidePlatform.RAPIDO, "OTP"))
    }

    @Test
    fun `classification uses only the offer platform texts`() {
        val action = "MATCH"
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.UBER, emptyList(), action),
        )
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.CONFIRMED,
            AcceptanceConfirmationPolicy.classify(
                RidePlatform.UBER,
                listOf("Picking up Ravi\nNavigate to pickup"),
                action,
            ),
        )
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.STILL_OFFERING,
            AcceptanceConfirmationPolicy.classify(
                RidePlatform.UBER,
                listOf("Trip request\nBike\n₹120\nMatch"),
                action,
            ),
        )
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.FAILED,
            AcceptanceConfirmationPolicy.classify(
                RidePlatform.UBER,
                listOf("This request was accepted by another driver"),
                action,
            ),
        )
        assertEquals(
            AcceptanceConfirmationPolicy.Outcome.UNVERIFIED,
            AcceptanceConfirmationPolicy.classify(RidePlatform.UBER, listOf("Earnings\nToday"), action),
        )
    }

    @Test
    fun `platform specific confirmation needs two independent phrases`() {
        assertTrue(
            AcceptanceConfirmationPolicy.isConfirmedFor(
                RidePlatform.RAPIDO,
                "Reached pickup\nStart ride",
            ),
        )
        assertTrue(
            AcceptanceConfirmationPolicy.isConfirmedFor(RidePlatform.OLA, "Arrived\nEnter OTP"),
        )
    }

    // ---- M5: pickup distance ----

    @Test
    fun `trip request header is not a drop label`() {
        val result = PickupDistancePolicy.resolveResult(
            "Trip request\nPickup 1.2 km\nDrop 8.0 km\nAccept",
            null,
        )
        assertEquals(1.2, result.distanceKm ?: 0.0, 0.001)
    }

    @Test
    fun `words containing drop or trip are not route labels`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nDropbox Tower\n3 min (0.6 km)\n20 min (9.0 km)\nMatch",
            null,
            allowUnlabeledPairInference = true,
        )
        assertEquals(0.6, result.distanceKm ?: 0.0, 0.001)
    }

    @Test
    fun `a single unlabelled distance is unknown not pickup`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nSaver\n₹162.17\n18 min (8.1 km)\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertNull(result.distanceKm)
        assertFalse(result.status == PickupDistanceStatus.KNOWN_DISTANCE)
    }

    @Test
    fun `unlabelled row after the drop row is not pickup`() {
        val result = PickupDistancePolicy.resolveResult(
            "Uber\nDrop 18 min (8.1 km)\n3 min (0.4 km)\nMATCH",
            null,
            allowUnlabeledPairInference = true,
        )
        assertNull(result.distanceKm)
    }

    // ---- M7: duplicate versus legitimate repeat ----

    @Test
    fun `offer still visible stays a duplicate`() {
        val entry = OfferDedupePolicy.Entry(
            platform = "uber",
            fingerprint = "f",
            detectedAt = 0L,
            dedupeKey = "k",
            lastSeenAt = 100_000L,
        )
        assertTrue(
            OfferDedupePolicy.isDuplicate(
                "uber", "f", "k", 120_000L, sequenceOf(entry), OfferDedupePolicy.REAPPEAR_GAP_MS,
            ),
        )
    }

    @Test
    fun `identical offer that reappears after the gap is new`() {
        val entry = OfferDedupePolicy.Entry("uber", "f", 0L, "k", lastSeenAt = 5_000L)
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                "uber", "f", "k", 40_000L, sequenceOf(entry), OfferDedupePolicy.REAPPEAR_GAP_MS,
            ),
        )
    }

    @Test
    fun `changed route is a different offer`() {
        val a = OfferIdentity.digest(
            OfferIdentity.create("uber", 12_000L, "bike", "cash", "MG Road", "Airport", null, "MATCH", null),
        )
        val b = OfferIdentity.digest(
            OfferIdentity.create("uber", 12_000L, "bike", "cash", "MG Road", "Whitefield", null, "MATCH", null),
        )
        assertNotEquals(a, b)
        val entry = OfferDedupePolicy.Entry("uber", "f", 0L, a)
        assertFalse(OfferDedupePolicy.isDuplicate("uber", "f", b, 1_000L, sequenceOf(entry)))
    }

    @Test
    fun `identity digest is stable and hides addresses`() {
        val raw = OfferIdentity.create("uber", 12_000L, "bike", "cash", "12 MG Road", "Airport", null, "MATCH", null)
        val digest = OfferIdentity.digest(raw)
        assertEquals(digest, OfferIdentity.digest(raw))
        assertFalse(digest.contains("mg road", ignoreCase = true))
        assertTrue(digest.startsWith("k1:"))
        assertEquals("", OfferIdentity.digest(""))
    }
}
