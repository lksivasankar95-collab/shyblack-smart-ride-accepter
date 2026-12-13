package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Finds the on-screen bounds of the button that contains an OCR'd action label
 * ("Match"), using the same screenshot frame the label was read from.
 *
 * Uber draws Match as a light bar (two grey shades while its timer drains) on a
 * dark card. Starting just outside the label text, the light area is grown left,
 * right, up and down until it meets the dark card. The result is accepted only
 * if it contains the label and has plausible button proportions; otherwise null
 * (callers then fall back to the label's own bounds and say so).
 *
 * Pure: pixels are read through [luma] (0..255), so it is unit-testable.
 */
object MatchButtonBounds {
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width: Int get() = right - left
        val height: Int get() = bottom - top
        val centerY: Int get() = (top + bottom) / 2
        fun contains(other: Box): Boolean =
            left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom
    }

    const val LIGHT_THRESHOLD = 128
    /** Anti-aliased or shaded pixels tolerated inside the button before an edge counts. */
    const val MAX_GAP_PX = 2
    const val SAMPLE_OFFSET_PX = 6
    const val MAX_HEIGHT_TO_LABEL = 8

    fun detect(width: Int, height: Int, label: Box, luma: (x: Int, y: Int) -> Int): Box? {
        if (width <= 0 || height <= 0 || label.width <= 0 || label.height <= 0) return null
        val y = label.centerY.coerceIn(0, height - 1)
        val leftSeed = label.left - SAMPLE_OFFSET_PX
        val rightSeed = label.right + SAMPLE_OFFSET_PX
        if (leftSeed < 0 || rightSeed >= width) return null
        fun light(x: Int, yy: Int) = luma(x, yy) >= LIGHT_THRESHOLD
        if (!light(leftSeed, y) || !light(rightSeed, y)) return null

        val left = scan(leftSeed, -1, 0, width - 1) { light(it, y) }
        val right = scan(rightSeed, 1, 0, width - 1) { light(it, y) } + 1
        // Vertical extent measured on both sides of the label; the smaller is
        // used so a neighbouring light element cannot stretch the box.
        val topL = scan(y, -1, 0, height - 1) { light(leftSeed, it) }
        val topR = scan(y, -1, 0, height - 1) { light(rightSeed, it) }
        val botL = scan(y, 1, 0, height - 1) { light(leftSeed, it) }
        val botR = scan(y, 1, 0, height - 1) { light(rightSeed, it) }
        val box = Box(left, maxOf(topL, topR), right, minOf(botL, botR) + 1)

        if (!box.contains(label)) return null
        if (box.height < label.height || box.height > label.height * MAX_HEIGHT_TO_LABEL) return null
        if (box.width < label.width * 2) return null
        return box
    }

    /** Last coordinate still inside the light region, walking from [start] by [step]. */
    private inline fun scan(start: Int, step: Int, min: Int, max: Int, isLight: (Int) -> Boolean): Int {
        var last = start
        var gap = 0
        var p = start + step
        while (p in min..max) {
            if (isLight(p)) {
                last = p
                gap = 0
            } else if (++gap > MAX_GAP_PX) {
                break
            }
            p += step
        }
        return last
    }
}

/** Placement helpers for the green target indicator (pure, unit-tested). */
object TargetIndicatorGeometry {
    const val MATCH_TOLERANCE_PX = 3

    /** Indicator pixels reach this far inward from the box edge (border + tap ticks). */
    fun inkDepthPx(strokePx: Int): Int = strokePx * 4 + 1

    /**
     * Box for the pre-tap indicator that leaves [keepClear] untouched. The
     * dispatch-time re-confirmation (DispatchFreshnessPolicy) screenshots the
     * label after the indicator is shown, and Android screenshots include
     * ShyBlack's own overlay. Live 2026-12-13 (Uber, boundsSource=label, box ==
     * 88x22 label): the border, fill and tick lines covered the label, so every
     * Uber tap was cancelled as "target changed". The returned box encloses
     * [button] and keeps [keepClear] at least [inkDepthPx] away from its edges;
     * the indicator draws no fill when a label must stay clear.
     */
    fun clearOf(button: MatchButtonBounds.Box, keepClear: MatchButtonBounds.Box?, strokePx: Int): MatchButtonBounds.Box {
        keepClear ?: return button
        val d = inkDepthPx(strokePx)
        return MatchButtonBounds.Box(
            minOf(button.left, keepClear.left - d),
            minOf(button.top, keepClear.top - d),
            maxOf(button.right, keepClear.right + d),
            maxOf(button.bottom, keepClear.bottom + d),
        )
    }

    /** Window rect that puts a stroke of [strokePx] centred on the box edge. */
    fun windowRect(box: MatchButtonBounds.Box, strokePx: Int): MatchButtonBounds.Box {
        val pad = (strokePx + 1) / 2
        return MatchButtonBounds.Box(box.left - pad, box.top - pad, box.right + pad, box.bottom + pad)
    }

    /**
     * True if an accessibility window with these bounds is the indicator box
     * window. That window is excluded from ShyBlack self-masking, so OCR can
     * still read the (tinted) Match label underneath it.
     */
    fun isIndicatorWindow(
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        indicator: MatchButtonBounds.Box?,
    ): Boolean {
        indicator ?: return false
        return kotlin.math.abs(left - indicator.left) <= MATCH_TOLERANCE_PX &&
            kotlin.math.abs(top - indicator.top) <= MATCH_TOLERANCE_PX &&
            kotlin.math.abs(right - indicator.right) <= MATCH_TOLERANCE_PX &&
            kotlin.math.abs(bottom - indicator.bottom) <= MATCH_TOLERANCE_PX
    }
}
