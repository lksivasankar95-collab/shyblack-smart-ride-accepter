package com.shyblack.shyblack_smart_ride_accepter.platform

import org.junit.Assert.assertTrue
import org.junit.Test

class FareLatencyTest {
    private val text = """
        NEW RIDE REQUEST
        Total fare ₹75.50
        Pickup 2.4 km
        Drop 8.1 km
        You earn ₹68
        ACCEPT RIDE
    """.trimIndent()

    @Test
    fun `measure extraction and decision latency`() {
        repeat(WARMUP) {
            val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)
            FareExtractor.decide(reading.fare, reading.confidence, 50.0, reading.ambiguous)
        }

        val extraction = LongArray(SAMPLES)
        val decision = LongArray(SAMPLES)
        val combined = LongArray(SAMPLES)

        repeat(SAMPLES) { index ->
            val start = System.nanoTime()
            val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)
            val extracted = System.nanoTime()
            FareExtractor.decide(reading.fare, reading.confidence, 50.0, reading.ambiguous)
            val decided = System.nanoTime()
            extraction[index] = extracted - start
            decision[index] = decided - extracted
            combined[index] = decided - start
        }

        extraction.sort()
        decision.sort()
        combined.sort()

        val extractionMedian = percentile(extraction, 50)
        val extractionP95 = percentile(extraction, 95)
        val extractionMax = extraction.last()
        val decisionMedian = percentile(decision, 50)
        val decisionP95 = percentile(decision, 95)
        val decisionMax = decision.last()
        val combinedMedian = percentile(combined, 50)
        val combinedP95 = percentile(combined, 95)
        val combinedMax = combined.last()

        println(
            "LATENCY_US extraction median=$extractionMedian p95=$extractionP95 max=$extractionMax " +
                "decision median=$decisionMedian p95=$decisionP95 max=$decisionMax " +
                "combined median=$combinedMedian p95=$combinedP95 max=$combinedMax",
        )

        assertTrue(
            "Decision p95 exceeded 10 ms: $decisionP95 us",
            decisionP95 < 10_000L,
        )
    }

    @Test
    fun `measure sustained throughput`() {
        repeat(WARMUP) {
            val reading = FareExtractor.extract(text, RidePlatform.RAPIDO)
            FareExtractor.decide(reading.fare, reading.confidence, 50.0, reading.ambiguous)
        }

        var start = System.nanoTime()
        repeat(SUSTAINED_EXTRACTIONS) {
            FareExtractor.extract(text, RidePlatform.RAPIDO)
        }
        val extractionNanos = System.nanoTime() - start

        start = System.nanoTime()
        repeat(SUSTAINED_DECISIONS) {
            FareExtractor.decide(75.5, 0.93, 50.0, false)
        }
        val decisionNanos = System.nanoTime() - start

        val extractionAverageUs = extractionNanos / SUSTAINED_EXTRACTIONS / 1_000L
        val decisionAverageNs = decisionNanos / SUSTAINED_DECISIONS
        println(
            "THROUGHPUT extraction avg_us=$extractionAverageUs " +
                "decision avg_ns=$decisionAverageNs",
        )

        assertTrue(
            "Sustained extraction average exceeded 5 ms: $extractionAverageUs us",
            extractionAverageUs < 5_000L,
        )
        assertTrue(
            "Sustained decision average exceeded 1 ms: $decisionAverageNs ns",
            decisionAverageNs < 1_000_000L,
        )
    }

    private fun percentile(sorted: LongArray, percentile: Int): Long {
        val index = ((sorted.size - 1) * percentile / 100)
        return sorted[index]
    }

    companion object {
        private const val WARMUP = 200
        private const val SAMPLES = 1_000
        private const val SUSTAINED_EXTRACTIONS = 20_000
        private const val SUSTAINED_DECISIONS = 1_000_000
    }
}
