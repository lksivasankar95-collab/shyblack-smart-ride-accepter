package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * U5 (owner instruction 2026-12-13: "uber offer bypass pannu, confirm or match
 * click pannu"). REAL DEVICE, 10:43:51: Uber Driver's landscape offer card is
 * an overlay window with no accessibility root and no package
 * (`win-large id=7253 type=3 pkg=null root=false skip=null-root`), so it was
 * never OCR'd and every landscape Uber offer was missed.
 *
 * Such a window may be OCR'd as a *provisional* Uber window when all hold:
 *  - it is an overlay (AccessibilityWindowInfo.TYPE_SYSTEM) without a root
 *    and without any package from the root or the event registry;
 *  - it is large enough to be an offer card;
 *  - Uber is enabled and Uber Driver is evidently running (one of its own
 *    windows is on screen, or it sent an accessibility event recently).
 *
 * PT1 (REAL DEVICE 2026-12-24): "recently" was 30 minutes. Uber was last in
 * front at 19:02:20; its card of 19:31:55 was read at once, its card of
 * 19:34:00 only 6.7 s later, after the driver touched the screen. A driver
 * waiting on the home screen passes 30 minutes easily, so it is now one work
 * shift. Nothing else about the rule changes.
 *
 * Provisional is not trusted: the OCR text must still pass the strict
 * [UberOrderDetectionEngine] check before anything is recorded, and only then
 * is the window id registered as Uber's (WindowPackageRegistry), which the
 * normal dispatch-time window-ownership check relies on. Rapido and Ola never
 * use this path.
 */
object UnattributedOverlayPolicy {
    /** AccessibilityWindowInfo.TYPE_SYSTEM (overlay windows such as TYPE_APPLICATION_OVERLAY). */
    const val TYPE_SYSTEM = 3
    const val UBER_RECENT_EVENT_MS = 12 * 60 * 60_000L

    fun provisionalPlatform(
        windowType: Int,
        rootAvailable: Boolean,
        packageName: String?,
        isSelf: Boolean,
        bounds: WindowRect?,
        enabledPlatforms: Set<RidePlatform>,
        uberWindowOnScreen: Boolean,
        sinceUberEventMs: Long?,
        minWidth: Int = OcrTargetSelector.MIN_WIDTH_PX,
        minHeight: Int = OcrTargetSelector.MIN_HEIGHT_PX,
    ): RidePlatform? {
        if (isSelf || rootAvailable || packageName != null) return null
        if (windowType != TYPE_SYSTEM) return null
        if (bounds == null || bounds.width < minWidth || bounds.height < minHeight) return null
        if (RidePlatform.UBER !in enabledPlatforms) return null
        val uberRunning = uberWindowOnScreen ||
            (sinceUberEventMs != null && sinceUberEventMs in 0L..UBER_RECENT_EVENT_MS)
        return if (uberRunning) RidePlatform.UBER else null
    }

    val UBER_PACKAGE: String = RidePlatform.UBER.packageNames.first()
}
