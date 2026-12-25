package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Snapshot of one currently visible accessibility window, used only for the
 * final pre-dispatch freshness check.
 */
data class DispatchWindow(
    val windowId: Int,
    val packageName: String?,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val layer: Int = 0,
) {
    fun contains(x: Int, y: Int): Boolean =
        x >= left && x < right && y >= top && y < bottom

    fun sameBounds(other: DispatchWindow): Boolean =
        left == other.left && top == other.top &&
            right == other.right && bottom == other.bottom
}

/**
 * Final safety checks that run immediately before a real platform action.
 *
 * Detection-time authorization is not enough: the driver can pause monitoring,
 * open a protected payment app, switch ride platforms or disable production
 * auto accept between the detection and the tap. The dispatch boundary must
 * re-validate all of it and must also prove that the original target is still
 * on screen, otherwise a stale OCR coordinate could tap an unrelated control.
 */
object DispatchAuthorizationPolicy {
    fun isAuthorized(
        monitoringActive: Boolean,
        secureAppActive: Boolean,
        upiProtectionActive: Boolean,
        testMode: Boolean,
        testRealActionsAllowed: Boolean,
        productionEnabled: Boolean,
        /**
         * Backend-verified paid subscription + valid device session, proved by
         * a fresh signed token ([com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate]).
         * Required (no default) so no caller can forget it.
         */
        entitlementValid: Boolean,
        complianceAuthorized: Boolean = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
    ): Boolean {
        if (!complianceAuthorized) return false
        if (!entitlementValid) return false
        if (!monitoringActive) return false
        if (secureAppActive || upiProtectionActive) return false
        return AutoAcceptPolicy.realActionsAuthorized(
            testMode = testMode,
            testRealActionsAllowed = testRealActionsAllowed,
            productionEnabled = productionEnabled,
            complianceAuthorized = complianceAuthorized,
        )
    }

    fun nodeMatchesPlatform(nodePackage: String?, platform: RidePlatform): Boolean =
        RidePlatform.fromPackage(nodePackage) == platform

    /**
     * The foreground ride platform must never be a different platform than the
     * one that produced the offer. Unrelated foreground apps (launcher, dialer,
     * an overlay owner) are allowed because ride offer overlays can float above
     * them; the window-bound check below still proves the target is visible.
     */
    fun foregroundConflicts(activePackage: String?, platform: RidePlatform): Boolean {
        val activePlatform = RidePlatform.fromPackage(activePackage) ?: return false
        // A capture-only app (Porter, Namma Yatri, inDrive) in the foreground
        // is treated like any other non-ride app, as before it was known.
        if (OfferAdapters.isCaptureOnly(activePlatform)) return false
        return activePlatform != platform
    }

    /**
     * MC1 (REAL DEVICE 2026-12-25, moto g45, 1.0.55): 7 of 45 eligible offers
     * were floating cards on top of ANOTHER ride app and were never tapped.
     * Used only after [foregroundConflicts]: the tap may continue when the
     * offer's own window is the topmost one at the button and the app behind
     * it is not showing a trip. Anything not proven keeps the block.
     */
    fun offerCardOnTop(
        windows: List<DispatchWindow>,
        platform: RidePlatform,
        offerWindowId: Int,
        x: Int,
        y: Int,
        activePackage: String?,
        activeScreen: String?,
    ): Boolean {
        if (offerWindowId <= 0 || !mayTapOver(activePackage, activeScreen)) return false
        val top = windows.filter { it.contains(x, y) }.maxByOrNull { it.layer } ?: return false
        return top.windowId == offerWindowId && RidePlatform.fromPackage(top.packageName) == platform
    }

    /** Trip screens seen on real phones. Rapido and Ola: an unknown screen counts as a trip. */
    private fun mayTapOver(activePackage: String?, activeScreen: String?): Boolean =
        when (RidePlatform.fromPackage(activePackage)) {
            // One activity for everything, so a trip cannot be told apart.
            RidePlatform.UBER -> true
            RidePlatform.RAPIDO, RidePlatform.OLA -> activeScreen != null &&
                TRIP_SCREENS.none { activeScreen.endsWith(it) }
            else -> false
        }

    private val TRIP_SCREENS = listOf("InOrderActivity", "BookingBaseActivity")

    /**
     * Verifies that the OCR gesture target still belongs to a visible window of
     * the same platform. When the original window id is still present, its
     * bounds must also still contain the target point.
     */
    fun gestureWindowStillPresent(
        windows: List<DispatchWindow>,
        platform: RidePlatform,
        targetWindowId: Int,
        x: Int,
        y: Int,
    ): Boolean {
        // The topmost window at the tap point must be the same ride platform.
        // This prevents tapping the offer through a call, payment sheet, system
        // dialog or another ride app that has since covered it.
        val covering = windows
            .filter { it.contains(x, y) }
            .maxByOrNull { it.layer }
            ?: return false
        if (RidePlatform.fromPackage(covering.packageName) != platform) {
            return false
        }
        val attributed = windows.filter { window ->
            RidePlatform.fromPackage(window.packageName) == platform &&
                window.right > window.left &&
                window.bottom > window.top
        }
        if (attributed.isEmpty()) return false
        if (targetWindowId > 0) {
            val original = attributed.firstOrNull { it.windowId == targetWindowId }
            if (original != null) return original.contains(x, y)
        }
        return attributed.any { it.contains(x, y) }
    }
}
