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
    // 2026-12-20 PROTOTYPE (owner request): generic offer keywords, not yet
    // confirmed on a live Porter offer.
    // Porter Partner. Package confirmed on the earlier test phone 2026-12-16
    // (5.177.0). 2026-12-21 research: no public APK or screenshot of the order
    // card was obtainable, so these keywords stay ASSUMED; public reviews only
    // confirm a ~10 s accept window showing payout and drop.
    PORTER(
        displayName = "Porter",
        packageNames = setOf("com.theporter.android.driverapp"),
        strongOfferKeywords = listOf("new order", "order request", "new trip request", "new booking"),
        indicatorKeywords = listOf("pickup", "pick up", "drop", "km", "trip fare", "earnings"),
        fareKeywords = listOf("trip fare", "fare", "you earn", "earnings", "order value"),
    ),
    // Namma Yatri Partner (in.juspay.nammayatripartner; 4.15.0 on the earlier
    // test phone and in the public APK). Card labels from the APK's
    // fragment_ride_request_item layout and the open-source driver app
    // strings (nammayatri/nammayatri, Frontend/, before 2026-07-14).
    NAMMAYATRI(
        displayName = "Namma Yatri",
        packageNames = setOf("in.juspay.nammayatripartner"),
        strongOfferKeywords = NammaYatriCard.STRONG_KEYWORDS,
        indicatorKeywords = NammaYatriCard.INDICATOR_KEYWORDS,
        fareKeywords = listOf("fare", "rate"),
    ),
    // inDrive (sinet.startup.inDriver 5.197.0, package confirmed on the earlier
    // phone; strings from the public 5.197.0 APK). Bid model: only "Accept for
    // {price}" (the passenger's price) is ever tapped; "Offer {price}",
    // "Offer", "Offer your fare" are counter-bids and are never tapped.
    INDRIVE(
        displayName = "inDrive",
        packageNames = setOf("sinet.startup.inDriver"),
        strongOfferKeywords = listOf("accept for", "offer your fare", "के लिए स्वीकारें", "க்கு ஏற்றுக்கொள்ளவும்"),
        indicatorKeywords = listOf("skip", "offer", "km", "min", "away", "pickup", "pick up", "drop"),
        fareKeywords = listOf("fare", "price"),
    ),
    // Jugnoo Drivers (product.clicklabs.jugnoo.driver 5.2.7, public APK).
    // Request card from list_item_driver_request_new / fragment_bid_request.
    JUGNOO(
        displayName = "Jugnoo",
        packageNames = setOf("product.clicklabs.jugnoo.driver"),
        strongOfferKeywords = listOf("accept request", "accept ride", "estimated fare", "offer your fare amount"),
        indicatorKeywords = listOf("away", "estimated distance", "ride distance", "cancel", "skip", "km", "pickup"),
        fareKeywords = listOf("estimated fare", "fare"),
    ),
    // Red Taxi Driver (com.ind.redtaxi.driverapp 4.0.3, public APK; Compose
    // UI, so strings only: no layout). English and Tamil.
    REDTAXI(
        displayName = "RedTaxi",
        packageNames = setOf("com.ind.redtaxi.driverapp"),
        strongOfferKeywords = listOf("estimated ride fare", "மதிப்பிடப்பட்ட ரைடு கட்டணம்"),
        indicatorKeywords = listOf("decline", "away", "km", "pickup", "நிராகரிக்கவும்", "தொலைவில்", "கி.மீ", "பிக்கப்"),
        fareKeywords = listOf("estimated ride fare", "ride fare", "fare", "கட்டணம்"),
    ),
    // Bharat Taxi Driver (in.mobility.bharattaxidriver 4.15.2, public APK),
    // published by Sahakar Taxi Cooperative and built by Moving Tech
    // Innovations (Namma Yatri's company): same request card and strings as
    // Namma Yatri (verified in the APK: accept_offer, fragment_ride_request_item).
    BHARATTAXI(
        displayName = "Bharat Taxi",
        packageNames = setOf("in.mobility.bharattaxidriver"),
        strongOfferKeywords = NammaYatriCard.STRONG_KEYWORDS,
        indicatorKeywords = NammaYatriCard.INDICATOR_KEYWORDS,
        fareKeywords = listOf("fare", "rate"),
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
