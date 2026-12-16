package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Pickup and drop address for the History card (owner request 2026-12-16).
 *
 * Rapido and Ola offer cards draw each leg as a distance row followed by the
 * address line, pickup leg first:
 *   Rapido (RapidoOfferCardTest, live layout 2026-12-11): "₹50 + ₹25 / 1.4 km / <pickup> / 0.8 km / <drop> / Accept"
 *   Ola    (OlaCardFixTest, real layout 2026-12-15): "₹149 | ₹31/km / 0 km · 1 mins / <pickup> / 4.8 km · 13 mins / <drop> / ACCEPT IN 6"
 *
 * Display only: never used for eligibility, dedupe or dispatch. Anything that
 * is not clearly an address (amounts, distances, controls, countdowns) is
 * refused, so a wrong read shows nothing instead of the wrong place. Stored
 * locally and redacted after 7 days by the existing retention
 * (OffersController.addressRetention); never logged.
 */
object OfferAddressExtractor {
    data class Addresses(val pickup: String?, val drop: String?)

    private const val MIN_LENGTH = 3
    private const val MAX_LENGTH = 160

    /** A leg row: a km/m distance, optionally with an ETA ("4.8 km · 13 mins", "(0.6 km)"). */
    private val distanceRow = Regex(
        """^[\s(]*(?:\d+\s*mins?\s*)?[(]?\s*\d+(?:[.,]\d+)?\s*(?:km|kms|m)\b[^\n]{0,24}$""",
        RegexOption.IGNORE_CASE,
    )
    private val currency = Regex("""₹|\brs\.?\s*\d|\binr\b|ரூ""", RegexOption.IGNORE_CASE)
    private val controls = Regex(
        """^(accept|accept in \d+|match|confirm|view|decline|skip|reject|ignore|pass|close|ok|cancel|cash|online|upi|wallet|paytm|\d+(?:\.\d+)?\s*★?)$""",
        RegexOption.IGNORE_CASE,
    )
    private val countdown = Regex("""^\d{1,3}\s*s(ec)?$|accept in \d+""", RegexOption.IGNORE_CASE)

    fun extract(text: String): Addresses {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val found = mutableListOf<String>()
        for ((index, line) in lines.withIndex()) {
            if (!distanceRow.matches(line)) continue
            val next = lines.getOrNull(index + 1) ?: continue
            if (isAddress(next)) found += clean(next)
            if (found.size == 2) break
        }
        return Addresses(found.getOrNull(0), found.getOrNull(1))
    }

    fun isAddress(line: String): Boolean {
        val value = line.trim()
        if (value.length !in MIN_LENGTH..MAX_LENGTH) return false
        if (distanceRow.matches(value)) return false
        if (currency.containsMatchIn(value)) return false
        if (controls.matches(value) || countdown.containsMatchIn(value)) return false
        if (value == "|" || value == "•" || value == "·") return false
        // Needs real words: at least three letters in any script.
        return value.count { it.isLetter() } >= 3
    }

    private fun clean(value: String): String =
        value.replace(Regex("""\s+"""), " ").trim().take(MAX_LENGTH)
}
