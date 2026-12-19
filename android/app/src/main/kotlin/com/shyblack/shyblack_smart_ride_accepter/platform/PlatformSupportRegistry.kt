package com.shyblack.shyblack_smart_ride_accepter.platform

import com.shyblack.shyblack_smart_ride_accepter.accessibility.OfferAdapters

/**
 * Honest per-platform support status for the eight requested platforms
 * (plus inDrive, which ShyBlack already captures).
 *
 * Only platforms whose driver app package was seen on the test phone are in
 * [RidePlatform] and can ever be matched. Jugnoo, RedTaxi and Bharat Taxi
 * were NOT installed on the phone (REAL DEVICE `pm list packages`,
 * 2026-12-19), so they have no package, no parser and no accept rule: their
 * entries are [SupportLevel.NOT_VERIFIED] and nothing ever runs for them.
 * Package IDs are never guessed (the reference APK's lists are guesses, and
 * its three Porter IDs did not match the real Porter package).
 */
object PlatformSupportRegistry {
    enum class SupportLevel(val wireName: String) {
        /** Parsers written from real captures; may be automated (owner switch). */
        DETECTION_AND_ACTION("DETECTION_AND_ACTION"),
        /** Package confirmed; only node-tree capture runs, no evaluation or taps. */
        CAPTURE_ONLY("CAPTURE_ONLY"),
        /** Driver app not available for inspection; nothing runs. */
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
        known(RidePlatform.PORTER, "package_confirmed_capture_only"),
        known(RidePlatform.NAMMAYATRI, "package_confirmed_capture_only"),
        notVerified("jugnoo", "Jugnoo"),
        notVerified("redtaxi", "RedTaxi"),
        notVerified("bharattaxi", "Bharat Taxi"),
        known(RidePlatform.INDRIVE, "package_confirmed_capture_only_bid_model"),
    )

    fun entry(key: String): Entry? = entries.firstOrNull { it.key == key }
}
