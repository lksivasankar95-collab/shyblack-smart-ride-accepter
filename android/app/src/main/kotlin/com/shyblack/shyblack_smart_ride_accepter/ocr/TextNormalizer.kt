package com.shyblack.shyblack_smart_ride_accepter.ocr

import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

object TextNormalizer {
    fun normalize(text: String): String {
        return text
            .replace('\u00A0', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    fun signature(text: String): String {
        return normalize(text).lowercase()
    }

    fun fingerprint(platform: RidePlatform, fare: Double?, text: String): String {
        var hash = -0x340d631b7bdddcdbL
        for (char in signature(text)) {
            hash = hash xor char.code.toLong()
            hash *= 0x100000001b3L
        }
        val farePart = fare?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "none"
        return "${platform.wireName}|$farePart|${hash.toULong().toString(16)}"
    }
}
