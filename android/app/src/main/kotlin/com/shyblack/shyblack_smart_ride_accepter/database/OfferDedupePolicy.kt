package com.shyblack.shyblack_smart_ride_accepter.database

/**
 * Decides whether a newly detected offer has already been queued.
 *
 * The stable dedupe key is authoritative. The old text fingerprint is only a
 * fallback for records that could not form a stable identity (for example an
 * offer with no fare, category, payment or route data).
 */
object OfferDedupePolicy {
    const val TTL_MS = 2 * 60 * 1000L

    data class Entry(
        val platform: String,
        val fingerprint: String,
        val detectedAt: Long,
        val dedupeKey: String = "",
    )

    fun isDuplicate(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
        existing: Sequence<Entry>,
        ttlMs: Long = TTL_MS,
    ): Boolean {
        if (fingerprint.isBlank() && dedupeKey.isBlank()) return false
        for (entry in existing) {
            if (entry.platform != platform) continue
            if (kotlin.math.abs(detectedAt - entry.detectedAt) >= ttlMs) continue
            if (dedupeKey.isNotBlank()) {
                if (entry.dedupeKey == dedupeKey) return true
                continue
            }
            if (fingerprint.isNotBlank() && entry.fingerprint == fingerprint) {
                return true
            }
        }
        return false
    }
}
