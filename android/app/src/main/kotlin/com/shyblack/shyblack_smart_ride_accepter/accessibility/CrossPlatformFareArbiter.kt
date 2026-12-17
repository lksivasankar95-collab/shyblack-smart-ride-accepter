package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Owner request 2026-12-16: when Uber, Ola and Rapido show orders at the same
 * time, only the order with the biggest fare may be auto-accepted.
 *
 * Every platform is still detected and evaluated on its own; this arbiter only
 * runs at the dispatch boundary, after an offer has passed every existing
 * filter. It can only stop or briefly delay a tap, never start one, so it can
 * never weaken a safety rule.
 *
 * - [offerSeen]: a window of [platform] currently looks like an offer.
 * - [evaluated]: that platform's offer was read (fare, eligible or not).
 * - [decide]: before a tap on [platform] at [farePaise]:
 *   - another platform's tap is in progress -> [Decision.Locked]
 *   - another platform shows an eligible, higher fare -> [Decision.Outbid]
 *   - another platform shows an offer not read yet -> [Decision.Hold] (once)
 *   - otherwise -> [Decision.Proceed]; equal fares: the first one proceeds.
 * - [committed] / [release]: the winner's tap lock (one ride at a time).
 *
 * Time is passed in (elapsedRealtime) so the rules are unit-testable.
 */
class CrossPlatformFareArbiter(
    private val holdMs: Long = HOLD_MS,
    private val liveMs: Long = LIVE_MS,
    private val lockMs: Long = LOCK_MS,
) {
    sealed class Decision {
        object Proceed : Decision()
        data class Hold(val delayMs: Long, val waitingFor: RidePlatform) : Decision()
        data class Outbid(val by: RidePlatform, val farePaise: Long) : Decision()
        data class Locked(val by: RidePlatform) : Decision()
    }

    private data class Sighting(var lastSeenAt: Long, var runStartedAt: Long)
    private data class Reading(val farePaise: Long?, val eligible: Boolean, val at: Long)
    private data class Lock(val platform: RidePlatform, val recordId: String, val at: Long)

    private val sightings = mutableMapOf<RidePlatform, Sighting>()
    private val readings = mutableMapOf<RidePlatform, Reading>()
    private var lock: Lock? = null

    @Synchronized
    fun offerSeen(platform: RidePlatform, now: Long) {
        val current = sightings[platform]
        if (current == null || now - current.lastSeenAt > liveMs) {
            sightings[platform] = Sighting(lastSeenAt = now, runStartedAt = now)
        } else {
            current.lastSeenAt = now
        }
    }

    @Synchronized
    fun evaluated(platform: RidePlatform, farePaise: Long?, eligible: Boolean, now: Long) {
        offerSeen(platform, now)
        readings[platform] = Reading(farePaise, eligible && farePaise != null, now)
    }

    @Synchronized
    fun decide(
        platform: RidePlatform,
        farePaise: Long?,
        now: Long,
        holdUsed: Boolean,
    ): Decision {
        lock?.let { held ->
            if (now - held.at >= lockMs) {
                lock = null
            } else if (held.platform != platform) {
                return Decision.Locked(held.platform)
            }
        }
        // An offer without a fare is never dispatched by the other gates;
        // nothing to compare here.
        val fare = farePaise ?: return Decision.Proceed
        var waitFor: RidePlatform? = null
        var best: Pair<RidePlatform, Long>? = null
        for ((other, sighting) in sightings) {
            if (other == platform) continue
            if (now - sighting.lastSeenAt > liveMs) continue
            val reading = readings[other]?.takeIf { it.at >= sighting.runStartedAt }
            if (reading == null) {
                if (waitFor == null) waitFor = other
                continue
            }
            val otherFare = reading.farePaise ?: continue
            if (reading.eligible && otherFare > fare && otherFare > (best?.second ?: Long.MIN_VALUE)) {
                best = other to otherFare
            }
        }
        best?.let { return Decision.Outbid(it.first, it.second) }
        if (waitFor != null && !holdUsed) return Decision.Hold(holdMs, waitFor)
        return Decision.Proceed
    }

    /** When the current offer run of [platform] started, while it is live; null otherwise. */
    @Synchronized
    fun runStartedAt(platform: RidePlatform, now: Long): Long? =
        sightings[platform]?.takeIf { now - it.lastSeenAt <= onScreenMs(platform) }?.runStartedAt

    /** Platforms whose offer window was seen within [maxAgeMs] (Multi-clicker gate). */
    @Synchronized
    fun livePlatforms(now: Long, maxAgeMs: Long? = null): Set<RidePlatform> =
        sightings.filter { (platform, s) -> now - s.lastSeenAt <= (maxAgeMs ?: onScreenMs(platform)) }.keys.toSet()

    @Synchronized
    fun committed(platform: RidePlatform, recordId: String, now: Long) {
        lock = Lock(platform, recordId, now)
    }

    /** The winner stopped before any tap: other platforms are free again. */
    @Synchronized
    fun release(recordId: String) {
        if (lock?.recordId == recordId) lock = null
    }

    companion object {
        /** One short wait for a just-seen offer of another platform to be read. */
        const val HOLD_MS = 400L
        /** An offer window not seen again for this long has left the screen. */
        const val LIVE_MS = 2_500L
        /** After a tap, other platforms wait this long (one ride at a time). */
        const val LOCK_MS = 10_000L
        /** An offer seen this recently is still on screen (one 800 ms tick plus margin). */
        const val OFFER_ON_SCREEN_MS = 1_500L

        /**
         * Uber is read by OCR only; live 2026-12-16 its offer was re-seen every
         * 1.8–2.2 s, so a 1.5 s window dropped it between OCR passes and the
         * Multi-clicker paused. Uber gets [UBER_OFFER_ON_SCREEN_MS].
         */
        const val UBER_OFFER_ON_SCREEN_MS = 3_000L

        fun onScreenMs(platform: RidePlatform): Long =
            if (platform == RidePlatform.UBER) UBER_OFFER_ON_SCREEN_MS else OFFER_ON_SCREEN_MS

        const val OUTBID_REASON = "blocked_higher_fare_other_platform"
        const val LOCKED_REASON = "blocked_other_platform_accepting"
    }
}
