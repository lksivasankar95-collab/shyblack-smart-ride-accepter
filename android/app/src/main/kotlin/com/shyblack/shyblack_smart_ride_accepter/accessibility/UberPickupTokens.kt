package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Privacy-safe diagnostic: only the ETA / distance tokens of an Uber card
 * (e.g. "<1 min (0 km)", "21 mins (10.5 km)"), never addresses or names.
 */
object UberPickupTokens {
    private val tokenRegex = Regex(
        """.{0,2}[0-9lIOo|]{1,3}\s*mins?\b[^\n]{0,10}|\([^()\n]{0,7}\bkm\b\)?|[0-9.,Oo]{1,5}\s*km\b""",
        RegexOption.IGNORE_CASE,
    )
    private const val MAX_TOKENS = 6
    private const val MAX_TOKEN_LENGTH = 24

    fun of(text: String): List<String> =
        tokenRegex.findAll(text)
            .map { it.value.trim().take(MAX_TOKEN_LENGTH).replace(Regex("""[A-Za-z]{4,}""")) { m ->
                if (m.value.lowercase().startsWith("min")) m.value else "*"
            } }
            .distinct()
            .take(MAX_TOKENS)
            .toList()

    // Short fragment around each digit run: the glyph before it (to see how the
    // rupee sign was read, e.g. "₹63.51" vs "263.51" vs "763.51") and the number
    // itself. Privacy-safe: no multi-letter words, no addresses.
    private val numberRegex = Regex("""(.?)([0-9][0-9.,]{0,9})""")

    fun numbers(text: String): List<String> =
        numberRegex.findAll(text)
            .map { m ->
                val lead = m.groupValues[1].let { if (it.isNotEmpty() && it[0].isLetterOrDigit() && it != "₹") "" else it }
                (lead + m.groupValues[2]).trim()
            }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(12)
            .toList()
}
