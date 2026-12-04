package com.shyblack.shyblack_smart_ride_accepter.database

/**
 * Decides whether a newly detected offer has already been queued.
 *
 * Only the stable fingerprint (platform + fare + normalised card text) is
 * compared. Fares alone are deliberately not used: two genuinely different
 * offers can share the same fare and must both be recorded.
 */
object OfferDedupePolicy {
    const val TTL_MS = 5 * 60 * 1000L

    data class Entry(
        val platform: String,
        val fingerprint: String,
        val detectedAt: Long,
    )

    fun isDuplicate(
        platform: String,
        fingerprint: String,
        detectedAt: Long,
        existing: Sequence<Entry>,
    ): Boolean {
        if (fingerprint.isBlank()) return false
        for (entry in existing) {
            if (entry.platform != platform) continue
            if (entry.fingerprint != fingerprint) continue
            if (kotlin.math.abs(detectedAt - entry.detectedAt) < TTL_MS) {
                return true
            }
        }
        return false
    }
}
