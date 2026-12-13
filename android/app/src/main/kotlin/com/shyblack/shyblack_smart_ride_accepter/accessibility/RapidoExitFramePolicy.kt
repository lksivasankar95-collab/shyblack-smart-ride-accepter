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
 *
 * F1 (2026-12-13, owner request): closing frames read by OCR often show
 * neither fare nor pickup (REAL DEVICE 07:52–08:15: 14 such rows, each 2.3–6.0 s
 * after a fare-bearing card). Such a frame is an exit frame when a
 * fare-bearing Rapido offer was seen within [NO_PICKUP_WINDOW_MS]; the
 * shorter window limits it to the card that just closed.
 *
 * F2 (2026-12-13, owner request): a card's first frames can arrive before
 * its fare is drawn (REAL DEVICE 08:09:11/12, fare at 08:09:12.98). A
 * fare-less Rapido frame no recent offer explains is held for
 * [ENTRY_HOLD_MS] ([shouldDefer]); it is dropped only if a fare-bearing
 * Rapido offer with a compatible pickup was seen at or after it
 * ([isEntryFrame]). Otherwise it is persisted exactly as before, so a
 * genuinely unreadable card still leaves its "rejected" history row.
 */
object RapidoExitFramePolicy {
    const val WINDOW_MS = OfferDedupePolicy.REAPPEAR_GAP_MS
    const val NO_PICKUP_WINDOW_MS = 8_000L
    const val ENTRY_HOLD_MS = 3_000L

    fun isExitFrame(
        platform: RidePlatform,
        farePaise: Long?,
        pickupKm: Double?,
        nowMs: Long,
        recent: Sequence<OfferDedupePolicy.Entry>,
    ): Boolean {
        if (platform != RidePlatform.RAPIDO || farePaise != null) return false
        return recent.any { entry ->
            fareBearingRapido(entry) && if (pickupKm == null) {
                nowMs - entry.referenceAt in 0L..NO_PICKUP_WINDOW_MS
            } else {
                entry.pickupKm != null &&
                    nowMs - entry.lastSeenAt in 0L..WINDOW_MS &&
                    OfferDedupePolicy.pickupCompatible(entry.pickupKm, pickupKm)
            }
        }
    }

    /** F2: hold a fare-less Rapido frame before persisting it (never re-holds a released frame). */
    fun shouldDefer(platform: RidePlatform, farePaise: Long?, alreadyDeferred: Boolean): Boolean =
        platform == RidePlatform.RAPIDO && farePaise == null && !alreadyDeferred

    /** F2: was a fare-bearing Rapido offer of the same card seen at or after this fare-less frame? */
    fun isEntryFrame(
        platform: RidePlatform,
        farePaise: Long?,
        pickupKm: Double?,
        frameAtMs: Long,
        nowMs: Long,
        recent: Sequence<OfferDedupePolicy.Entry>,
    ): Boolean {
        if (platform != RidePlatform.RAPIDO || farePaise != null) return false
        return recent.any { entry ->
            fareBearingRapido(entry) &&
                entry.referenceAt in frameAtMs..nowMs &&
                OfferDedupePolicy.pickupCompatible(entry.pickupKm, pickupKm)
        }
    }

    private fun fareBearingRapido(entry: OfferDedupePolicy.Entry): Boolean =
        entry.platform == RidePlatform.RAPIDO.wireName && entry.dedupeKey.isNotBlank()
}
