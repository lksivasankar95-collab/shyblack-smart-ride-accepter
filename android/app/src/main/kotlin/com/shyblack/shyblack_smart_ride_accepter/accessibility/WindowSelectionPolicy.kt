package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

data class WindowRect(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int
        get() = (right - left).coerceAtLeast(0)

    val height: Int
        get() = (bottom - top).coerceAtLeast(0)

    val area: Int
        get() = width * height

    fun intersect(other: WindowRect): WindowRect? {
        val left = maxOf(this.left, other.left)
        val top = maxOf(this.top, other.top)
        val right = minOf(this.right, other.right)
        val bottom = minOf(this.bottom, other.bottom)
        return if (right > left && bottom > top) {
            WindowRect(left, top, right, bottom)
        } else {
            null
        }
    }

    /**
     * Keeps the bottom [fraction] of this rectangle. Ride offers are shown as
     * bottom sheets, so a full-display capture is trimmed to its lower part.
     */
    fun bottomBand(fraction: Float): WindowRect {
        val safeFraction = fraction.coerceIn(0.1f, 1.0f)
        val start = top + (height * (1f - safeFraction)).toInt()
        return WindowRect(left, start.coerceIn(top, bottom), right, bottom)
    }
}

data class WindowCandidate(
    val windowId: Int,
    val windowType: Int,
    val packageName: String?,
    val platform: RidePlatform?,
    val bounds: WindowRect?,
    val rootAvailable: Boolean,
    val textLength: Int,
    val isSelf: Boolean,
)

data class OcrPlan(
    val crop: WindowRect,
    val masks: List<WindowRect>,
    val source: String,
    val candidateWindowId: Int?,
    val candidateRootAvailable: Boolean,
    val packageName: String?,
    val platform: RidePlatform?,
)

/**
 * Picks the screenshot region that is most likely to contain a ride offer.
 *
 * The old implementation only looked at accessibility roots and therefore
 * discarded null-root overlay windows. This selector works on safe window
 * metadata (type, package, bounds) instead, so a large offer overlay is still
 * eligible when its accessibility tree is empty. The 131x131 floating bubble is
 * never selected as the offer card.
 */
object OcrTargetSelector {
    const val MIN_WIDTH_PX = 300
    const val MIN_HEIGHT_PX = 120
    const val BOTTOM_BAND_FRACTION = 0.55f
    const val FULL_SCREEN_HEIGHT_RATIO = 0.7f

    fun select(
        candidates: List<WindowCandidate>,
        display: WindowRect?,
        minWidth: Int = MIN_WIDTH_PX,
        minHeight: Int = MIN_HEIGHT_PX,
        bottomFraction: Float = BOTTOM_BAND_FRACTION,
    ): OcrPlan? {
        val masks = candidates
            .asSequence()
            .filter { it.isSelf }
            .mapNotNull { it.bounds }
            .toList()

        val usable = candidates.asSequence()
            .filter { !it.isSelf }
            .mapNotNull { candidate ->
                val bounds = candidate.bounds ?: return@mapNotNull null
                if (bounds.width < minWidth || bounds.height < minHeight) {
                    return@mapNotNull null
                }
                val clamped = display?.let { bounds.intersect(it) } ?: bounds
                if (clamped.width < minWidth || clamped.height < minHeight) {
                    return@mapNotNull null
                }
                candidate to clamped
            }
            .toList()

        val best = usable.maxByOrNull { it.second.area }
        // Fail closed: without a verified window there is nothing safe to
        // OCR. A whole-display bottom band would mix unrelated apps and the
        // notification shade into an offer, so it is deliberately not used.
        if (best == null) return null

        val candidate = best.first
        val bounds = best.second
        // The bottom-band trim assumes a portrait full-screen activity with
        // the offer sheet at the bottom. In landscape a floating offer card
        // (live 2026-12-13: Uber 2285x909 on a 1080 px tall display) is
        // itself taller than the ratio, and the trim cut off its fare row.
        val crop = if (display != null &&
            display.height > display.width &&
            bounds.height > display.height * FULL_SCREEN_HEIGHT_RATIO
        ) {
            bounds.bottomBand(bottomFraction)
        } else {
            bounds
        }
        return OcrPlan(
            crop = crop,
            masks = masks.mapNotNull { it.intersect(crop) },
            source = "large-window",
            candidateWindowId = candidate.windowId,
            candidateRootAvailable = candidate.rootAvailable,
            packageName = candidate.packageName,
            platform = candidate.platform,
        )
    }
}
