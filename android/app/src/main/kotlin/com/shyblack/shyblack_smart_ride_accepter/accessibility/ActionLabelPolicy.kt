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
 *
 * Control labels ([labelFor]) use strong semantic matching (M3): the whole
 * normalised label must be one of [ALLOWED_CONTROL_LABELS], and any negative
 * word (cancel, decline, reject, ...) disqualifies it. "Confirm cancel" or
 * "Don't accept" can therefore never be selected as the accept control.
 */
object ActionLabelPolicy {
    // ஏற்றுக்கொள்
    const val TAMIL_ACCEPT =
        "ஏற்றுக்கொள்"

    private val ALLOWED_CONTROL_LABELS: Map<String, String> = mapOf(
        "match" to "MATCH",
        "confirm" to "CONFIRM",
        "confirm ride" to "CONFIRM",
        "confirm trip" to "CONFIRM",
        "confirm order" to "CONFIRM",
        "accept" to "CONFIRM",
        "accept ride" to "CONFIRM",
        "accept trip" to "CONFIRM",
        "accept order" to "CONFIRM",
        "accept request" to "CONFIRM",
        "tap to accept" to "CONFIRM",
        "swipe to accept" to "CONFIRM",
    )

    private val NEGATIVE_WORDS = setOf(
        "cancel", "cancellation", "decline", "reject", "skip", "ignore", "not",
        "dont", "don't", "no", "later", "offline", "close", "back", "report",
        "dismiss", "stop", "end", "pass",
    )

    fun labelFor(candidate: String, maxLength: Int = 24): String? {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty() || trimmed.length > maxLength) return null
        val normalized = normalize(trimmed)
        if (normalized.isEmpty()) return null
        if (isNegative(normalized)) return null
        ALLOWED_CONTROL_LABELS[normalized]?.let { return it }
        if (normalized.split(' ').any { it == TAMIL_ACCEPT }) {
            return if (normalized == TAMIL_ACCEPT) "CONFIRM" else null
        }
        return null
    }

    /** Free-text detection: is an action control mentioned anywhere on the card? */
    fun labelInText(text: String): String? = labelIn(text)

    fun hasAction(text: String): Boolean = labelInText(text) != null

    fun isNegative(label: String): Boolean {
        val tokens = normalize(label).split(' ').filter { it.isNotEmpty() }
        return tokens.any { it in NEGATIVE_WORDS }
    }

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

    private fun normalize(value: String): String = value.lowercase()
        .replace('’', '\'')
        .replace(Regex("""[^\p{L}\p{M}\p{N}' ]+"""), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun word(text: String, token: String): Boolean =
        Regex("(^|[^a-z])${Regex.escape(token)}([^a-z]|$)").containsMatchIn(text)

    private fun hasTamilAcceptToken(text: String): Boolean =
        text.split(Regex("\\s+")).any { cleanToken(it) == TAMIL_ACCEPT }

    private fun cleanToken(token: String): String =
        token.trim().trim(',', '.', ':', ';', '!', '?', '(', ')', '[', ']', '"', '\'')
}

/**
 * Chooses the single accept control among candidates (M3). Several distinct
 * candidates are ambiguous and produce no target: the pipeline never falls
 * back to "the last" or "the lowest" match.
 */
object ActionTargetSelector {
    data class Candidate<T>(val label: String, val boundsKey: String, val handle: T)

    sealed class Result<out T> {
        data class Selected<T>(val candidate: Candidate<T>) : Result<T>()
        object None : Result<Nothing>()
        data class Ambiguous(val count: Int) : Result<Nothing>()
    }

    fun <T> select(candidates: List<Candidate<T>>): Result<T> {
        if (candidates.isEmpty()) return Result.None
        // The same control reported twice (e.g. node and its copy) shares bounds.
        val distinct = candidates.distinctBy { it.boundsKey }
        if (distinct.size != 1) return Result.Ambiguous(distinct.size)
        return Result.Selected(distinct.single())
    }
}
