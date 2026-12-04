package com.shyblack.shyblack_smart_ride_accepter.ocr

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

object TextNormalizer {
    private val currencyAmount = Regex(
        """(?:₹|ரூபாய்|ரூ\.?|rs\.?|inr|rupees?)\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?""",
        RegexOption.IGNORE_CASE,
    )
    private val durationOrDistance = Regex(
        """\b[0-9]+(?:\.[0-9]+)?\s*(?:mins?|minutes?|kms?|kilometres?|km|metres?|m|secs?|seconds?|s)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val clockTime = Regex("""\b[0-9]{1,2}:[0-9]{2}(?::[0-9]{2})?\b""")
    private val phoneNumber = Regex("""(?<!\d)(?:\+?\d[\s-]?){10,13}(?!\d)""")
    private val longNumericId = Regex("""(?<!\d)\d{6,}(?!\d)""")
    private val otpCode = Regex(
        """(?i)\b(?:otp|o\.t\.p|verification code|code)\s*[:#-]?\s*\d{4,6}\b""",
    )

    fun normalize(text: String): String {
        return text
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun signature(text: String): String {
        return normalize(text).lowercase()
    }

    /**
     * Removes values that change while the same offer card stays on screen
     * (countdowns, ETAs, distances, clock times, currency amounts) so repeated
     * accessibility events keep the same identity. Route text such as street
     * names and numbers is preserved so genuinely different offers stay apart.
     */
    fun stableKey(text: String): String {
        val base = signature(text)
            .replace(currencyAmount, " <fare> ")
            .replace(clockTime, " <time> ")
            .replace(durationOrDistance, " <dyn> ")
            // Order/booking IDs, phone numbers and verification codes are not
            // part of the offer identity and can vary between reads of the
            // same card. Route numbers and short house numbers are kept.
            .replace(phoneNumber, " <phone> ")
            .replace(longNumericId, " <id> ")
            .replace(otpCode, " <otp> ")
        return base.replace(Regex("\\s+"), " ").trim()
    }

    fun fingerprint(platform: RidePlatform, fare: Double?, text: String): String {
        return fingerprint(
            platform = platform,
            farePaise = fare?.let { kotlin.math.round(it * 100.0).toLong() },
            text = text,
        )
    }

    fun fingerprint(platform: RidePlatform, farePaise: Long?, text: String): String {
        var hash = -0x340d631b7bdddcdbL
        for (char in stableKey(text)) {
            hash = hash xor char.code.toLong()
            hash *= 0x100000001b3L
        }
        val farePart = farePaise?.toString() ?: "none"
        return "${platform.wireName}|$farePart|${hash.toULong().toString(16)}"
    }
}
