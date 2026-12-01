package com.shyblack.shyblack_smart_ride_accepter.platform

enum class RidePlatform(
    val displayName: String,
    val packageNames: Set<String>,
    val strongOfferKeywords: List<String>,
    val indicatorKeywords: List<String>,
    val fareKeywords: List<String>,
) {
    RAPIDO(
        displayName = "Rapido",
        packageNames = setOf(
            "com.rapido.passenger",
            "com.rapido.rider",
            "com.rapido.driver",
            "com.rapido.captain",
        ),
        strongOfferKeywords = listOf(
            "new ride",
            "ride request",
            "new trip",
            "trip request",
            "ride offer",
            "new booking",
            "புதிய சவாரி",
            "சவாரி கோரிக்கை",
            "புதிய பயணம்",
            "பயண கோரிக்கை",
        ),
        indicatorKeywords = listOf(
            "accept ride",
            "accept",
            "decline",
            "reject",
            "skip",
            "pickup",
            "drop",
            "captain",
            "ஏற்றுக்கொள்",
            "வேண்டாம்",
            "தவிர்",
        ),
        fareKeywords = listOf(
            "total fare",
            "trip fare",
            "ride fare",
            "you earn",
            "your earnings",
            "fare",
            "earn",
            "payout",
            "மொத்த கட்டணம்",
            "பயணக் கட்டணம்",
            "கட்டணம்",
            "நீங்கள் சம்பாதிப்பது",
            "வருமானம்",
        ),
    ),
    UBER(
        displayName = "Uber",
        packageNames = setOf(
            "com.ubercab.driver",
            "com.ubercab",
        ),
        strongOfferKeywords = listOf(
            "new request",
            "trip request",
            "new trip",
            "trip offer",
            "new ride",
            "ride request",
            "new booking",
            "புதிய சவாரி",
            "சவாரி கோரிக்கை",
            "புதிய பயணம்",
            "பயண கோரிக்கை",
        ),
        indicatorKeywords = listOf(
            "accept",
            "decline",
            "skip",
            "pickup",
            "drop",
            "trip",
            "ஏற்றுக்கொள்",
            "வேண்டாம்",
        ),
        fareKeywords = listOf(
            "total fare",
            "trip fare",
            "ride fare",
            "you earn",
            "your earnings",
            "fare",
            "earn",
            "payout",
            "மொத்த கட்டணம்",
            "பயணக் கட்டணம்",
            "கட்டணம்",
            "நீங்கள் சம்பாதிப்பது",
            "வருமானம்",
        ),
    ),
    OLA(
        displayName = "Ola",
        packageNames = setOf(
            "com.olacabs.driver",
            "com.olacabs.customer",
            "com.olacabs.oladriver",
        ),
        strongOfferKeywords = listOf(
            "ride request",
            "new ride",
            "new trip",
            "trip request",
            "ride offer",
            "new booking",
            "புதிய சவாரி",
            "சவாரி கோரிக்கை",
            "புதிய பயணம்",
            "பயண கோரிக்கை",
        ),
        indicatorKeywords = listOf(
            "accept",
            "skip",
            "reject",
            "decline",
            "pickup",
            "drop",
            "ஏற்றுக்கொள்",
            "தவிர்",
            "வேண்டாம்",
        ),
        fareKeywords = listOf(
            "total fare",
            "trip fare",
            "ride fare",
            "you earn",
            "your earnings",
            "fare",
            "earn",
            "payout",
            "மொத்த கட்டணம்",
            "பயணக் கட்டணம்",
            "கட்டணம்",
            "நீங்கள் சம்பாதிப்பது",
            "வருமானம்",
        ),
    );

    val wireName: String
        get() = name.lowercase()

    companion object {
        fun fromPackage(packageName: String?): RidePlatform? {
            if (packageName.isNullOrBlank()) return null
            val normalized = packageName.trim().lowercase()
            return entries.firstOrNull { platform ->
                platform.packageNames.any { known ->
                    normalized == known || normalized.startsWith("$known.")
                }
            }
        }

        fun fromWireName(value: String?): RidePlatform? =
            entries.firstOrNull { it.wireName == value?.trim()?.lowercase() }

        val allPackages: Set<String>
            get() = entries.flatMap { it.packageNames }.toSet()
    }
}
