package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.accessibility.MatchButtonBounds.Box
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UNIT (synthetic pixel grids, not live evidence). Geometry mirrors the Uber card
 * seen on the device: dark card, light Match bar split by the timer into two grey
 * shades, dark "Match" text in the middle.
 */
class MatchButtonBoundsTest {
    private val w = 1080
    private val h = 900
    private val button = Box(66, 730, 1014, 826)
    private val label = Box(495, 760, 585, 798)

    private fun card(
        timerSplitX: Int = 700,
        extra: (Int, Int) -> Int? = { _, _ -> null },
    ): (Int, Int) -> Int = { x, y ->
        extra(x, y) ?: when {
            x in label.left until label.right && y in label.top until label.bottom && (x / 4) % 2 == 0 -> 0x20
            x in button.left until button.right && y in button.top until button.bottom ->
                if (x < timerSplitX) 0xE0 else 0xBF
            else -> 0x22
        }
    }

    @Test
    fun `finds the whole two shade match bar from the label`() {
        assertEquals(button, MatchButtonBounds.detect(w, h, label, card()))
    }

    @Test
    fun `timer split anywhere still gives the full button`() {
        listOf(100, 540, 1000).forEach { split ->
            assertEquals(button, MatchButtonBounds.detect(w, h, label, card(timerSplitX = split)))
        }
    }

    @Test
    fun `antialiased one pixel seam inside the button is tolerated`() {
        val seam = card { x, y -> if (x == 300 && y in button.top until button.bottom) 0x70 else null }
        assertEquals(button, MatchButtonBounds.detect(w, h, label, seam))
    }

    @Test
    fun `real device proportions - tight 87x22 label in a 948x115 button`() {
        // Measured on the genuine 07:47 Uber frame (y shifted into this grid).
        val realButton = Box(66, 700, 1014, 815)
        val realLabel = Box(497, 746, 584, 768)
        val grid: (Int, Int) -> Int = { x, y ->
            when {
                x in realLabel.left until realLabel.right && y in realLabel.top until realLabel.bottom &&
                    (x / 3) % 2 == 0 -> 0x18
                x in realButton.left until realButton.right && y in realButton.top until realButton.bottom ->
                    if (x < 804) 0xDE else 0xB8
                else -> 0x1E
            }
        }
        assertEquals(realButton, MatchButtonBounds.detect(w, h, realLabel, grid))
    }

    @Test
    fun `label on a dark background gives no button`() {
        val dark: (Int, Int) -> Int = { _, _ -> 0x22 }
        assertNull(MatchButtonBounds.detect(w, h, label, dark))
    }

    @Test
    fun `light element above separated by the dark card is not merged`() {
        val withChip = card { x, y -> if (y in 600 until 724 && x in 66 until 1014) 0xE0 else null }
        assertEquals(button, MatchButtonBounds.detect(w, h, label, withChip))
    }

    @Test
    fun `implausibly tall light area is rejected`() {
        val tall = card { x, y -> if (x in 66 until 1014 && y in 300 until 900) 0xE0 else null }
        assertNull(MatchButtonBounds.detect(w, h, label, tall))
    }

    @Test
    fun `label touching the crop edge gives no button`() {
        assertNull(MatchButtonBounds.detect(w, h, Box(0, 760, 90, 798), card()))
    }

    @Test
    fun `indicator window wraps the box with a centred stroke`() {
        assertEquals(Box(64, 728, 1016, 828), TargetIndicatorGeometry.windowRect(button, 4))
    }

    @Test
    fun `only the indicator box window is exempt from self masking`() {
        val win = TargetIndicatorGeometry.windowRect(button, 8)
        assertTrue(TargetIndicatorGeometry.isIndicatorWindow(win.left + 1, win.top, win.right, win.bottom - 2, win))
        assertFalse(TargetIndicatorGeometry.isIndicatorWindow(37, 310, 465, 545, win))
        assertFalse(TargetIndicatorGeometry.isIndicatorWindow(win.left, win.top, win.right, win.bottom, null))
    }
}
