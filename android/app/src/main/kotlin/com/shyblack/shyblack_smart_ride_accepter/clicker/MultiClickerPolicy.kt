package com.shyblack.shyblack_smart_ride_accepter.clicker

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

    /** One tap position, with the display size it was set on (rotation guard). */
    data class TapPoint(val x: Int, val y: Int, val savedWidth: Int, val savedHeight: Int) {
        val valid: Boolean get() = validPosition(x, y, savedWidth, savedHeight)
    }

    data class Config(
        val enabled: Boolean = false,
        val points: List<TapPoint> = emptyList(),
        val intervalMs: Long = DEFAULT_INTERVAL_MS,
    )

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
        input.config.enabled &&
            input.complianceAuthorized &&
            input.premium &&
            input.monitoringRunning &&
            !input.positioning &&
            input.screenInteractive &&
            !input.phoneCallBlocks &&
            !input.secureAppActive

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
            platform !in input.enabledPlatforms -> Reason.PLATFORM_NOT_ENABLED
            // Taps only while that app's offer card is on screen; no offer, no tap.
            platform !in input.offerPlatforms -> Reason.NO_OFFER
            else -> Reason.TAP
        }
        return Decision(reason, platform.takeIf { reason == Reason.TAP })
    }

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
    }
}
