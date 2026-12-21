package com.shyblack.shyblack_smart_ride_accepter.platform

import com.shyblack.shyblack_smart_ride_accepter.accessibility.PickupDistanceResult
import com.shyblack.shyblack_smart_ride_accepter.accessibility.PickupDistanceStatus

/**
 * The ride request card shared by Namma Yatri Partner (4.15.0) and Bharat Taxi
 * Driver (4.15.2). Both public APKs carry the same layout,
 * `fragment_ride_request_item` (research 2026-12-21, aapt dump of each APK):
 *
 *   #fare (PriceComponent: TextView "₹" + TextView "125"), then
 *   #per_km_fare (PriceComponent, the per-km rate), #ride_decline ("Decline",
 *   icon), #pickupDistance ("0.8km"), #source_address, #tripDistance ("0.8km"),
 *   #destination_address, #tip_text, #ride_increment ("+" "10": raises the
 *   fare, a counter-bid, never tapped) and #ride_accept (clickable container
 *   around the text "Accept").
 *
 * Accessibility reads the views in that order, one text per line, so the card
 * text is "₹ / 125 / ₹ / 12 / … / 0.8km / … / 0.8km / …". Reading it relies on
 * that confirmed order and fails closed whenever the shape differs. The older
 * overlay card (open-source OverlaySheetService: "Pickup" label, "Accept Offer")
 * falls back to the generic labelled parsers.
 *
 * NOT yet seen on a live offer: the real line order and the localised "Accept"
 * of the new card (only the English base strings are in the APK checked).
 */
object NammaYatriCard {
    val STRONG_KEYWORDS = listOf(
        "accept offer",
        "சலுகையை ஏற்கவும்",
        "प्रस्ताव स्वीकार करें",
    )
    val INDICATOR_KEYWORDS = listOf("decline", "pickup", "route", "zone pickup", "rate", "நிராகரி", "पिकअप")

    /** Exact accept labels (normalised, see [normalizeLabel]); older and newer cards, all shipped languages. */
    val ACCEPT_LABELS: Set<String> = setOf(
        "accept",
        "accept offer",
        "accept \"go to\"",
        "சலுகையை ஏற்கவும்",
        "प्रस्ताव स्वीकार करें",
        "ಒಪ್ಪಿಕೊಳ್ಳಿ",
        "ఆఫర్ అంగీకరించు",
        "ഓഫർ സ്വീകരിക്കുക",
        "প্রস্তাব গ্রহণ",
        "ஏற்றுக்கொள்ளுங்கள் \"கோ-டூ\"",
        "\"गो-टू\" स्वीकार करें",
        "ಒಪ್ಪಿಕೊಳ್ಳಿ \"ಗೋ-ಟು\"",
        "\"గో టు\" అంగీకరించండి",
        "প্রস্তাব গ্রহণ \"গো-টু\"",
    )

    private val AMOUNT = Regex("""^\d{1,6}(?:\.\d{1,2})?$""")
    private val BARE_KM = Regex("""^(\d{1,3}(?:\.\d{1,2})?)\s?km\.?$""", RegexOption.IGNORE_CASE)

    fun normalizeLabel(value: String): String = value.trim()
        .replace('“', '"').replace('”', '"')
        .replace(Regex("""\s+"""), " ")
        .lowercase()

    /** Amounts (paise) of each "₹" line directly followed by a bare number line, in card order. */
    fun priceComponents(text: String): List<Long> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<Long>()
        for (i in 0 until lines.size - 1) {
            if (lines[i] == "₹" && AMOUNT.matches(lines[i + 1])) {
                out += Math.round(lines[i + 1].toDouble() * 100)
            }
        }
        return out
    }

    /**
     * The fare of the new card, or null when the text has no PriceComponent
     * (older card: use the generic extractor). One price: the fare. Two: the
     * first is #fare and the second #per_km_fare, accepted only when the rate
     * is smaller than the fare. Anything else is ambiguous (never accepted).
     */
    fun parseFare(text: String): FareReading? {
        val prices = priceComponents(text)
        if (prices.isEmpty()) return null
        val fare = when {
            prices.size == 1 -> prices[0]
            prices.size == 2 && prices[1] < prices[0] -> prices[0]
            else -> return FareReading(null, 0.0, "nammayatri_card_prices_ambiguous_${prices.size}", ambiguous = true)
        }
        return FareReading(fare / 100.0, 0.9, "nammayatri_card_fare", farePaise = fare)
    }

    /**
     * Pickup of the new card: exactly two bare "N km" lines, #pickupDistance
     * then #tripDistance (the older card also lists pickup before trip).
     * Used only when the text has the card's PriceComponent shape ("₹" line +
     * number line); any other text goes to the labelled generic parser, which
     * never guesses an unlabelled distance (fails closed).
     */
    fun parsePickup(text: String): PickupDistanceResult? {
        if (priceComponents(text).isEmpty()) return null
        val kms = text.lines().mapNotNull { BARE_KM.matchEntire(it.trim())?.groupValues?.get(1)?.toDoubleOrNull() }
        if (kms.size != 2) return null
        return PickupDistanceResult(
            distanceKm = kms[0],
            status = PickupDistanceStatus.KNOWN_DISTANCE,
            source = "nammayatri_card_pickup",
        )
    }
}
