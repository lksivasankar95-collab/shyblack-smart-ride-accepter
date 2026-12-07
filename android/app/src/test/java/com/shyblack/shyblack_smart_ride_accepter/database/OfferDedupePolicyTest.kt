package com.shyblack.shyblack_smart_ride_accepter.database

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferDedupePolicyTest {
    private fun entry(
        fingerprint: String,
        detectedAt: Long,
        platform: String = "uber",
        dedupeKey: String = "",
    ) = OfferDedupePolicy.Entry(platform, fingerprint, detectedAt, dedupeKey)

    @Test
    fun sameDedupeKeyWithinTtlIsDuplicate() {
        val now = 1_000_000L
        assertTrue(
            OfferDedupePolicy.isDuplicate(
                platform = "uber",
                fingerprint = "uber|3600|abc",
                dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash",
                detectedAt = now,
                existing = sequenceOf(
                    entry(
                        fingerprint = "uber|3600|def",
                        detectedAt = now - 6_000L,
                        dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash",
                    ),
                ),
            ),
        )
    }

    @Test
    fun sameDedupeKeyAfterTtlIsNew() {
        val now = 1_000_000L
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                platform = "uber",
                fingerprint = "uber|3600|abc",
                dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash",
                detectedAt = now,
                existing = sequenceOf(
                    entry(
                        fingerprint = "uber|3600|abc",
                        detectedAt = now - OfferDedupePolicy.TTL_MS,
                        dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash",
                    ),
                ),
            ),
        )
    }

    @Test
    fun differentDedupeKeyIsNeverSuppressed() {
        val now = 1_000_000L
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                platform = "uber",
                fingerprint = "uber|3600|abc",
                dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash\u001Fpickup-a",
                detectedAt = now,
                existing = sequenceOf(
                    entry(
                        fingerprint = "uber|3600|abc",
                        detectedAt = now,
                        dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash\u001Fpickup-b",
                    ),
                ),
            ),
        )
    }

    @Test
    fun sameDedupeKeyOnAnotherPlatformIsNotDuplicate() {
        val now = 1_000_000L
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                platform = "uber",
                fingerprint = "uber|3600|abc",
                dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash",
                detectedAt = now,
                existing = sequenceOf(
                    entry(
                        fingerprint = "uber|3600|abc",
                        detectedAt = now,
                        platform = "rapido",
                        dedupeKey = "uber\u001F3600\u001Fbike\u001Fcash",
                    ),
                ),
            ),
        )
    }

    @Test
    fun blankIdentityFallsBackToFingerprint() {
        val now = 1_000_000L
        assertTrue(
            OfferDedupePolicy.isDuplicate(
                platform = "uber",
                fingerprint = "uber|3600|abc",
                dedupeKey = "",
                detectedAt = now,
                existing = sequenceOf(entry("uber|3600|abc", now - 1_000L)),
            ),
        )
    }

    @Test
    fun blankFingerprintAndIdentityIsNeverDuplicate() {
        assertFalse(
            OfferDedupePolicy.isDuplicate(
                platform = "uber",
                fingerprint = "",
                dedupeKey = "",
                detectedAt = 1_000L,
                existing = emptySequence(),
            ),
        )
    }
}
