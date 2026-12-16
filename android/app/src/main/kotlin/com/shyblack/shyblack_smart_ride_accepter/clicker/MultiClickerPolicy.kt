package com.shyblack.shyblack_smart_ride_accepter.clicker

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Multi-clicker (owner request 2026-12-16): while monitoring is RUNNING,
 * tap one driver-chosen screen position every [Config.intervalMs], with no
 * count limit, until the driver presses Pause/Stop.
 *
 * Pure, so every gate is JVM unit-tested. The tap is the same accessibility
 * gesture ShyBlack already uses (no injection, no disguised input). The
 * existing safety layers still apply to every single tap:
 *  - off by default; enabling needs the confirmed dialog; forced off after
 *    reboot / app update (like auto-accept, M6);
 *  - ComplianceGate must authorize real platform actions;
 *  - never during a phone call, while UPI / secure-app protection is active,
 *    or with the screen off;
 *  - only when the window under the target belongs to an ENABLED ride
 *    platform (never the notification shade, keyboard, ShyBlack, payment or
 *    any other app);
 *  - never while ShyBlack itself is acting on an offer;
 *  - never after a rotation / resolution change since the position was set.
 */
object MultiClickerPolicy {
    const val MIN_INTERVAL_MS = 300L
    const val MAX_INTERVAL_MS = 10_000L
    const val DEFAULT_INTERVAL_MS = 1_000L

    /** Normal single-finger tap; Uber gets the same 300 ms press as auto-accept (U9). */
    const val TAP_DURATION_MS = 100L
    const val UBER_TAP_DURATION_MS = 300L

    data class Config(
        val enabled: Boolean = false,
        val x: Int = NO_POSITION,
        val y: Int = NO_POSITION,
        /** Display size when the position was set (rotation / resolution guard). */
        val savedWidth: Int = 0,
        val savedHeight: Int = 0,
        val intervalMs: Long = DEFAULT_INTERVAL_MS,
    ) {
        val hasPosition: Boolean get() = x >= 0 && y >= 0 && savedWidth > 0 && savedHeight > 0
    }

    data class Inputs(
        val config: Config,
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
        /** Package of the topmost non-ShyBlack window containing the target; null = unknown. */
        val targetPackage: String?,
        val enabledPlatforms: Set<RidePlatform>,
    )

    enum class Reason(val wireName: String) {
        TAP("tap"),
        OFF("off"),
        COMPLIANCE_BLOCKED("compliance_blocked"),
        MONITORING_NOT_RUNNING("monitoring_not_running"),
        POSITIONING("positioning"),
        NO_POSITION("no_position"),
        DISPLAY_CHANGED("display_changed"),
        SCREEN_OFF("screen_off"),
        PHONE_CALL("phone_call"),
        SECURE_APP("secure_app"),
        SHYBLACK_ACTING("shyblack_acting"),
        TAP_IN_FLIGHT("tap_in_flight"),
        NOT_RIDE_APP("not_ride_app"),
        PLATFORM_NOT_ENABLED("platform_not_enabled"),
    }

    data class Decision(val reason: Reason, val platform: RidePlatform? = null) {
        val tap: Boolean get() = reason == Reason.TAP
    }

    fun clampInterval(ms: Long): Long = ms.coerceIn(MIN_INTERVAL_MS, MAX_INTERVAL_MS)

    /** Manual X/Y entry must lie on the current display. */
    fun validPosition(x: Int, y: Int, width: Int, height: Int): Boolean =
        width > 0 && height > 0 && x in 0 until width && y in 0 until height

    fun decide(input: Inputs): Decision {
        val config = input.config
        val platform = RidePlatform.fromPackage(input.targetPackage)
        val reason = when {
            !config.enabled -> Reason.OFF
            !input.complianceAuthorized -> Reason.COMPLIANCE_BLOCKED
            !input.monitoringRunning -> Reason.MONITORING_NOT_RUNNING
            input.positioning -> Reason.POSITIONING
            !config.hasPosition -> Reason.NO_POSITION
            config.savedWidth != input.displayWidth || config.savedHeight != input.displayHeight ->
                Reason.DISPLAY_CHANGED
            !input.screenInteractive -> Reason.SCREEN_OFF
            input.phoneCallBlocks -> Reason.PHONE_CALL
            input.secureAppActive -> Reason.SECURE_APP
            input.shyBlackActing -> Reason.SHYBLACK_ACTING
            input.previousTapInFlight -> Reason.TAP_IN_FLIGHT
            platform == null -> Reason.NOT_RIDE_APP
            platform !in input.enabledPlatforms -> Reason.PLATFORM_NOT_ENABLED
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
        Reason.MONITORING_NOT_RUNNING -> "Waiting: press Start monitoring"
        Reason.POSITIONING -> "Paused while you set the position"
        Reason.NO_POSITION -> "Set a tap position first"
        Reason.DISPLAY_CHANGED -> "Paused: screen rotated or resolution changed; set the position again"
        Reason.SCREEN_OFF -> "Paused: screen is off"
        Reason.PHONE_CALL -> "Paused: phone call"
        Reason.SECURE_APP -> "Paused: payment app protection is active"
        Reason.SHYBLACK_ACTING -> "Paused: ShyBlack is handling an offer"
        Reason.TAP_IN_FLIGHT -> "Tapping"
        Reason.NOT_RIDE_APP -> "Paused: the target is not over Rapido, Uber or Ola"
        Reason.PLATFORM_NOT_ENABLED -> "Paused: that ride app is not enabled in ShyBlack"
    }

    const val NO_POSITION = -1
}
