package com.shyblack.shyblack_smart_ride_accepter.accessibility

import com.shyblack.shyblack_smart_ride_accepter.platform.Eligibility

/**
 * Rapido multi-order screens (owner report 2026-12-16): when several offer
 * cards are on screen at once, the whole window holds several fares and
 * several Accept buttons. The single-offer path then fails closed
 * ("Multiple conflicting fare amounts" / ActionTargetSelector.Ambiguous), so
 * no card was ever accepted.
 *
 * This splits the window into one card per Accept button and lets each card
 * be judged on its own text, so the existing fare, pickup and dispatch rules
 * apply per card. Pure; fail-closed at every step:
 *  - each button's card is its largest ancestor that contains no other
 *    button (structure, not guesswork about where the fare is drawn);
 *  - cards must not overlap, and every card must contain its own button;
 *  - a text node goes to the one card that contains it; text outside every
 *    card (headers, "2 new orders") is ignored;
 *  - if anything does not fit, [split] returns null and the window keeps
 *    the old ambiguous (never-tapped) behaviour.
 * Only one card is ever chosen per window, so one pass can never tap two
 * offers.
 */
object RapidoMultiCardPolicy {
    data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val valid: Boolean get() = right > left && bottom > top
        fun contains(other: Box): Boolean =
            other.left >= left && other.top >= top && other.right <= right && other.bottom <= bottom
        fun containsCentreOf(other: Box): Boolean {
            val cx = (other.left + other.right) / 2
            val cy = (other.top + other.bottom) / 2
            return cx in left until right && cy in top until bottom
        }
        fun intersects(other: Box): Boolean =
            left < other.right && other.left < right && top < other.bottom && other.top < bottom
    }

    data class TextPiece(val text: String, val box: Box)

    data class Card(val buttonIndex: Int, val box: Box, val text: String)

    /** Per-card verdict used by [choose]; built by the service with OfferEvaluator. */
    data class Verdict(
        val buttonIndex: Int,
        val eligibility: Eligibility,
        val farePaise: Long?,
        val pickupKm: Double?,
        val top: Int,
    )

    const val MIN_CARDS = 2
    const val MAX_CARDS = 6

    /**
     * [buttons] are the distinct Accept controls; [containers] their card
     * boxes (largest ancestor holding only that button); [pieces] the visible
     * text nodes in traversal order. Null = not a clean multi-card layout.
     */
    fun split(buttons: List<Box>, containers: List<Box?>, pieces: List<TextPiece>): List<Card>? {
        if (buttons.size !in MIN_CARDS..MAX_CARDS || containers.size != buttons.size) return null
        val boxes = containers.mapIndexed { i, box ->
            if (box == null || !box.valid || !box.contains(buttons[i])) return null
            // A card holding another card's button is not a card.
            if (buttons.withIndex().any { (j, b) -> j != i && box.containsCentreOf(b) }) return null
            box
        }
        for (i in boxes.indices) for (j in i + 1 until boxes.size) {
            if (boxes[i].intersects(boxes[j])) return null
        }
        val texts = List(boxes.size) { StringBuilder() }
        for (piece in pieces) {
            if (!piece.box.valid || piece.text.isBlank()) continue
            val owners = boxes.indices.filter { boxes[it].contains(piece.box) }
            if (owners.size != 1) continue
            texts[owners.single()].append(piece.text).append('\n')
        }
        return boxes.indices.map { Card(it, boxes[it], texts[it].toString().trim()) }
    }

    /**
     * The one card to act on: the highest eligible fare (then the nearer
     * pickup, then the card higher on screen). With no eligible card, the
     * highest readable fare is still returned so History shows the best
     * offer, but it is not eligible and can never be tapped.
     */
    fun choose(verdicts: List<Verdict>): Verdict? {
        val order = compareByDescending<Verdict> { it.farePaise ?: -1L }
            .thenBy { it.pickupKm ?: Double.MAX_VALUE }
            .thenBy { it.top }
        val eligible = verdicts.filter { it.eligibility == Eligibility.ELIGIBLE && it.farePaise != null }
        if (eligible.isNotEmpty()) return eligible.sortedWith(order).first()
        return verdicts.filter { it.farePaise != null }.sortedWith(order).firstOrNull()
            ?: verdicts.minByOrNull { it.top }
    }
}
