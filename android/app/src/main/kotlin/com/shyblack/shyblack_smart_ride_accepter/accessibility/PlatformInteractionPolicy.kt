package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Fix 3 (per-platform interaction mode).
 *
 * MANUAL: ShyBlack detects, filters and highlights the real accept control;
 * the driver taps. AUTO: ShyBlack dispatches one verified interaction.
 *
 * Uber is fixed to MANUAL. REAL DEVICE 2026-12-11: 11/11 settled
 * accessibility taps were delivered to Uber's offer window (input_interaction)
 * and ignored; the only routes around that are bypasses (false
 * isAccessibilityTool, faked touches, injection), which ShyBlack never uses.
 * See reports/UBER_INPUT_INVESTIGATION and reports/INDUSTRY_BENCHMARK.
 *
 * Rapido and Ola stay MANUAL unless the driver enables automatic acceptance
 * through the confirmed Settings dialog (production flag, default OFF).
 *
 * 2026-12-12: while [ComplianceGate] is off (no platform authorization) EVERY
 * platform is MANUAL-only, whatever the production flag says.
 *
 * 2026-12-13 (owner instruction): no platform is manual-only any more. With
 * the gate on and the confirmed switch ON, Rapido, Uber and Ola offers that
 * pass every filter are tapped. Uber: every earlier accessibility tap (17/17)
 * was ignored by Uber; that is expected to continue, and no bypass is used.
 */
object PlatformInteractionPolicy {
    enum class Mode(val wireName: String) { AUTO("auto"), MANUAL("manual") }

    val MANUAL_ONLY: Set<RidePlatform> = emptySet()

    fun autoSupported(
        platform: RidePlatform,
        complianceAuthorized: Boolean = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
    ): Boolean = complianceAuthorized && platform !in MANUAL_ONLY &&
        // 2026-12-16: a capture-only platform (Porter, selectors not yet
        // written from real captures) is never AUTO, whatever the flags say.
        !OfferAdapters.isCaptureOnly(platform)

    /** The production auto-accept flag as it applies to [platform]. */
    fun productionEnabledFor(
        platform: RidePlatform,
        productionEnabled: Boolean,
        complianceAuthorized: Boolean = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
    ): Boolean = productionEnabled && autoSupported(platform, complianceAuthorized)

    fun mode(
        platform: RidePlatform,
        productionEnabled: Boolean,
        testMode: Boolean,
        complianceAuthorized: Boolean = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
    ): Mode =
        if (!testMode && productionEnabledFor(platform, productionEnabled, complianceAuthorized)) {
            Mode.AUTO
        } else {
            Mode.MANUAL
        }

    /**
     * Fix 4: highlight the real control for the driver when the offer passes
     * every filter (fare, readable pickup within limit, not expired, not a
     * duplicate) but no real interaction will be dispatched for it.
     */
    fun shouldHighlightForDriver(
        testMode: Boolean,
        passesAllFilters: Boolean,
        realDispatch: Boolean,
        hasTarget: Boolean,
    ): Boolean = !testMode && passesAllFilters && !realDispatch && hasTarget
}
