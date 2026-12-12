package com.shyblack.shyblack_smart_ride_accepter.database

/**
 * Decides whether a newly detected offer has already been queued.
 *
 * The stable dedupe key is authoritative. The old text fingerprint is only a
 * fallback for records that could not form a stable identity (for example an
 * offer with no fare, category, payment or route data).
 *
 * M7: duplicates are measured against the *last time the offer was seen*,
 * not the first detection. While a card stays on screen every sighting
 * refreshes [Entry.lastSeenAt], so it is suppressed for as long as it is
 * visible. Once the card has been gone for longer than the reappearance gap
 * (see [REAPPEAR_GAP_MS]), an identical offer is a legitimate new dispatch.
 */
object OfferDedupePolicy {
    const val TTL_MS = 2 * 60 * 1000L

    /** A card unseen for this long and shown again is a new offer. */
    const val REAPPEAR_GAP_MS = 30_000L

    /**
     * D1 (2026-12-12): two readings of one card may differ by GPS/rounding
     * jitter; two different offers with the same fare usually do not share a
     * pickup distance. Device evidence 09:46:39–52: three Rapido ₹33 records,
     * pickups 0.5, 0.5 and 1.1 km. The first two are one card; the third is
     * another offer.
     */
    const val PICKUP_TOLERANCE_KM = 0.3

    data class Entry(
        val platform: String,
        val fingerprint: String,
        val detectedAt: Long,
        val dedupeKey: String = "",
        val lastSeenAt: Long = detectedAt,
        val pickupKm: Double? = null,
    ) {
        val referenceAt: Long get() = maxOf(detectedAt, lastSeenAt)
    }

    fun isDuplicate(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
        existing: Sequence<Entry>,
        ttlMs: Long = TTL_MS,
        pickupKm: Double? = null,
    ): Boolean = findMatch(platform, fingerprint, dedupeKey, detectedAt, existing, ttlMs, pickupKm) != null

    /**
     * Unknown pickup on either side never splits an offer: a first frame with
     * an unreadable pickup and a later frame with a readable one are one card
     * (N14 re-evaluation relies on that match).
     */
    fun pickupCompatible(a: Double?, b: Double?): Boolean {
        if (a == null || b == null) return true
        return kotlin.math.abs(a - b) <= PICKUP_TOLERANCE_KM + 1e-9
    }

    fun findMatch(
        platform: String,
        fingerprint: String,
        dedupeKey: String,
        detectedAt: Long,
        existing: Sequence<Entry>,
        ttlMs: Long = TTL_MS,
        pickupKm: Double? = null,
    ): Entry? {
        if (fingerprint.isBlank() && dedupeKey.isBlank()) return null
        for (entry in existing) {
            if (entry.platform != platform) continue
            if (kotlin.math.abs(detectedAt - entry.referenceAt) >= ttlMs) continue
            if (dedupeKey.isNotBlank()) {
                if (entry.dedupeKey == dedupeKey &&
                    pickupCompatible(pickupKm, entry.pickupKm)
                ) {
                    return entry
                }
                continue
            }
            if (fingerprint.isNotBlank() && entry.fingerprint == fingerprint) {
                return entry
            }
        }
        return null
    }
}
