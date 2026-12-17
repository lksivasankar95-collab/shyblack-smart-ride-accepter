package com.shyblack.shyblack_smart_ride_accepter.clicker

import com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Multi-clicker (owner request 2026-12-16): while monitoring is RUNNING,
 * tap up to [MAX_POINTS] driver-chosen screen positions in order
 * (1, 2, ... N, 1, ...), one tap every [Config.intervalMs], with no count
 * limit, until the driver presses Stop monitoring or turns it off.
 *
 * Pure, so every gate is JVM unit-tested. The tap is the same accessibility
 * gesture ShyBlack already uses (no injection, no disguised input). The
 * existing safety layers still apply to every single tap:
 *  - off by default; enabling needs the confirmed dialog; forced off after
 *    reboot / app update (like auto-accept, M6);
 *  - ComplianceGate must authorize real platform actions;
 *  - never during a phone call, while UPI / secure-app protection is active,
 *    or with the screen off;
 *  - only when the window under the point belongs to an ENABLED ride
 *    platform (never the notification shade, keyboard, ShyBlack, payment or
 *    any other app);
 *  - never while ShyBlack itself is acting on an offer;
 *  - never at a point saved before a rotation / resolution change.
 */
object MultiClickerPolicy {
    /** Owner request 2026-12-16: manual entry 0-10000 ms (0 = next tap as soon as the last one ends). */
    const val MIN_INTERVAL_MS = 0L
    const val MAX_INTERVAL_MS = 10_000L
    const val DEFAULT_INTERVAL_MS = 1_000L
    const val MAX_POINTS = 10

    /** Normal single-finger tap; Uber gets the same 300 ms press as auto-accept (U9). */
    const val TAP_DURATION_MS = 100L
    const val UBER_TAP_DURATION_MS = 300L

    /**
     * One tap position, with the display size it was set on (rotation guard).
     * [platform] (owner request 2026-12-17): the app this point belongs to; it
     * taps ONLY over that app's own offer card. null = legacy, any platform.
     */
    data class TapPoint(
        val x: Int,
        val y: Int,
        val savedWidth: Int,
        val savedHeight: Int,
        val platform: RidePlatform? = null,
    ) {
        val valid: Boolean get() = validPosition(x, y, savedWidth, savedHeight)
    }

    /** Taps per offer: 1..[MAX_COUNT], typed by the driver. */
    const val MIN_COUNT = 1
    const val MAX_COUNT = 100
    const val DEFAULT_COUNT = 3

    fun clampCount(count: Int): Int = count.coerceIn(MIN_COUNT, MAX_COUNT)

    /**
     * Owner request 2026-12-17: each platform has its own clicker. [unlimited]
     * taps until the offer is gone; otherwise at most [count] taps per offer.
     */
    data class PlatformSettings(
        val enabled: Boolean = true,
        val unlimited: Boolean = true,
        val count: Int = DEFAULT_COUNT,
    )

    /** Platforms that can have their own clicker (never capture-only ones such as Porter). */
    val clickerPlatforms: List<RidePlatform>
        get() = RidePlatform.entries.filter { it in OfferAdapters.actionable }

    data class Config(
        val enabled: Boolean = false,
        val points: List<TapPoint> = emptyList(),
        val intervalMs: Long = DEFAULT_INTERVAL_MS,
        /**
         * Owner request 2026-12-17: show the clicker on screen (green rings
         * and a pulse per tap). Cosmetic only: OFF hides everything and the
         * taps carry on exactly the same (never part of [decide]).
         */
        val showUi: Boolean = true,
        /** Per-platform clicker settings; a missing platform uses the defaults. */
        val platforms: Map<RidePlatform, PlatformSettings> = emptyMap(),
    ) {
        fun settingsFor(platform: RidePlatform): PlatformSettings = platforms[platform] ?: PlatformSettings()
    }

    data class Inputs(
        val config: Config,
        /** The point this tick would tap (null = none saved). */
        val point: TapPoint?,
        val complianceAuthorized: Boolean,
        /** Monitoring status RUNNING and UPI protection not active. */
        val monitoringRunning: Boolean,
        val positioning: Boolean,
        val displayWidth: Int,
        val displayHeight: Int,
        val screenInteractive: Boolean,
        val phoneCallBlocks: Boolean,
        val secureAppActive: Boolean,
        val shyBlackActing: Boolean,
        val previousTapInFlight: Boolean,
        /** Package of the topmost non-ShyBlack window containing the point; null = unknown. */
        val targetPackage: String?,
        val enabledPlatforms: Set<RidePlatform>,
        /** Owner request 2026-12-16: Premium (verified paid subscription) only. */
        val premium: Boolean = false,
        /** Platforms whose offer card is on screen right now (owner request 2026-12-16). */
        val offerPlatforms: Set<RidePlatform> = emptySet(),
        /** Taps already sent for the current offer of the point's platform. */
        val tapsThisOffer: Int = 0,
    )

    enum class Reason(val wireName: String, val pointSpecific: Boolean = false) {
        TAP("tap"),
        OFF("off"),
        COMPLIANCE_BLOCKED("compliance_blocked"),
        NOT_PREMIUM("not_premium"),
        MONITORING_NOT_RUNNING("monitoring_not_running"),
        POSITIONING("positioning"),
        NO_POSITION("no_position"),
        DISPLAY_CHANGED("display_changed", pointSpecific = true),
        SCREEN_OFF("screen_off"),
        PHONE_CALL("phone_call"),
        SECURE_APP("secure_app"),
        SHYBLACK_ACTING("shyblack_acting"),
        TAP_IN_FLIGHT("tap_in_flight"),
        NOT_RIDE_APP("not_ride_app", pointSpecific = true),
        PLATFORM_NOT_ENABLED("platform_not_enabled", pointSpecific = true),
        NO_OFFER("no_offer", pointSpecific = true),
        WRONG_PLATFORM("wrong_platform", pointSpecific = true),
        PLATFORM_NOT_SUPPORTED("platform_not_supported", pointSpecific = true),
        PLATFORM_CLICKER_OFF("platform_clicker_off", pointSpecific = true),
        COUNT_REACHED("count_reached", pointSpecific = true),
    }

    data class Decision(val reason: Reason, val platform: RidePlatform? = null) {
        val tap: Boolean get() = reason == Reason.TAP
    }

    fun clampInterval(ms: Long): Long = ms.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)

    /** While a tap is still being performed, re-check at most this often (no busy loop at 0 ms). */
    const val IN_FLIGHT_POLL_MS = 20L

    fun inFlightDelay(intervalMs: Long): Long = intervalMs.coerceAtLeast(IN_FLIGHT_POLL_MS)

    /** Screen rectangle of one green target ring. */
    data class MarkerBox(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /**
     * Owner request 2026-12-16: show the saved points as green rings while the
     * multi-clicker is active (enabled, monitoring started). Hidden while
     * positioning, with the screen off, during a call or in a payment app.
     */
    fun showTargets(input: Inputs): Boolean =
        input.config.showUi &&
            input.config.enabled &&
            input.complianceAuthorized &&
            input.premium &&
            input.monitoringRunning &&
            !input.positioning &&
            input.screenInteractive &&
            !input.phoneCallBlocks &&
            !input.secureAppActive

    /** One ring: [key] = "platform:index", [label] e.g. "U1". */
    data class Marker(val key: String, val x: Int, val y: Int, val label: String)

    fun markerKey(platform: RidePlatform?, index: Int): String = "${platform?.wireName ?: "any"}:$index"

    /**
     * Rings for the points tappable on this display, numbered within their
     * own platform (U1, U2, R1 ...). Indices are the stored ones, so a pulse
     * for point (platform, index) always finds its own ring.
     */
    fun visibleMarkers(points: List<TapPoint>, width: Int, height: Int): List<Marker> {
        val perPlatform = mutableMapOf<RidePlatform?, Int>()
        val out = mutableListOf<Marker>()
        for (p in points) {
            val index = perPlatform.getOrDefault(p.platform, 0)
            perPlatform[p.platform] = index + 1
            if (p.valid && p.savedWidth == width && p.savedHeight == height) {
                out += Marker(markerKey(p.platform, index), p.x, p.y, markerLabel(p, index + 1))
            }
        }
        return out
    }

    /** The points that can be tapped on this display (rotation guard), as screen x, y. */
    fun visibleTargets(points: List<TapPoint>, width: Int, height: Int): List<Pair<Int, Int>> =
        points
            .filter { it.valid && it.savedWidth == width && it.savedHeight == height }
            .map { it.x to it.y }

    /**
     * True when a window lies entirely inside one of ShyBlack's own green
     * rings: that window is the ring itself, never a real cover over a button.
     */
    fun isTargetMarker(left: Int, top: Int, right: Int, bottom: Int, markers: List<MarkerBox>): Boolean =
        right > left && bottom > top && markers.any {
            left >= it.left && top >= it.top && right <= it.right && bottom <= it.bottom
        }

    /** A position must lie on the display. */
    fun validPosition(x: Int, y: Int, width: Int, height: Int): Boolean =
        width > 0 && height > 0 && x in 0 until width && y in 0 until height

    /** Round-robin cursor: 1, 2, ... N, 1, ... (safe for an empty or shrunk list). */
    fun nextIndex(current: Int, size: Int): Int = if (size <= 0) 0 else (current + 1).mod(size)

    fun pointAt(points: List<TapPoint>, cursor: Int): TapPoint? =
        if (points.isEmpty()) null else points[cursor.mod(points.size)]

    fun decide(input: Inputs): Decision {
        val point = input.point
        val platform = RidePlatform.fromPackage(input.targetPackage)
        val reason = when {
            !input.config.enabled -> Reason.OFF
            !input.complianceAuthorized -> Reason.COMPLIANCE_BLOCKED
            !input.premium -> Reason.NOT_PREMIUM
            !input.monitoringRunning -> Reason.MONITORING_NOT_RUNNING
            input.positioning -> Reason.POSITIONING
            point == null || !point.valid -> Reason.NO_POSITION
            point.savedWidth != input.displayWidth || point.savedHeight != input.displayHeight ->
                Reason.DISPLAY_CHANGED
            !input.screenInteractive -> Reason.SCREEN_OFF
            input.phoneCallBlocks -> Reason.PHONE_CALL
            input.secureAppActive -> Reason.SECURE_APP
            input.shyBlackActing -> Reason.SHYBLACK_ACTING
            input.previousTapInFlight -> Reason.TAP_IN_FLIGHT
            platform == null -> Reason.NOT_RIDE_APP
            // A point set for one app never taps another app's window.
            point.platform != null && point.platform != platform -> Reason.WRONG_PLATFORM
            // Capture-only platforms (Porter) are never tapped.
            platform !in OfferAdapters.actionable -> Reason.PLATFORM_NOT_SUPPORTED
            platform !in input.enabledPlatforms -> Reason.PLATFORM_NOT_ENABLED
            !input.config.settingsFor(platform).enabled -> Reason.PLATFORM_CLICKER_OFF
            // Taps only while that app's offer card is on screen; no offer, no tap.
            platform !in input.offerPlatforms -> Reason.NO_OFFER
            countReached(input.config.settingsFor(platform), input.tapsThisOffer) -> Reason.COUNT_REACHED
            else -> Reason.TAP
        }
        return Decision(reason, platform.takeIf { reason == Reason.TAP })
    }

    /** Unlimited ignores the count; otherwise at most `count` taps per offer. */
    fun countReached(settings: PlatformSettings, tapsThisOffer: Int): Boolean =
        !settings.unlimited && tapsThisOffer >= clampCount(settings.count)

    /** Short ring label: platform initial + number, e.g. "U1", "R2". */
    fun markerLabel(point: TapPoint, numberInPlatform: Int): String =
        (point.platform?.displayName?.take(1) ?: "") + numberInPlatform

    fun tapDurationMs(platform: RidePlatform?): Long =
        if (platform == RidePlatform.UBER) UBER_TAP_DURATION_MS else TAP_DURATION_MS

    /** Plain-language status for the settings screen. */
    fun describe(reason: Reason): String = when (reason) {
        Reason.TAP -> "Tapping"
        Reason.OFF -> "Off"
        Reason.COMPLIANCE_BLOCKED -> "Blocked: real taps are disabled in this build"
        Reason.NOT_PREMIUM -> "Premium members only"
        Reason.MONITORING_NOT_RUNNING -> "Waiting: press Start monitoring"
        Reason.POSITIONING -> "Paused while you set a position"
        Reason.NO_POSITION -> "Add a tap point first"
        Reason.DISPLAY_CHANGED -> "Skipping points saved before the screen rotated; set them again"
        Reason.SCREEN_OFF -> "Paused: screen is off"
        Reason.PHONE_CALL -> "Paused: phone call"
        Reason.SECURE_APP -> "Paused: payment app protection is active"
        Reason.SHYBLACK_ACTING -> "Paused: ShyBlack is handling an offer"
        Reason.TAP_IN_FLIGHT -> "Tapping"
        Reason.NOT_RIDE_APP -> "Waiting: no point is over Rapido, Uber or Ola"
        Reason.PLATFORM_NOT_ENABLED -> "Waiting: that ride app is not enabled in ShyBlack"
        Reason.NO_OFFER -> "Waiting for an offer (no offer on screen, no tap)"
        Reason.WRONG_PLATFORM -> "Waiting: the points are not over their own app's card"
        Reason.PLATFORM_NOT_SUPPORTED -> "That app is capture only; it is never tapped"
        Reason.PLATFORM_CLICKER_OFF -> "Waiting: that app's clicker is off"
        Reason.COUNT_REACHED -> "Done: tap count reached for this offer"
    }
}
