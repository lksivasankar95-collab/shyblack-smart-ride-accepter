package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.database.OfferIdentity
import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * OLA CARD FIX (2026-12-15). UNIT, synthetic text shaped exactly like the real
 * Ola overlay card (addresses replaced, no rider data). Nothing here is device
 * evidence and nothing here performs a platform action.
 *
 * Before the fix this card was REJECTED with fare "—" and 15% confidence: the
 * "/km" of "₹31/km" penalised the neighbouring ₹149 too.
 */
class OlaCardFixTest {
    private val pickupAddress = "12 Example Street, Area One"
    private val dropAddressTamil = "அண்ணா நகர் மேற்கு, சென்னை"

    private fun card(
        amounts: String = "₹149 | ₹31/km",
        pickupRow: String = "0 km · 1 mins",
        countdown: Int = 6,
    ) = "OLA\nAuto • Cash\n$amounts\n$pickupRow\n$pickupAddress\n" +
        "4.8 km · 13 mins\n$dropAddressTamil\nACCEPT IN $countdown\nView"

    /** The same amounts split over nodes ("\n|\n" between them). */
    private val splitAmounts = "₹149\n|\n₹31/km"

    private fun eval(
        text: String,
        platform: RidePlatform = RidePlatform.OLA,
        minimumPaise: Long = 3_000L,
        maxKm: Double = 3.0,
    ): OfferEvaluation = OfferEvaluator.evaluate(text, platform, null, minimumPaise, maxKm, false)

    // ---- 1. fare ----------------------------------------------------------

    @Test
    fun fareIs149WithGoodConfidenceOnTheRealCard() {
        for (text in listOf(card(), card(amounts = splitAmounts))) {
            val reading = FareExtractor.extract(text, RidePlatform.OLA, allowMisreadRecovery = false)
            assertEquals(text, 14_900L, reading.farePaise)
            assertTrue("confidence ${reading.confidence}", reading.confidence >= 0.7)
            assertFalse(reading.ambiguous)
        }
    }

    @Test
    fun theRateIsNeverChosenAsTheFare() {
        for (text in listOf(card(), card(amounts = splitAmounts), card(amounts = "₹31/km | ₹149"))) {
            val reading = FareExtractor.extract(text, RidePlatform.OLA)
            assertNotEquals(3_100L, reading.farePaise)
            assertEquals(14_900L, reading.farePaise)
        }
    }

    @Test
    fun rateAloneIsNotAFare() {
        assertNull(FareExtractor.extract("OLA\n₹31/km\nACCEPT IN 6", RidePlatform.OLA).fare)
        assertNull(FareExtractor.extract("OLA\n₹31 / km\nACCEPT IN 6", RidePlatform.OLA).fare)
        assertNull(FareExtractor.extract("OLA\n₹31 per km\nACCEPT IN 6", RidePlatform.OLA).fare)
        assertNull(FareExtractor.extract("OLA\n₹31/kms\nACCEPT IN 6", RidePlatform.OLA).fare)
    }

    @Test
    fun otherNegativeKeywordsStillApplyOnOla() {
        // Only the rate keywords changed; "cashback" next to an amount still penalises it.
        assertNull(FareExtractor.extract("OLA\n₹40 cashback\nACCEPT IN 6", RidePlatform.OLA).fare)
    }

    // ---- 2. pickup --------------------------------------------------------

    @Test
    fun pickupIsZeroKnownAndDropIsNeverUsed() {
        for (text in listOf(card(), card(amounts = splitAmounts))) {
            val pickup = eval(text).pickup
            assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, pickup.status)
            assertEquals(0.0, pickup.distanceKm!!, 0.0)
            assertNotEquals(4.8, pickup.distanceKm!!, 0.001)
        }
    }

    @Test
    fun nonZeroPickupRowIsUsedAndDropIgnored() {
        val pickup = eval(card(pickupRow = "1.2 km · 4 mins")).pickup
        assertEquals(PickupDistanceStatus.KNOWN_DISTANCE, pickup.status)
        assertEquals(1.2, pickup.distanceKm!!, 0.001)
        assertEquals("pair_order", pickup.source)
    }

    @Test
    fun pickupOverTheLimitIsRejected() {
        val e = eval(card(pickupRow = "3.5 km · 9 mins"), maxKm = 3.0)
        assertEquals(3.5, e.pickup.distanceKm!!, 0.001)
        assertTrue(e.pickupExceeds)
        assertEquals(Eligibility.REJECTED, e.eligibility)
    }

    @Test
    fun zeroWithoutAShortEtaStaysUnknown() {
        // Fail closed: a zero with a long ETA, or with no ETA, is not trusted.
        assertNotEquals(PickupDistanceStatus.KNOWN_DISTANCE, eval(card(pickupRow = "0 km · 9 mins")).pickup.status)
        assertNotEquals(PickupDistanceStatus.KNOWN_DISTANCE, eval(card(pickupRow = "0 km")).pickup.status)
        assertNull(eval(card(pickupRow = "0 km")).pickup.distanceKm)
    }

    @Test
    fun zeroPickupIsAvailableToAutoAccept() {
        val e = eval(card())
        val decision = AutoAcceptPolicy.evaluate(
            eligibility = e.eligibility,
            platform = RidePlatform.OLA,
            farePaise = e.reading.farePaise,
            pickupDistanceKm = e.pickup.distanceKm,
            maxPickupDistanceKm = 3.0,
            decisionEnabled = true,
            duplicate = false,
            offerExpired = false,
            realPlatformActionsAllowed = false,
            hasActionTarget = true,
        )
        assertTrue(decision.pickupDistanceAvailable)
        assertTrue(decision.pickupWithinLimit)
        assertTrue(decision.autoAcceptDecision)
    }

    // ---- 3. accept label --------------------------------------------------

    @Test
    fun countdownAcceptLabelIsRecognised() {
        for (n in listOf(1, 6, 10, 15)) {
            assertEquals("CONFIRM", ActionLabelPolicy.labelFor("ACCEPT IN $n"))
            assertEquals("CONFIRM", ActionLabelPolicy.labelForNode("ACCEPT IN $n", null))
        }
        assertEquals("CONFIRM", ActionLabelPolicy.labelFor("Accept in 6s"))
        assertNotNull(ActionLabelPolicy.labelInText(card()))
    }

    @Test
    fun countdownLabelDoesNotWeakenNegativeOrLooseMatching() {
        assertNull(ActionLabelPolicy.labelFor("Don't accept in 6"))
        assertNull(ActionLabelPolicy.labelFor("Decline in 6"))
        assertNull(ActionLabelPolicy.labelFor("Accept in"))
        assertNull(ActionLabelPolicy.labelFor("Accept in 123"))
        assertNull(ActionLabelPolicy.labelFor("Accept in six minutes"))
        assertNull(ActionLabelPolicy.labelFor("View"))
    }

    // ---- full evaluation ----------------------------------------------------

    @Test
    fun realCardIsEligibleWithMinimumFare30() {
        for (text in listOf(card(), card(amounts = splitAmounts))) {
            assertTrue(FareExtractor.looksLikeOffer(text, RidePlatform.OLA))
            val e = eval(text, minimumPaise = 3_000L, maxKm = 3.0)
            assertEquals(Eligibility.ELIGIBLE, e.eligibility)
            assertEquals(14_900L, e.reading.farePaise)
            assertFalse(e.offerExpired)
            assertFalse(e.pickupExceeds)
        }
    }

    @Test
    fun labMapAgreesWithProduction() {
        val lab = OfferEvaluator.evaluateText(card(), RidePlatform.OLA, 3_000L, 3.0, false)
        assertEquals("eligible", lab["eligibility"])
        assertEquals(14_900L, lab["farePaise"])
        assertEquals(0.0, lab["pickupDistanceKm"])
        assertEquals("KNOWN_DISTANCE", lab["pickupStatus"])
    }

    // ---- 4. dedupe ------------------------------------------------------------

    @Test
    fun fiveRepeatedEventsOfOneCardGiveOneEntry() {
        val entries = mutableListOf<OfferDedupePolicy.Entry>()
        var newOffers = 0
        val keys = mutableSetOf<String>()
        val start = 1_000_000L
        // The countdown ticks 6 → 2 while the same card stays on screen.
        for ((i, n) in (6 downTo 2).withIndex()) {
            val text = card(countdown = n)
            val e = eval(text)
            val label = ActionLabelPolicy.labelForNode("ACCEPT IN $n", null)
            val key = OfferIdentity.forDetection(RidePlatform.OLA.wireName, e.reading.farePaise, null, label)
            assertTrue("identity must not be blank", key.isNotBlank())
            keys += key
            val at = start + i * 800L
            val duplicate = OfferDedupePolicy.isDuplicate(
                platform = RidePlatform.OLA.wireName,
                fingerprint = TextNormalizer.fingerprint(RidePlatform.OLA, e.reading.farePaise, text),
                dedupeKey = key,
                detectedAt = at,
                existing = entries.asSequence(),
                pickupKm = e.pickup.distanceKm,
            )
            if (!duplicate) {
                newOffers++
                entries += OfferDedupePolicy.Entry(
                    platform = RidePlatform.OLA.wireName,
                    fingerprint = TextNormalizer.fingerprint(RidePlatform.OLA, e.reading.farePaise, text),
                    detectedAt = at,
                    dedupeKey = key,
                    pickupKm = e.pickup.distanceKm,
                )
            }
        }
        assertEquals(1, keys.size)
        assertEquals(1, newOffers)
    }

    @Test
    fun aDifferentFareIsADifferentOffer() {
        val a = OfferIdentity.forDetection("ola", eval(card()).reading.farePaise, null, "CONFIRM")
        val b = OfferIdentity.forDetection("ola", eval(card(amounts = "₹180 | ₹31/km")).reading.farePaise, null, "CONFIRM")
        assertNotEquals(a, b)
    }

    // ---- regression: Rapido and Uber unchanged --------------------------------

    @Test
    fun rapidoKeepsTheOldRateWindowBehaviour() {
        // Same text read as Rapido: unchanged (both amounts penalised, 0.15).
        val reading = FareExtractor.extract(card(), RidePlatform.RAPIDO)
        assertNull(reading.fare)
        assertEquals(0.15, reading.confidence, 0.0)
        // Rapido gets no ETA-after zero rule either.
        assertNotEquals(
            PickupDistanceStatus.KNOWN_DISTANCE,
            eval("Auto\n₹60\n0 km · 1 mins\nArea One\n4.8 km · 13 mins\nArea Two\nAccept", RidePlatform.RAPIDO).pickup.status,
        )
    }

    @Test
    fun rapidoSampleStillGivesItsOldResult() {
        val e = eval(
            "Auto Xtra duty\n₹50 + ₹25\n1.4 km\nArea One - Main Rd\n0.8 km\nArea Two - Cross St\nAccept",
            RidePlatform.RAPIDO,
            minimumPaise = 5_000L,
            maxKm = 2.0,
        )
        assertEquals(5_000L, e.reading.farePaise)
        assertEquals(1.4, e.pickup.distanceKm!!, 0.001)
        assertEquals(Eligibility.ELIGIBLE, e.eligibility)
    }

    @Test
    fun uberSampleStillGivesItsOldResult() {
        val text = "Uber\nSaver\n₹162.17\n₹13.01/km\n3 min (0.4 km)\n18 min (8.1 km)\nMatch"
        val details = UberOrderDetectionEngine.extract(text, true, "MATCH", false)
        val e = OfferEvaluator.evaluate(text, RidePlatform.UBER, details, 5_000L, 2.0, false)
        assertEquals(16_217L, e.reading.farePaise)
        assertEquals(0.4, e.pickup.distanceKm!!, 0.001)
        assertEquals(Eligibility.ELIGIBLE, e.eligibility)
    }

    @Test
    fun genericExtractionKeepsTheOldRateWindowBehaviour() {
        assertNull(FareExtractor.extract("₹149 | ₹31/km").fare)
    }
}
