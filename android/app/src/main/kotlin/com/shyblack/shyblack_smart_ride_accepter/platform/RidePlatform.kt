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
        // Only verified captain/driver packages are monitored. Current Rapido
        // builds ship a single combined app under com.rapido.rider that runs
        // captain mode, so it is monitored alongside the legacy
        // com.rapido.captain package. The passenger-only package
        // (com.rapido.passenger) must never be classified as a driver offer.
        packageNames = setOf(
            "com.rapido.captain",
            "com.rapido.rider",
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
        // Only the driver app is monitored. The rider app (com.ubercab) must
        // never be attributed as a driver offer source.
        packageNames = setOf(
            "com.ubercab.driver",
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
        // Rider-side customer app is excluded; only driver packages are eligible.
        packageNames = setOf(
            "com.olacabs.driver",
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
    ),
    // Porter Partner (goods delivery). Package confirmed on the test phone
    // 2026-12-16 (com.theporter.android.driverapp 5.177.0). CAPTURE ONLY:
    // keywords stay empty until real offer screens are captured; the
    // service only dumps its node tree (OfferAdapters.isCaptureOnly).
    PORTER(
        displayName = "Porter",
        packageNames = setOf("com.theporter.android.driverapp"),
        strongOfferKeywords = emptyList(),
        indicatorKeywords = emptyList(),
        fareKeywords = emptyList(),
    ),
    // Namma Yatri Partner. Package confirmed on the test phone 2026-12-17
    // (in.juspay.nammayatripartner 4.15.0). CAPTURE ONLY, like Porter.
    NAMMAYATRI(
        displayName = "Namma Yatri",
        packageNames = setOf("in.juspay.nammayatripartner"),
        strongOfferKeywords = emptyList(),
        indicatorKeywords = emptyList(),
        fareKeywords = emptyList(),
    ),
    // inDrive. Package confirmed on the test phone 2026-12-17
    // (sinet.startup.inDriver 5.197.0). CAPTURE ONLY; bid model: only the
    // shown fare may ever be accepted, never a counter-bid (BidSafety).
    INDRIVE(
        displayName = "inDrive",
        packageNames = setOf("sinet.startup.inDriver"),
        strongOfferKeywords = emptyList(),
        indicatorKeywords = emptyList(),
        fareKeywords = emptyList(),
    );

    val wireName: String
        get() = name.lowercase()

    companion object {
        fun fromPackage(packageName: String?): RidePlatform? {
            if (packageName.isNullOrBlank()) return null
            val normalized = packageName.trim().lowercase()
            return entries.firstOrNull { platform ->
                platform.packageNames.any { known ->
                    val k = known.lowercase()
                    normalized == k || normalized.startsWith("$k.")
                }
            }
        }

        fun fromWireName(value: String?): RidePlatform? =
            entries.firstOrNull { it.wireName == value?.trim()?.lowercase() }

        val allPackages: Set<String>
            get() = entries.flatMap { it.packageNames }.toSet()
    }
}
