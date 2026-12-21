package com.shyblack.shyblack_smart_ride_accepter.platform

import com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters

/**
 * Honest per-platform support status for the eight requested platforms
 * (plus inDrive, which ShyBlack already captures).
 *
 * Package IDs are never guessed (the reference APK's lists were guesses, and
 * its three Porter IDs did not match the real Porter package). Porter, Namma
 * Yatri and inDrive packages were seen on the earlier test phone; on
 * 2026-12-21 Jugnoo, RedTaxi and Bharat Taxi were confirmed from their public
 * APKs (aapt badging) and added. None of the six has been seen on a live offer;
 * each note says what is researched and what is still assumed.
 */
object PlatformSupportRegistry {
    enum class SupportLevel(val wireName: String) {
        /** Parsers written from real captures; may be automated (owner switch). */
        DETECTION_AND_ACTION("DETECTION_AND_ACTION"),
        /** Package confirmed; only node-tree capture runs, no evaluation or taps. */
        CAPTURE_ONLY("CAPTURE_ONLY"),
        /** No package known; nothing runs (unused since 2026-12-21, kept for the wire format). */
        NOT_VERIFIED("NOT_VERIFIED"),
    }

    data class Entry(
        val key: String,
        val displayName: String,
        val platform: RidePlatform?,
        val level: SupportLevel,
        /** Fixed note on what is known; never screen text. */
        val note: String,
    ) {
        val packages: Set<String> get() = platform?.packageNames.orEmpty()

        fun toWire(): Map<String, Any?> = mapOf(
            "key" to key,
            "displayName" to displayName,
            "level" to level.wireName,
            "packages" to packages.toList(),
            "note" to note,
        )
    }

    private fun known(platform: RidePlatform, note: String) = Entry(
        key = platform.wireName,
        displayName = platform.displayName,
        platform = platform,
        level = if (OfferAdapters.isCaptureOnly(platform)) SupportLevel.CAPTURE_ONLY else SupportLevel.DETECTION_AND_ACTION,
        note = note,
    )

    private fun notVerified(key: String, name: String) = Entry(
        key = key,
        displayName = name,
        platform = null,
        level = SupportLevel.NOT_VERIFIED,
        note = "driver_app_not_installed_on_test_device",
    )

    val entries: List<Entry> = listOf(
        known(RidePlatform.RAPIDO, "detection_verified_real_device"),
        known(RidePlatform.UBER, "detection_verified_accessibility_taps_ignored_by_platform"),
        known(RidePlatform.OLA, "detection_verified_accessibility_taps_ignored_by_platform"),
        known(RidePlatform.PORTER, "prototype_assumed_labels_no_public_source"),
        known(RidePlatform.NAMMAYATRI, "researched_public_apk_and_source_not_confirmed_live"),
        known(RidePlatform.JUGNOO, "researched_public_apk_not_confirmed_live_bid_model"),
        known(RidePlatform.REDTAXI, "researched_public_apk_strings_not_confirmed_live"),
        known(RidePlatform.BHARATTAXI, "researched_public_apk_namma_yatri_card_not_confirmed_live"),
        known(RidePlatform.INDRIVE, "researched_public_apk_not_confirmed_live_bid_model"),
    )

    fun entry(key: String): Entry? = entries.firstOrNull { it.key == key }
}
