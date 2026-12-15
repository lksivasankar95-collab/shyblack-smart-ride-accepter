package com.shyblack.shyblack_smart_ride_accepter.database

import com.shyblack.shyblack_smart_ride_accepter.ocr.TextNormalizer

/**
 * Stable identity for one offer card.
 *
 * The live OCR/accessibility text changes while the same offer is on screen
 * (timers, ETAs, render order). The identity deliberately uses only stable
 * business attributes so repeated reads of one card collapse together.
 */
object OfferIdentity {
    private const val SEPARATOR = "\u001F"
    private const val NONE = "-"
    private const val OLA_WIRE = "ola"

    /** OLA-4: stable discriminator for every Ola card (fare and pickup still split offers). */
    const val OLA_CARD_DISCRIMINATOR = "ola offer card"

    fun create(
        platform: String,
        farePaise: Long?,
        category: String? = null,
        paymentType: String? = null,
        pickupAddress: String? = null,
        dropAddress: String? = null,
        earningPerKm: String? = null,
        actionLabel: String? = null,
        premiumAmount: String? = null,
    ): String {
        val fare = farePaise?.takeIf { it > 0L }?.toString() ?: return ""
        val categoryValue = normalize(category)
        val payment = normalize(paymentType)
        val pickup = normalize(pickupAddress)
        val drop = normalize(dropAddress)
        val rate = normalize(earningPerKm)
        val action = normalize(actionLabel)
        val premium = normalize(premiumAmount)

        val hasStableDiscriminator = listOf(
            categoryValue,
            payment,
            pickup,
            drop,
            rate,
            action,
            premium,
        ).any { it != NONE }
        if (!hasStableDiscriminator) return ""

        return listOf(
            platform.lowercase(),
            fare,
            categoryValue,
            payment,
            pickup,
            drop,
            rate,
            action,
            premium,
        ).joinToString(SEPARATOR)
    }

    /**
     * The identity the accessibility service gives one detected offer.
     * Uber: the fields the Uber engine extracted (unchanged). Other platforms
     * (no Uber details): the record's resolved action label, which is the same
     * input Dart's OfferIdentity uses when native sends no key. Before the
     * 2026-12-12 recovery native passed only Uber fields, so every Rapido/Ola
     * key was "" (duplicate-tap incident D1).
     */
    fun forDetection(
        platform: String,
        farePaise: Long?,
        uber: com.shyblack.shyblack_smart_ride_accepter.accessibility.UberOrderDetails?,
        resolvedActionLabel: String?,
    ): String = digest(
        create(
            platform = platform,
            farePaise = farePaise,
            category = uber?.category,
            paymentType = uber?.paymentType,
            pickupAddress = uber?.pickupAddress,
            dropAddress = uber?.dropAddress,
            earningPerKm = uber?.earningPerKm,
            actionLabel = when {
                uber != null -> uber.actionLabel
                // OLA-4: one Ola card is one offer whether or not its accept
                // button was found on this read (REAL DEVICE 06:55: a button-less
                // first read had key "" and its later read became a second row).
                platform.equals(OLA_WIRE, ignoreCase = true) -> OLA_CARD_DISCRIMINATOR
                else -> resolvedActionLabel
            },
            premiumAmount = uber?.premiumAmount,
        ),
    )

    /**
     * One-way digest of an identity key (privacy): the raw key contains
     * pickup/drop addresses and must not be persisted or logged. Equal keys
     * produce equal digests, so dedupe behaviour is unchanged.
     */
    fun digest(key: String): String {
        if (key.isBlank()) return ""
        val bytes = java.security.MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
        return "k1:" + bytes.joinToString("") { "%02x".format(it) }
    }

    private fun normalize(value: String?): String {
        if (value.isNullOrBlank()) return NONE
        val normalized = TextNormalizer.signature(value)
            .replace(Regex("\\b(?:rs|inr|rupees?)\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        return normalized.ifBlank { NONE }
    }
}
