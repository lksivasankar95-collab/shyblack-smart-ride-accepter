package com.shyblack.shyblack_smart_ride_accepter.accessibility

object AcceptanceConfirmationPolicy {
    private val confirmationPhrases = listOf(
        "you have accepted",
        "you've accepted",
        "ride accepted",
        "trip accepted",
        "order accepted",
        "offer accepted",
        "accepted the ride",
        "heading to pickup",
        "heading to rider",
        "navigate to pickup",
        "navigate to rider",
        "picking up rider",
        "rider is on the way",
        "you are on the way",
        "start trip",
        "trip started",
    )

    private val offerContextTokens = listOf(
        "new request",
        "trip request",
        "ride request",
        "bike",
        "parcel",
    )

    fun isConfirmed(text: String): Boolean {
        if (text.isBlank()) return false
        val lower = text.lowercase()
        if (confirmationPhrases.any { lower.contains(it) }) return true
        if (token(lower, "navigate") && (lower.contains("pickup") || lower.contains("rider"))) {
            return true
        }
        if (token(lower, "start") && token(lower, "trip")) return true
        if ((token(lower, "call") || token(lower, "message")) && lower.contains("rider")) {
            return true
        }
        return false
    }

    fun actionStillVisible(text: String, action: String): Boolean {
        if (text.isBlank() || action.isBlank()) return false
        val lower = text.lowercase()
        if (!token(lower, action.lowercase())) return false
        return offerContextTokens.any { lower.contains(it) }
    }

    private fun token(lower: String, value: String): Boolean =
        Regex("(^|[^a-z])${Regex.escape(value)}([^a-z]|$)").containsMatchIn(lower)
}
