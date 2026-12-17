package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.RapidoMultiCardPolicy.Box
import com.shyblack.shyblack_smart_ride_accepter.accessibility.RapidoMultiCardPolicy.TextPiece
import com.shyblack.shyblack_smart_ride_accepter.accessibility.RapidoMultiCardPolicy.Verdict
import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.FareExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.OfferAddressExtractor
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * SIMULATED / UNIT: two Rapido cards stacked on one screen, each shaped like the
 * live single card (RapidoOfferCardTest). No real multi-order layout has been
 * captured yet; the policy fails closed when the real one does not fit.
 */
class RapidoMultiCardTest {
    private val cardA = Box(40, 300, 1040, 900)
    private val cardB = Box(40, 950, 1040, 1550)
    private val buttonA = Box(80, 780, 1000, 870)
    private val buttonB = Box(80, 1430, 1000, 1520)

    private fun rows(card: Box, vararg lines: String) = lines.mapIndexed { i, line ->
        TextPiece(line, Box(card.left + 20, card.top + 20 + i * 70, card.right - 20, card.top + 80 + i * 70))
    }

    private val pieces =
        listOf(TextPiece("2 new orders", Box(40, 200, 1040, 260))) +
            rows(cardA, "Auto", "₹50 + ₹25", "1.4 km", "Area One - Main Rd", "0.8 km", "Area Two - Cross St") +
            listOf(TextPiece("Accept", buttonA)) +
            rows(cardB, "Auto", "₹120", "0.6 km", "Area Three", "5.2 km", "Area Four") +
            listOf(TextPiece("Accept", buttonB))

    private fun eval(text: String, minPaise: Long = 3000, maxKm: Double = 2.0) =
        OfferEvaluator.evaluate(text, RidePlatform.RAPIDO, null, minPaise, maxKm, ocrSource = false)

    @Test
    fun `whole window is ambiguous, which is why nothing was accepted`() {
        val whole = pieces.joinToString("\n") { it.text }
        assertTrue(FareExtractor.extract(whole, RidePlatform.RAPIDO, false).ambiguous)
    }

    @Test
    fun `each card gets only its own text and is judged alone`() {
        val cards = RapidoMultiCardPolicy.split(listOf(buttonA, buttonB), listOf(cardA, cardB), pieces)!!
        assertEquals(2, cards.size)
        assertTrue(cards[0].text.contains("₹50") && !cards[0].text.contains("₹120"))
        assertTrue(cards[1].text.contains("₹120") && !cards[1].text.contains("₹50"))
        // The header outside every card is ignored.
        assertTrue(cards.none { it.text.contains("new orders") })
        val a = eval(cards[0].text)
        val b = eval(cards[1].text)
        assertEquals(5000L, a.reading.farePaise)
        assertEquals(12000L, b.reading.farePaise)
        assertEquals(Eligibility.ELIGIBLE, a.eligibility)
        assertEquals(Eligibility.ELIGIBLE, b.eligibility)
    }

    @Test
    fun `highest eligible fare wins and an ineligible bigger fare never does`() {
        val v = listOf(
            Verdict(0, Eligibility.ELIGIBLE, 5000, 1.4, 300),
            Verdict(1, Eligibility.ELIGIBLE, 12000, 0.6, 950),
            Verdict(2, Eligibility.REJECTED, 50000, 9.0, 1600),
        )
        assertEquals(1, RapidoMultiCardPolicy.choose(v)!!.buttonIndex)
        // Equal fares: the nearer pickup, then the higher card.
        val tie = listOf(
            Verdict(0, Eligibility.ELIGIBLE, 8000, 1.2, 300),
            Verdict(1, Eligibility.ELIGIBLE, 8000, 0.4, 950),
        )
        assertEquals(1, RapidoMultiCardPolicy.choose(tie)!!.buttonIndex)
        // None eligible: a card is still chosen for History, but it is not eligible.
        val none = RapidoMultiCardPolicy.choose(
            listOf(Verdict(0, Eligibility.IGNORED, 2000, 1.0, 300), Verdict(1, Eligibility.REJECTED, null, null, 950)),
        )!!
        assertEquals(Eligibility.IGNORED, none.eligibility)
    }

    @Test
    fun `layouts that do not fit fail closed`() {
        // A card that contains the other card's button.
        assertNull(RapidoMultiCardPolicy.split(listOf(buttonA, buttonB), listOf(Box(0, 0, 1080, 2400), cardB), pieces))
        // Overlapping cards.
        assertNull(RapidoMultiCardPolicy.split(listOf(buttonA, buttonB), listOf(cardA, Box(40, 850, 1040, 1550)), pieces))
        // Button outside its card, missing container, too few / too many buttons.
        assertNull(RapidoMultiCardPolicy.split(listOf(buttonA, buttonB), listOf(cardB, cardA), pieces))
        assertNull(RapidoMultiCardPolicy.split(listOf(buttonA, buttonB), listOf(cardA, null), pieces))
        assertNull(RapidoMultiCardPolicy.split(listOf(buttonA), listOf(cardA), pieces))
        assertNull(RapidoMultiCardPolicy.split(List(7) { buttonA }, List(7) { cardA }, pieces))
    }

    @Test
    fun `button-only cards carry no fare and can never be eligible`() {
        // Layout where each card box is just the button: nothing to judge.
        val cards = RapidoMultiCardPolicy.split(listOf(buttonA, buttonB), listOf(buttonA, buttonB), pieces)!!
        assertTrue(cards.all { eval(it.text).eligibility != Eligibility.ELIGIBLE })
    }

    // ---- addresses for the History card ----

    @Test
    fun `rapido and ola cards give pickup and drop addresses`() {
        val rapido = OfferAddressExtractor.extract(
            "Auto Xtra duty\n₹50 + ₹25\n1.4 km\nArea One - Main Rd\n0.8 km\nArea Two - Cross St\nAccept",
        )
        assertEquals("Area One - Main Rd", rapido.pickup)
        assertEquals("Area Two - Cross St", rapido.drop)
        val ola = OfferAddressExtractor.extract(
            "OLA\nAuto • Cash\n₹149 | ₹31/km\n0 km · 1 mins\n12 Example Street, Area One\n" +
                "4.8 km · 13 mins\nஅண்ணா நகர் மேற்கு, சென்னை\nACCEPT IN 6\nView",
        )
        assertEquals("12 Example Street, Area One", ola.pickup)
        assertEquals("அண்ணா நகர் மேற்கு, சென்னை", ola.drop)
        assertEquals(0.8, rapido.dropDistanceKm!!, 1e-9)
        assertEquals(4.8, ola.dropDistanceKm!!, 1e-9)
    }

    @Test
    fun `addresses are read from the one-line text the phone actually produces`() {
        // Regression 2026-12-16: the decision path receives TextNormalizer.normalize
        // output (all line breaks joined), so nothing was found on the phone.
        val rapido = OfferAddressExtractor.extract(
            com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer.normalize(
                "Auto Xtra duty\n₹50 + ₹25\n1.4 km\nArea One - Main Rd\n0.8 km\nArea Two - Cross St\nAccept",
            ),
        )
        assertEquals("Area One - Main Rd", rapido.pickup)
        assertEquals("Area Two - Cross St", rapido.drop)
        assertEquals(0.8, rapido.dropDistanceKm!!, 1e-9)
        val ola = OfferAddressExtractor.extract(
            "OLA Auto • Cash ₹149 | ₹31/km 0 km · 1 mins 12 Example Street, Area One " +
                "4.8 km · 13 mins அண்ணா நகர் மேற்கு, சென்னை ACCEPT IN 6 View",
        )
        assertEquals("12 Example Street, Area One", ola.pickup)
        assertEquals("அண்ணா நகர் மேற்கு, சென்னை", ola.drop)
        assertEquals(4.8, ola.dropDistanceKm!!, 1e-9)
    }

    @Test
    fun `non-address lines are never shown as an address`() {
        val none = OfferAddressExtractor.extract("₹50\n1.4 km\n₹25\n0.8 km\nAccept\n2.0 km\nACCEPT IN 5")
        assertNull(none.pickup)
        assertNull(none.drop)
        val onlyPickup = OfferAddressExtractor.extract("₹80\n1.1 km\nGandhi Road\nAccept")
        assertNotNull(onlyPickup.pickup)
        assertNull(onlyPickup.drop)
        for (line in listOf("Accept", "4.8 km · 13 mins", "₹149", "ACCEPT IN 6", "4.9", "|", "ab")) {
            assertTrue(line, !OfferAddressExtractor.isAddress(line))
        }
    }

    @Test
    fun `uber card layout from the live screenshot gives both legs`() {
        // Layout of the real Uber card seen 2026-12-16 22:41 (addresses replaced).
        val uber = OfferAddressExtractor.extract(
            "Bike | 0% Tax ₹39 ₹16.96/km est. Cash payment 4.74 7 min (2.1 km) " +
                "12 Example Main Rd, Area One, City, 600001 6 mins (2.3 km) " +
                "Sample St, Area Two, City, 600002 Match",
        )
        assertEquals("12 Example Main Rd, Area One, City, 600001", uber.pickup)
        assertEquals("Sample St, Area Two, City, 600002", uber.drop)
        assertEquals(2.3, uber.dropDistanceKm!!, 1e-9)
    }
}
