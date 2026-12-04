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
    ): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (platform == null || platform !in enabledPlatforms) return false
        // Never trust window titles or the focused app. The package must map to
        // the same platform we are about to attribute the content to.
        if (RidePlatform.fromPackage(packageName) != platform) return false
        if (packageName == activePackage) return true
        if (trigger != "periodic" && packageName == eventPackage) return true
        return isVisibleRideWindow(bounds, display, minWidth, minHeight)
    }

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
