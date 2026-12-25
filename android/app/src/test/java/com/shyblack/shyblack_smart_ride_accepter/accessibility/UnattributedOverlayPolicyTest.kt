package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * U5. Replays the REAL DEVICE diagnostic of 10:43:51:
 * `win-large id=7253 type=3 pkg=null bounds=Rect(115, 0 - 2400, 1080) root=false`.
 * UNIT; synthetic inputs.
 */
class UnattributedOverlayPolicyTest {
    private val live = WindowRect(115, 0, 2400, 1080)
    private val both = setOf(RidePlatform.RAPIDO, RidePlatform.UBER)

    private fun decide(
        type: Int = UnattributedOverlayPolicy.TYPE_SYSTEM,
        root: Boolean = false,
        pkg: String? = null,
        self: Boolean = false,
        bounds: WindowRect? = live,
        enabled: Set<RidePlatform> = both,
        uberOnScreen: Boolean = true,
        sinceUberEventMs: Long? = null,
    ) = UnattributedOverlayPolicy.provisionalPlatform(
        type, root, pkg, self, bounds, enabled, uberOnScreen, sinceUberEventMs,
    )

    @Test
    fun liveLandscapeUberCardBecomesAProvisionalUberWindow() {
        assertEquals(RidePlatform.UBER, decide())
        assertEquals(RidePlatform.UBER, decide(uberOnScreen = false, sinceUberEventMs = 60_000L))
    }

    @Test
    fun onlyRootlessPackagelessOverlays() {
        assertNull(decide(root = true))
        assertNull(decide(pkg = "com.example.chat"))
        assertNull(decide(pkg = UnattributedOverlayPolicy.UBER_PACKAGE)) // already attributed: normal path
        assertNull(decide(type = 1)) // TYPE_APPLICATION
        assertNull(decide(self = true))
        assertNull(decide(bounds = WindowRect(0, 0, 131, 131))) // floating bubble
        assertNull(decide(bounds = null))
    }

    @Test
    fun onlyWhenUberIsEnabledAndRunning() {
        assertNull(decide(enabled = setOf(RidePlatform.RAPIDO)))
        assertNull(decide(uberOnScreen = false, sinceUberEventMs = null))
        assertNull(decide(uberOnScreen = false, sinceUberEventMs = UnattributedOverlayPolicy.UBER_RECENT_EVENT_MS + 1))
    }

    /** PT1: Uber last in front 19:02:20; cards at 19:31:55 (read) and 19:34:00 (missed until a touch). */
    @Test
    fun aDriverWaitingOverHalfAnHourStillGetsTheCardRead() {
        val minute = 60_000L
        assertEquals(RidePlatform.UBER, decide(uberOnScreen = false, sinceUberEventMs = 29 * minute))
        assertEquals(RidePlatform.UBER, decide(uberOnScreen = false, sinceUberEventMs = 32 * minute))
        assertNull(decide(uberOnScreen = false, sinceUberEventMs = 13 * 60 * minute))
    }

    @Test
    fun provisionalWindowsUseTheDriverPackageOnly() {
        assertEquals("com.ubercab.driver", UnattributedOverlayPolicy.UBER_PACKAGE)
        assertEquals(RidePlatform.UBER, RidePlatform.fromPackage(UnattributedOverlayPolicy.UBER_PACKAGE))
    }

    @Test
    fun liveLandscapeCardIsSelectedForOcrWithItsFareRow() {
        val candidate = WindowCandidate(
            windowId = 7253, windowType = 3, packageName = UnattributedOverlayPolicy.UBER_PACKAGE,
            platform = RidePlatform.UBER, bounds = live, rootAvailable = false, textLength = -1, isSelf = false,
        )
        val plan = OcrTargetSelector.select(listOf(candidate), WindowRect(0, 0, 2400, 1080))!!
        assertEquals(live, plan.crop)
        assertEquals(RidePlatform.UBER, plan.platform)
        // Fare "₹129.71" was drawn at about y=490 in the 10:34 screenshot.
        assertTrue(plan.crop.top <= 450)
    }
}
