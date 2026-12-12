package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Decides whether a visible accessibility window belongs to a monitored ride
 * platform and is safe to inspect, regardless of which app currently owns the
 * foreground.
 *
 * This is the fix for Home Screen / other-app detection. A ride offer overlay
 * can be present in [android.accessibilityservice.AccessibilityService.getWindows]
 * while the launcher, WhatsApp, Chrome, YouTube, the dialer or any other normal
 * app is the active window. The previous pipeline discarded every such window
 * because it only accepted the active package or the event package.
 *
 * Attribution is always derived from the window's own package name. Launcher,
 * System UI and unrelated app content is never relabelled as a ride platform.
 */
object WindowInspectionPolicy {
    const val MIN_WINDOW_WIDTH_PX = 300
    const val MIN_WINDOW_HEIGHT_PX = 120

    /**
     * Why a window was or was not inspected. Engineering recovery 2026-12-12:
     * every rejection used to be logged as "not-visible-ride-window". Device
     * logs showed ~3,600 such lines per session, almost all of them the Uber
     * and Rapido floating bubbles (131x131 / 210x210 px, no text), which are
     * correctly ignored. The single label made that look like a detection
     * failure and hid the rare real cases (a ride window with no bounds).
     */
    enum class Verdict(val wire: String, val inspect: Boolean) {
        ACTIVE_WINDOW("active-window", true),
        EVENT_WINDOW("event-window", true),
        VISIBLE_OVERLAY("visible-overlay", true),
        NO_PACKAGE("no-package", false),
        NOT_RIDE_PLATFORM("not-ride-platform", false),
        PLATFORM_DISABLED("platform-disabled", false),
        PACKAGE_MISMATCH("package-mismatch", false),
        NO_BOUNDS("no-bounds", false),
        TOO_SMALL("small-ride-window", false),
        OFF_SCREEN("off-screen", false),
    }

    fun decide(
        packageName: String?,
        platform: RidePlatform?,
        activePackage: String?,
        eventPackage: String?,
        trigger: String,
        enabledPlatforms: Set<RidePlatform>,
        bounds: WindowRect?,
        display: WindowRect?,
        minWidth: Int = MIN_WINDOW_WIDTH_PX,
        minHeight: Int = MIN_WINDOW_HEIGHT_PX,
    ): Verdict {
        if (packageName.isNullOrBlank()) return Verdict.NO_PACKAGE
        if (platform == null) return Verdict.NOT_RIDE_PLATFORM
        if (platform !in enabledPlatforms) return Verdict.PLATFORM_DISABLED
        // Never trust window titles or the focused app. The package must map to
        // the same platform we are about to attribute the content to.
        if (RidePlatform.fromPackage(packageName) != platform) return Verdict.PACKAGE_MISMATCH
        if (packageName == activePackage) return Verdict.ACTIVE_WINDOW
        if (trigger != "periodic" && packageName == eventPackage) return Verdict.EVENT_WINDOW
        if (bounds == null) return Verdict.NO_BOUNDS
        if (bounds.width < minWidth || bounds.height < minHeight) return Verdict.TOO_SMALL
        if (display == null) return Verdict.VISIBLE_OVERLAY
        val visible = bounds.intersect(display) ?: return Verdict.OFF_SCREEN
        return if (visible.width >= minWidth && visible.height >= minHeight) {
            Verdict.VISIBLE_OVERLAY
        } else {
            Verdict.OFF_SCREEN
        }
    }

    fun shouldInspect(
        packageName: String?,
        platform: RidePlatform?,
        activePackage: String?,
        eventPackage: String?,
        trigger: String,
        enabledPlatforms: Set<RidePlatform>,
        bounds: WindowRect?,
        display: WindowRect?,
        minWidth: Int = MIN_WINDOW_WIDTH_PX,
        minHeight: Int = MIN_WINDOW_HEIGHT_PX,
    ): Boolean = decide(
        packageName, platform, activePackage, eventPackage, trigger,
        enabledPlatforms, bounds, display, minWidth, minHeight,
    ).inspect

    fun isVisibleRideWindow(
        bounds: WindowRect?,
        display: WindowRect?,
        minWidth: Int = MIN_WINDOW_WIDTH_PX,
        minHeight: Int = MIN_WINDOW_HEIGHT_PX,
    ): Boolean {
        if (bounds == null) return false
        if (bounds.width < minWidth || bounds.height < minHeight) return false
        if (display == null) return true
        val visible = bounds.intersect(display) ?: return false
        return visible.width >= minWidth && visible.height >= minHeight
    }

    /**
     * Keeps only OCR candidates that are verifiably attributed to an enabled
     * ride platform. The active foreground package is deliberately not part of
     * this filter: a visible Uber overlay must remain inspectable over Home or
     * any other app.
     */
    fun ocrCandidates(
        candidates: List<WindowCandidate>,
        enabledPlatforms: Set<RidePlatform>,
    ): List<WindowCandidate> = candidates.filter { candidate ->
        val platform = candidate.platform ?: return@filter false
        val packageName = candidate.packageName ?: return@filter false
        platform in enabledPlatforms &&
            RidePlatform.fromPackage(packageName) == platform
    }
}
