package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Test

/** Detection Lab parity: the Lab map equals the production evaluation (UNIT). */
class OfferEvaluatorTest {
    private val uberText =
        "Uber\nSaver\n\u20B9162.17\n3 min (0.4 km)\n18 min (8.1 km)\nMatch"

    @Test
    fun `lab evaluation matches the production evaluator`() {
        val details = UberOrderDetectionEngine.extract(uberText, true, "MATCH", true)
        val production = OfferEvaluator.evaluate(uberText, RidePlatform.UBER, details, 5_000L, 2.0, true)
        val lab = OfferEvaluator.evaluateText(uberText, RidePlatform.UBER, 5_000L, 2.0, true)
        assertEquals(production.eligibility.wireName, lab["eligibility"])
        assertEquals(production.reading.farePaise, lab["farePaise"])
        assertEquals(production.pickup.distanceKm, lab["pickupDistanceKm"])
        assertEquals("SIMULATED", lab["label"])
        // Gate OFF since 2026-12-12 (owner decision).
        assertEquals("controlled_by_production_setting", lab["automaticAcceptance"])
        assertEquals(Eligibility.ELIGIBLE, production.eligibility)
    }

    @Test
    fun `pickup beyond the limit and expired offers are rejected`() {
        val far = OfferEvaluator.evaluateText(
            "Uber\nSaver\n\u20B9162.17\n9 min (3.4 km)\n18 min (8.1 km)\nMatch",
            RidePlatform.UBER,
            5_000L,
            2.0,
            false,
        )
        assertEquals("rejected", far["eligibility"])
        assertEquals(true, far["pickupExceeds"])
    }
}
