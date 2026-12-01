package com.shyblack.shyblack_smart_ride_accepter.accessibility

data class UberOrderDetails(
    val fare: Double?,
    val farePaise: Long?,
    val paymentType: String?,
    val riderRating: Double?,
    val pickupTime: String?,
    val pickupDistance: String?,
    val dropTime: String?,
    val dropDistance: String?,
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

    fun extract(text: String, confirmAvailable: Boolean): UberOrderDetails {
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

        return UberOrderDetails(
            fare = farePaise?.div(100.0),
            farePaise = farePaise,
            paymentType = payment,
            riderRating = rating,
            pickupTime = pickup?.first,
            pickupDistance = pickup?.second,
            dropTime = drop?.first,
            dropDistance = drop?.second,
            confirmAvailable = confirmAvailable,
        )
    }

    fun isUberOrderText(text: String, confirmAvailable: Boolean): Boolean {
        val lower = text.lowercase()
        val hasUberSignal = lower.contains("uber") ||
            lower.contains("trip request") ||
            lower.contains("new request") ||
            lower.contains("new trip")
        val hasFare = fareRegex.containsMatchIn(text)
        return confirmAvailable && hasUberSignal && hasFare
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
}
