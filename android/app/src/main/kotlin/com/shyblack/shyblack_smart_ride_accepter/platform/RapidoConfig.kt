package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Rapido-only configuration (RAPIDO FIRST, 2026-12-12). Pure; no Android types.
 *
 * Uber and Ola keep using the global MonitoringSettings values unchanged:
 * every resolver below returns its global input untouched for any platform
 * other than [RidePlatform.RAPIDO].
 *
 * - [enabled]: Rapido is in the driver's enabled platforms (existing toggle).
 * - Auto-accept is NOT configured here: the single original flag
 *   `automatic_acceptance_enabled` (MonitoringSettings) applies to all
 *   platforms, behind the build-level [ComplianceGate].
 * - [minimumFarePaise] / [maxPickupDistanceKm]: Rapido's own limits,
 *   default ₹50 and 2.0 km (owner decision); invalid values fall back.
 * - [duplicateProtection] and [acceptanceConfirmationRequired] are always
 *   true: they are safety properties, not options.
 */
data class RapidoConfig(
    val enabled: Boolean,
    val minimumFarePaise: Long = DEFAULT_MINIMUM_FARE_PAISE,
    val maxPickupDistanceKm: Double = DEFAULT_MAX_PICKUP_KM,
) {
    val duplicateProtection: Boolean get() = true
    val acceptanceConfirmationRequired: Boolean get() = true

    companion object {
        const val DEFAULT_MINIMUM_FARE_PAISE = 5_000L
        const val DEFAULT_MAX_PICKUP_KM = 2.0
        const val MAX_MINIMUM_FARE_PAISE = 1_000_000L
        const val MAX_PICKUP_KM = 50.0

        /** Builds a config from stored raw values; invalid values use the defaults. */
        fun fromStored(
            enabled: Boolean,
            minimumFarePaise: Long?,
            maxPickupDistanceKm: Double?,
        ) = RapidoConfig(
            enabled = enabled,
            minimumFarePaise = minimumFarePaise
                ?.takeIf { it in 1L..MAX_MINIMUM_FARE_PAISE }
                ?: DEFAULT_MINIMUM_FARE_PAISE,
            maxPickupDistanceKm = maxPickupDistanceKm
                ?.takeIf { !it.isNaN() && it > 0.0 && it <= MAX_PICKUP_KM }
                ?: DEFAULT_MAX_PICKUP_KM,
        )
    }
}

/** Per-offer limits: Rapido's own for Rapido, the global ones otherwise. */
object PlatformLimits {
    data class Limits(val minimumFarePaise: Long, val maxPickupDistanceKm: Double)

    fun forPlatform(
        platform: RidePlatform,
        globalMinimumFarePaise: Long,
        globalMaxPickupDistanceKm: Double,
        rapido: RapidoConfig,
    ): Limits = if (platform == RidePlatform.RAPIDO) {
        Limits(rapido.minimumFarePaise, rapido.maxPickupDistanceKm)
    } else {
        Limits(globalMinimumFarePaise, globalMaxPickupDistanceKm)
    }
}
