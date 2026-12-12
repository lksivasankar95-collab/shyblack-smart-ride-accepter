package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.database.OfferDedupePolicy
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * RAPIDO FIRST (2026-12-12), defect R1. When a Rapido offer card leaves
 * (missed, taken by another captain, or timing out), its last frames still
 * show the pickup/drop rows but no readable fare. Those frames have no fare,
 * so no dedupe key, and were persisted as new "rejected" offers. REAL DEVICE:
 * 15 of 74 Rapido history rows, each with the same pickup distance as the
 * offer seen seconds earlier.
 *
 * A Rapido frame with NO readable fare is treated as the exit frame of a
 * recent offer when a fare-bearing Rapido offer with a compatible pickup
 * distance was seen within [WINDOW_MS]. Fail-safe: such a frame could never
 * be accepted anyway (unreadable fare fails closed); only the false history
 * row is dropped. Frames with a fare, and other platforms, are untouched.
 */
object RapidoExitFramePolicy {
    const val WINDOW_MS = OfferDedupePolicy.REAPPEAR_GAP_MS

    fun isExitFrame(
        platform: RidePlatform,
        farePaise: Long?,
        pickupKm: Double?,
        nowMs: Long,
        recent: Sequence<OfferDedupePolicy.Entry>,
    ): Boolean {
        if (platform != RidePlatform.RAPIDO || farePaise != null || pickupKm == null) return false
        return recent.any { entry ->
            entry.platform == RidePlatform.RAPIDO.wireName &&
                entry.dedupeKey.isNotBlank() &&
                entry.pickupKm != null &&
                nowMs - entry.lastSeenAt in 0L..WINDOW_MS &&
                OfferDedupePolicy.pickupCompatible(entry.pickupKm, pickupKm)
        }
    }
}
