package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Pickup / drop address and the drop (trip) distance for the History card
 * (owner request 2026-12-16).
 *
 * Rapido and Ola offer cards draw each leg as a distance followed by the
 * address, pickup leg first:
 *   Rapido (RapidoOfferCardTest, live layout 2026-12-11): "₹50 + ₹25 / 1.4 km / <pickup> / 0.8 km / <drop> / Accept"
 *   Ola    (OlaCardFixTest, real layout 2026-12-15): "₹149 | ₹31/km / 0 km · 1 mins / <pickup> / 4.8 km · 13 mins / <drop> / ACCEPT IN 6"
 *
 * Fix 2026-12-16: the text that reaches the decision path has been through
 * TextNormalizer.normalize, which joins every line into ONE line. The first
 * version split on line breaks, so on the phone it never found anything.
 * This version works on the single line: the address of a leg is the text
 * between its distance and the next distance, fare, or button word.
 *
 * Display only: never used for eligibility, dedupe or dispatch. Anything that
 * is not clearly an address is refused, so a wrong read shows nothing instead
 * of the wrong place. Stored locally, addresses redacted after 7 days by the
 * existing retention (OffersController.addressRetention); never logged.
 */
object OfferAddressExtractor {
    data class Addresses(
        val pickup: String?,
        val drop: String?,
        /** The second leg's distance (pickup → drop), when the card shows two legs. */
        val dropDistanceKm: Double? = null,
    )

    private const val MIN_LENGTH = 3
    private const val MAX_LENGTH = 160

    /**
     * One leg distance, with an optional ETA: "1.4 km", "(0.6 km)",
     * "4.8 km · 13 mins", "12 min (3.1 km)". Never "₹31/km" (no number before km).
     */
    private val distance = Regex(
        """(?<![\w./])(?:\d{1,3}\s*mins?\s*)?\(?\s*(\d{1,3}(?:[.,]\d{1,2})?)\s*(?:km|kms)\b\s*\)?(?:\s*[·•|\-]?\s*\d{1,3}\s*mins?\b)?""",
        RegexOption.IGNORE_CASE,
    )

    /** Where an address ends: a fare, a button, or a label of the next part of the card. */
    private val stop = Regex(
        """₹|\brs\.?\s*\d|\binr\b|ரூ|\b(?:accept(?:\s+in\s+\d+)?|match|confirm|view|decline|skip|reject|ignore|cash|online|upi|wallet|paytm|ஏற்றுக்கொள்)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val leadingNoise = Regex("""^[\s·•|:,\-–]*(?:away\b|pickup\b|pick up\b|drop\b|trip\b)?[\s·•|:,\-–]*""", RegexOption.IGNORE_CASE)
    private val trailingNoise = Regex("""[\s·•|:,\-–]*(?:pickup|pick up|drop|trip)?[\s·•|:,\-–]*$""", RegexOption.IGNORE_CASE)
    private val countdown = Regex("""^\d{1,3}\s*s(ec)?$""", RegexOption.IGNORE_CASE)

    fun extract(text: String): Addresses {
        val line = text.replace(' ', ' ').replace(Regex("""\s+"""), " ").trim()
        val legs = distance.findAll(line).toList()
        if (legs.isEmpty()) return Addresses(null, null)
        val addresses = legs.take(2).mapIndexed { index, leg ->
            val end = legs.getOrNull(index + 1)?.range?.first ?: line.length
            segmentAddress(line.substring(leg.range.last + 1, end))
        }
        val dropKm = legs.getOrNull(1)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
        return Addresses(
            pickup = addresses.getOrNull(0),
            drop = addresses.getOrNull(1),
            dropDistanceKm = dropKm?.takeIf { it in 0.0..500.0 },
        )
    }

    private fun segmentAddress(raw: String): String? {
        val cut = stop.find(raw)?.let { raw.substring(0, it.range.first) } ?: raw
        val value = cut.replace(leadingNoise, "").replace(trailingNoise, "").trim()
        return value.takeIf { isAddress(it) }?.take(MAX_LENGTH)
    }

    fun isAddress(line: String): Boolean {
        val value = line.trim()
        if (value.length !in MIN_LENGTH..MAX_LENGTH) return false
        if (distance.containsMatchIn(value)) return false
        if (stop.containsMatchIn(value)) return false
        if (countdown.containsMatchIn(value)) return false
        // Needs real words: at least three letters in any script.
        return value.count { it.isLetter() } >= 3
    }
}
