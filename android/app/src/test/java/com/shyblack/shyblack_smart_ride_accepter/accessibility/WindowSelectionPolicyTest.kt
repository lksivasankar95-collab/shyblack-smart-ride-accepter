package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowSelectionPolicyTest {
    private fun candidate(
        id: Int,
        width: Int,
        height: Int,
        root: Boolean = true,
        self: Boolean = false,
        platform: RidePlatform? = RidePlatform.UBER,
    ): WindowCandidate = WindowCandidate(
        windowId = id,
        windowType = 1,
        packageName = "com.ubercab.driver",
        platform = platform,
        bounds = WindowRect(0, 0, width, height),
        rootAvailable = root,
        textLength = 0,
        isSelf = self,
    )

    @Test
    fun selectsLargeNullRootOverlay() {
        val display = WindowRect(0, 0, 1080, 2400)
        val plan = OcrTargetSelector.select(
            listOf(candidate(7, 1000, 600, root = false)),
            display,
        )

        assertNotNull(plan)
        assertEquals("large-window", plan?.source)
        assertEquals(7, plan?.candidateWindowId)
        assertEquals(false, plan?.candidateRootAvailable)
        assertEquals(RidePlatform.UBER, plan?.platform)
        assertEquals("com.ubercab.driver", plan?.packageName)
    }

    @Test
    fun failsClosedWhenOnlyThe131BubbleExists() {
        val display = WindowRect(0, 0, 1080, 2400)
        val plan = OcrTargetSelector.select(
            listOf(candidate(9, 131, 131, root = false)),
            display,
        )

        assertNull(plan)
    }

    @Test
    fun trimsFullScreenWindowToBottomBand() {
        val display = WindowRect(0, 0, 1080, 2000)
        val plan = OcrTargetSelector.select(
            listOf(candidate(3, 1080, 2000)),
            display,
        )

        assertNotNull(plan)
        assertEquals(3, plan?.candidateWindowId)
        assertEquals(900, plan?.crop?.top)
        assertEquals(2000, plan?.crop?.bottom)
        assertEquals(1100, plan?.crop?.height)
    }

    @Test
    fun picksLargestUsableWindow() {
        val display = WindowRect(0, 0, 1080, 2400)
        val plan = OcrTargetSelector.select(
            listOf(
                candidate(1, 400, 200),
                candidate(2, 1000, 700),
                candidate(3, 600, 300),
            ),
            display,
        )

        assertEquals(2, plan?.candidateWindowId)
    }

    @Test
    fun excludesSelfAndReturnsItAsMask() {
        val display = WindowRect(0, 0, 1080, 2400)
        val plan = OcrTargetSelector.select(
            listOf(
                candidate(1, 1080, 2400, self = true, platform = null),
                candidate(2, 1000, 600),
            ),
            display,
        )

        assertEquals(2, plan?.candidateWindowId)
        assertEquals(1, plan?.masks?.size)
        assertEquals(WindowRect(0, 0, 1000, 600), plan?.masks?.first())
    }

    @Test
    fun clipsSelfMaskToCrop() {
        val display = WindowRect(0, 0, 1080, 2400)
        val self = WindowCandidate(
            windowId = 1,
            windowType = 1,
            packageName = "com.shyblack.app",
            platform = null,
            bounds = WindowRect(0, 2000, 400, 2400),
            rootAvailable = true,
            textLength = -1,
            isSelf = true,
        )
        val plan = OcrTargetSelector.select(
            listOf(self, candidate(2, 1080, 2400)),
            display,
        )

        assertEquals("large-window", plan?.source)
        assertEquals(1, plan?.masks?.size)
        assertEquals(WindowRect(0, 2000, 400, 2400), plan?.masks?.first())
    }

    @Test
    fun returnsNullWhenNothingUsableAndNoDisplay() {
        val plan = OcrTargetSelector.select(
            listOf(candidate(9, 131, 131, root = false)),
            null,
        )
        assertNull(plan)
    }

    @Test
    fun bottomBandClampsFraction() {
        val rect = WindowRect(0, 0, 100, 100)
        assertEquals(WindowRect(0, 90, 100, 100), rect.bottomBand(0f))
        assertEquals(rect, rect.bottomBand(5f))
        assertTrue(rect.bottomBand(0.5f).height == 50)
    }
}
