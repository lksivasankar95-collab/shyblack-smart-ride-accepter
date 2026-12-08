package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Recognises the Confirm/Match/Accept action label from accessible text or
 * OCR text.
 *
 * This is label-only: it never derives or guesses a screen coordinate. Callers
 * must still resolve the label to a real clickable node or an OCR text block
 * before any gesture is dispatched. The Tamil token is the exact keyword used
 * by the Rapido captain UI ("ஏற்றுக்கொள்", U+0B8F...), stored as escaped code
 * points so source-file encoding cannot alter it.
 */
object ActionLabelPolicy {
    // ஏற்றுக்கொள்
    const val TAMIL_ACCEPT =
        "\u0B8F\u0BB1\u0BCD\u0BB1\u0BC1\u0B95\u0BCD\u0B95\u0BCA\u0BB3\u0BCD"

    fun labelFor(candidate: String, maxLength: Int = 24): String? {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty() || trimmed.length > maxLength) return null
        return labelIn(trimmed)
    }

    fun labelInText(text: String): String? = labelIn(text)

    fun hasAction(text: String): Boolean = labelInText(text) != null

    private fun labelIn(text: String): String? {
        val lower = text.lowercase()
        return when {
            word(lower, "match") -> "MATCH"
            word(lower, "confirm") -> "CONFIRM"
            word(lower, "accept") -> "CONFIRM"
            hasTamilAcceptToken(lower) -> "CONFIRM"
            else -> null
        }
    }

    private fun word(text: String, token: String): Boolean =
        Regex("(^|[^a-z])${Regex.escape(token)}([^a-z]|$)").containsMatchIn(text)

    private fun hasTamilAcceptToken(text: String): Boolean =
        text.split(Regex("\\s+")).any { cleanToken(it) == TAMIL_ACCEPT }

    private fun cleanToken(token: String): String =
        token.trim().trim(',', '.', ':', ';', '!', '?', '(', ')', '[', ']', '"', '\'')
}
