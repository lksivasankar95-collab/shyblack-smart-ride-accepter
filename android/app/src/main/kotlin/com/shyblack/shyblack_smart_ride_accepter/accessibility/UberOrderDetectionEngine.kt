package com.shyblack.shyblack_smart_ride_accepter.accessibility

data class UberOrderDetails(
    val fare: Double?,
    val farePaise: Long?,
    val category: String?,
    val taxPercent: String?,
    val earningPerKm: String?,
    val paymentType: String?,
    val riderRating: Double?,
    val pickupTime: String?,
    val pickupDistance: String?,
    val pickupAddress: String?,
    val dropTime: String?,
    val dropDistance: String?,
    val dropAddress: String?,
    val premiumAmount: String?,
    val actionLabel: String?,
    val confirmAvailable: Boolean,
)

object UberOrderDetectionEngine {
    private val fareRegex = Regex(
        """(?:₹|rs\.?|inr)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val valueAfterLabel = Regex(
        """(?is)(pickup|drop|trip).{0,40}?([0-9]+(?:\.[0-9]+)?\s*(?:min(?:ute)?s?|km))""",
    )
    private val ratingRegex = Regex(
        """(?:rating|★)\s*:?\s*([0-5](?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE,
    )
    private val taxRegex = Regex("""([0-9]+(?:\.[0-9]+)?%\s*tax)""", RegexOption.IGNORE_CASE)
    private val earningRegex = Regex(
        """(?:₹|rs\.?|inr)?\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?\s*(?:per\s*(?:km|kilometre)|/km)""",
        RegexOption.IGNORE_CASE,
    )
    private val addressAfterLabel = Regex(
        """(?is)(?:pickup|drop(?:\s*off)?).{0,180}?([A-Za-z][^\n]{8,100})""",
    )

    fun extract(
        text: String,
        confirmAvailable: Boolean,
        actionLabel: String? = null,
    ): UberOrderDetails {
        val fareMatch = fareRegex.find(text)
        val farePaise = fareMatch?.groupValues?.get(1)?.replace(",", "")?.let {
            (it.toDoubleOrNull()?.times(100)?.toLong())
        }
        val pickup = findPickup(text)
        val drop = findDrop(text)
        val rating = ratingRegex.find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val lower = text.lowercase()
        val payment = when {
            lower.contains("cash") -> "Cash"
            lower.contains("upi") -> "UPI"
            lower.contains("wallet") -> "Wallet"
            lower.contains("card") -> "Card"
            else -> null
        }
        val category = when {
            lower.contains("parcel") -> "Parcel"
            lower.contains("bike") -> "Bike"
            else -> null
        }
        val pickupAddress = extractAddress(text, "pickup")
        val dropAddress = extractAddress(text, "drop")
        val premium = Regex(
            """(?:premium|bonus)\s*:?\s*(?:₹|rs\.?|inr)?\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
            RegexOption.IGNORE_CASE,
        ).find(text)?.groupValues?.get(1)?.let { "₹$it" }

        return UberOrderDetails(
            fare = farePaise?.div(100.0),
            farePaise = farePaise,
            category = category,
            taxPercent = taxRegex.find(text)?.groupValues?.get(1),
            earningPerKm = earningRegex.find(text)?.value?.trim(),
            paymentType = payment,
            riderRating = rating,
            pickupTime = pickup?.first,
            pickupDistance = pickup?.second,
            pickupAddress = pickupAddress,
            dropTime = drop?.first,
            dropDistance = drop?.second,
            dropAddress = dropAddress,
            premiumAmount = premium,
            actionLabel = actionLabel,
            confirmAvailable = confirmAvailable,
        )
    }

    fun isUberOrderText(text: String, actionAvailable: Boolean): Boolean {
        val lower = text.lowercase()
        val hasUberSignal = lower.contains("uber") ||
            lower.contains("trip request") ||
            lower.contains("new request") ||
            lower.contains("new trip") ||
            lower.contains("bike") ||
            lower.contains("parcel")
        val hasFare = fareRegex.containsMatchIn(text)
        val hasAddress = lower.contains("pickup") && lower.contains("drop")
        val hasAction = lower.contains("confirm") || lower.contains("match")
        return actionAvailable && hasUberSignal && hasFare &&
            (hasAddress || hasAction)
    }

    private fun findPickup(text: String): Pair<String?, String?>? {
        val normalized = text.lowercase()
        val time = Regex("""pickup.{0,30}?([0-9]+\s*(?:min(?:ute)?s?|mins))""")
            .find(normalized)?.groupValues?.get(1)
        val distance = Regex("""pickup.{0,30}?([0-9]+(?:\.[0-9]+)?\s*km)""")
            .find(normalized)?.groupValues?.get(1)
        return if (time != null || distance != null) time to distance else null
    }

    private fun findDrop(text: String): Pair<String?, String?>? {
        val normalized = text.lowercase()
        val time = Regex("""(?:drop|dropoff|drop off).{0,30}?([0-9]+\s*(?:min(?:ute)?s?|mins))""")
            .find(normalized)?.groupValues?.get(1)
        val distance = Regex("""(?:drop|dropoff|drop off).{0,30}?([0-9]+(?:\.[0-9]+)?\s*km)""")
            .find(normalized)?.groupValues?.get(1)
        return if (time != null || distance != null) time to distance else null
    }

    private fun extractAddress(text: String, label: String): String? {
        val pattern = Regex(
            """(?is)$label.{0,240}?(?:\n\s*)([A-Za-z][^\n]{5,120})""",
        )
        return pattern.find(text)?.groupValues?.get(1)
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
    }
}
