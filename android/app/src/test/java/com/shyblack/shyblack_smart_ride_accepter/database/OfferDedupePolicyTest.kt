package com.shyblack.shyblack_smart_ride_accepter.database

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferDedupePolicyTest {
    private fun entry(
        fingerprint: String,
        detectedAt: Long,
        platform: String = "uber",
    ) = OfferDedupePolicy.Entry(platform, fingerprint, detectedAt)

    @Test
    fun sameFingerprintWithinTtlIsDuplicate() {
        val now = 1_000_000L
        assertTrue(
            OfferDedupePolicy.isDuplicate(
                "uber",
                "uber|5800|abc",
                now,
                sequenceOf(entry("uber|5800|abc", now - 60_000L)),
            ),
        )
    }

    @Test
    fun sameFingerprintAfterTtlIsNew() {
        val now = 1_000_000L
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                "uber",
                "uber|5800|abc",
                now,
                sequenceOf(entry("uber|5800|abc", now - OfferDedupePolicy.TTL_MS)),
            ),
        )
    }

    @Test
    fun differentFingerprintIsNeverSuppressed() {
        val now = 1_000_000L
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                "uber",
                "uber|5800|abc",
                now,
                sequenceOf(entry("uber|5800|def", now)),
            ),
        )
    }

    @Test
    fun sameFareOnAnotherPlatformIsNotDuplicate() {
        val now = 1_000_000L
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                "uber",
                "uber|5800|abc",
                now,
                sequenceOf(entry("uber|5800|abc", now, platform = "rapido")),
            ),
        )
    }

    @Test
    fun blankFingerprintIsNeverDuplicate() {
        assertFalse(
            OfferDedupePolicy.isDuplicate("uber", "", 1_000L, emptySequence()),
        )
    }
}
