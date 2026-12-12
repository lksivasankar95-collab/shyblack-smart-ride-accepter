package com.shyblack.shyblack_smart_ride_accepter.service

/**
 * Explicit monitoring capability state (all-app/background project,
 * 2026-12-12). Pure; inputs are read by the caller from Android APIs.
 *
 * MONITORING_ACTIVE is returned only when every component needed for
 * detection is actually present: monitoring intent RUNNING, the
 * AccessibilityService *bound in this process* (not merely enabled in
 * Settings), the foreground service heartbeat fresh, the screen on and
 * unlocked, notifications allowed and no capability restriction.
 *
 * Detection only; this state never authorizes any action.
 */
object MonitoringCapabilityPolicy {
    enum class State {
        MONITORING_ACTIVE,
        MONITORING_PAUSED,
        ACCESSIBILITY_DISABLED,
        PERMISSION_MISSING,
        SERVICE_STOPPED,
        PROCESS_RESTARTING,
        SCREEN_LOCKED,
        SCREEN_OFF,
        CAPABILITY_RESTRICTED,
        MONITORING_ERROR,
    }

    data class Inputs(
        /** Raw monitoring intent (DetectionStore.status()). */
        val intentStatus: String,
        /** MonitoringStatusPolicy.effective(...) (heartbeat-aware). */
        val effectiveStatus: String,
        val accessibilityEnabledInSettings: Boolean,
        /** ShyBlackAccessibilityService instance exists in this process. */
        val accessibilityBound: Boolean,
        val foregroundServiceAlive: Boolean,
        val paymentProtectionActive: Boolean,
        val notificationsEnabled: Boolean,
        val screenInteractive: Boolean,
        val keyguardLocked: Boolean,
        val batteryOptimizationIgnored: Boolean,
        val backgroundRestricted: Boolean,
        /** takeScreenshot()/OCR fallback needs API 30+. */
        val ocrSupported: Boolean,
        val enabledPlatformCount: Int,
    )

    data class Result(
        val state: State,
        val reason: String,
        /** Every condition found, most severe first; the state is issues[0]. */
        val issues: List<String>,
    ) {
        val active: Boolean get() = state == State.MONITORING_ACTIVE
    }

    fun resolve(input: Inputs): Result {
        val found = mutableListOf<Pair<State, String>>()
        val intent = input.intentStatus
        if (input.effectiveStatus == MonitoringStatusPolicy.ERROR) {
            found += State.MONITORING_ERROR to "monitoring_start_failed"
        }
        if (intent == MonitoringStatusPolicy.STOPPED) {
            found += State.SERVICE_STOPPED to "monitoring_stopped_by_user"
        }
        if (intent == MonitoringStatusPolicy.PAUSED) {
            found += State.MONITORING_PAUSED to "monitoring_paused_by_user"
        }
        if (input.paymentProtectionActive) {
            found += State.MONITORING_PAUSED to "payment_protection_active"
        }
        if (!input.accessibilityEnabledInSettings) {
            found += State.ACCESSIBILITY_DISABLED to "accessibility_service_disabled"
        } else if (!input.accessibilityBound) {
            // Enabled in Settings but no live instance: the OS has not (re)bound
            // it yet, or an OEM/UiAutomation session suspended it.
            found += State.PROCESS_RESTARTING to "accessibility_enabled_not_bound"
        }
        if (intent == MonitoringStatusPolicy.STARTING) {
            found += State.PROCESS_RESTARTING to "monitoring_starting"
        }
        if (!input.screenInteractive) {
            found += State.SCREEN_OFF to "screen_off"
        } else if (input.keyguardLocked) {
            found += State.SCREEN_LOCKED to "keyguard_locked"
        }
        if (intent == MonitoringStatusPolicy.RUNNING && !input.foregroundServiceAlive) {
            // The heartbeat is a main-looper Handler and pauses while the CPU
            // sleeps, so with the screen off a stale heartbeat is expected and
            // is recorded as an issue under SCREEN_OFF, not as a stopped service.
            found += if (input.screenInteractive) {
                State.SERVICE_STOPPED to "foreground_service_not_running"
            } else {
                State.SCREEN_OFF to "foreground_heartbeat_stale_screen_off"
            }
        }
        if (!input.notificationsEnabled) {
            found += State.PERMISSION_MISSING to "notifications_disabled"
        }
        if (input.enabledPlatformCount <= 0) {
            found += State.CAPABILITY_RESTRICTED to "no_platform_enabled"
        }
        if (input.backgroundRestricted) {
            found += State.CAPABILITY_RESTRICTED to "background_restricted"
        }
        if (!input.batteryOptimizationIgnored) {
            found += State.CAPABILITY_RESTRICTED to "battery_optimization_active"
        }
        if (!input.ocrSupported) {
            found += State.CAPABILITY_RESTRICTED to "ocr_unavailable_api_below_30"
        }
        val ordered = found.sortedBy { PRECEDENCE.indexOf(it.first) }
        val top = ordered.firstOrNull() ?: (State.MONITORING_ACTIVE to "all_components_running")
        return Result(top.first, top.second, ordered.map { it.second })
    }

    /** Most severe first. User intent wins over transient conditions. */
    private val PRECEDENCE = listOf(
        State.MONITORING_ERROR,
        State.SERVICE_STOPPED,
        State.MONITORING_PAUSED,
        State.ACCESSIBILITY_DISABLED,
        State.PROCESS_RESTARTING,
        State.SCREEN_OFF,
        State.SCREEN_LOCKED,
        State.PERMISSION_MISSING,
        State.CAPABILITY_RESTRICTED,
        State.MONITORING_ACTIVE,
    )
}
