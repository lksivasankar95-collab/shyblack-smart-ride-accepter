package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.content.Context
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/** MethodChannel "com.shyblack.ride/multiclicker" (own channel; control channel unchanged). */
class MultiClickerChannel(private val context: Context) {
    private val store = MultiClickerStore(context)

    /** The "platform" argument; null (and an error sent) when missing or not clickable. */
    private fun platformArg(call: MethodCall, result: MethodChannel.Result): RidePlatform? {
        val platform = RidePlatform.fromWireName(call.argument<String>("platform"))
        if (platform == null || platform !in MultiClickerPolicy.clickerPlatforms) {
            result.error("bad_platform", "Choose Rapido, Uber or Ola", null)
            return null
        }
        return platform
    }

    fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "setPlatformEnabled" -> {
                val platform = platformArg(call, result) ?: return
                store.setPlatformEnabled(platform, call.argument<Boolean>("enabled") == true)
                result.success(state())
            }
            "setPlatformMode" -> {
                val platform = platformArg(call, result) ?: return
                val unlimited = call.argument<Boolean>("unlimited")
                val count = call.argument<Number>("count")?.toInt()
                if (unlimited == null) {
                    result.error("bad_args", "unlimited required", null)
                    return
                }
                if (!unlimited && (count == null || count < MultiClickerPolicy.MIN_COUNT || count > MultiClickerPolicy.MAX_COUNT)) {
                    result.error(
                        "bad_count",
                        "Tap count must be ${MultiClickerPolicy.MIN_COUNT}–${MultiClickerPolicy.MAX_COUNT}",
                        null,
                    )
                    return
                }
                store.setPlatformMode(platform, unlimited, count)
                result.success(state())
            }
            "getState" -> result.success(state())
            "setEnabled" -> {
                val enabled = call.argument<Boolean>("enabled") == true
                if (enabled && !ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
                    result.error("compliance_blocked", "Real taps are disabled in this build", null)
                    return
                }
                // Owner request 2026-12-16: Premium members only.
                if (enabled && !EntitlementGate.isValid(context)) {
                    result.error("not_premium", "Multi-clicker is for Premium members only", null)
                    return
                }
                store.setEnabled(enabled)
                result.success(state())
            }
            "setShowUi" -> {
                val show = call.argument<Boolean>("show")
                if (show == null) {
                    result.error("bad_args", "show required", null)
                    return
                }
                store.setShowUi(show)
                result.success(state())
            }
            "setInterval" -> {
                val ms = call.argument<Number>("intervalMs")?.toLong()
                if (ms == null) {
                    result.error("bad_args", "intervalMs required", null)
                    return
                }
                store.setInterval(ms)
                result.success(state())
            }
            "addPoint", "updatePoint" -> {
                val platform = platformArg(call, result) ?: return
                val x = call.argument<Number>("x")?.toInt()
                val y = call.argument<Number>("y")?.toInt()
                val index = call.argument<Number>("index")?.toInt()
                val controller = MultiClickerController.active
                if (x == null || y == null || (call.method == "updatePoint" && index == null)) {
                    result.error("bad_args", "x and y required", null)
                    return
                }
                if (controller == null) {
                    result.error("service_unavailable", "Accessibility service is not running", null)
                    return
                }
                val (w, h) = controller.displaySize()
                if (!MultiClickerPolicy.validPosition(x, y, w, h)) {
                    result.error("out_of_screen", "X must be 0–${w - 1} and Y 0–${h - 1}", null)
                    return
                }
                val point = MultiClickerPolicy.TapPoint(x, y, w, h, platform)
                val ok = if (index == null) store.addPoint(platform, point) else store.updatePoint(platform, index, point)
                if (!ok) {
                    result.error(
                        "not_saved",
                        if (index == null) "Up to ${MultiClickerPolicy.MAX_POINTS} points" else "That point no longer exists",
                        null,
                    )
                    return
                }
                result.success(state())
            }
            "removePoint" -> {
                val platform = platformArg(call, result) ?: return
                val index = call.argument<Number>("index")?.toInt()
                if (index == null || !store.removePoint(platform, index)) {
                    result.error("not_found", "That point no longer exists", null)
                    return
                }
                result.success(state())
            }
            "clearPoints" -> {
                val platform = platformArg(call, result) ?: return
                store.clearPoints(platform)
                result.success(state())
            }
            "startPositioning" -> {
                val platform = platformArg(call, result) ?: return
                val controller = MultiClickerController.active
                if (controller == null) {
                    result.error("service_unavailable", "Accessibility service is not running", null)
                    return
                }
                val error = controller.startPositioning(platform, call.argument<Number>("index")?.toInt())
                if (error != null) result.error("positioning_failed", error, null) else result.success(true)
            }
            else -> result.notImplemented()
        }
    }

    private fun state(): Map<String, Any?> {
        val config = store.load()
        val controller = MultiClickerController.active
        val display = controller?.displaySize()
        return mapOf<String, Any?>(
            "enabled" to config.enabled,
            "points" to config.points.map {
                mapOf(
                    "x" to it.x,
                    "y" to it.y,
                    "savedWidth" to it.savedWidth,
                    "savedHeight" to it.savedHeight,
                )
            },
            "maxPoints" to MultiClickerPolicy.MAX_POINTS,
            "intervalMs" to config.intervalMs,
            "showUi" to config.showUi,
            "minIntervalMs" to MultiClickerPolicy.MIN_INTERVAL_MS,
            "maxIntervalMs" to MultiClickerPolicy.MAX_INTERVAL_MS,
            "serviceRunning" to (controller != null),
            "positioning" to (controller?.positioning == true),
            "displayWidth" to display?.first,
            "displayHeight" to display?.second,
            "status" to controller?.lastReason?.wireName,
            "statusText" to controller?.lastReason?.let { MultiClickerPolicy.describe(it) },
            "taps" to (controller?.taps ?: 0L),
            "lastTapAt" to controller?.lastTapAtMs?.takeIf { it > 0 },
            "complianceAuthorized" to ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
            "premium" to EntitlementGate.isValid(context),
            "minCount" to MultiClickerPolicy.MIN_COUNT,
            "maxCount" to MultiClickerPolicy.MAX_COUNT,
            // Owner request 2026-12-17: one clicker per platform. Capture-only
            // platforms (Porter) are listed as not supported.
            "platforms" to RidePlatform.entries.map { platform ->
                val supported = platform in MultiClickerPolicy.clickerPlatforms
                val settings = config.settingsFor(platform)
                mapOf<String, Any?>(
                    "platform" to platform.wireName,
                    "label" to platform.displayName,
                    "supported" to supported,
                    "enabled" to (supported && settings.enabled),
                    "unlimited" to settings.unlimited,
                    "count" to settings.count,
                    "points" to if (supported) {
                        store.points(platform).map {
                            mapOf("x" to it.x, "y" to it.y, "savedWidth" to it.savedWidth, "savedHeight" to it.savedHeight)
                        }
                    } else {
                        emptyList()
                    },
                )
            },
        )
    }

    companion object {
        const val CHANNEL_NAME = "com.shyblack.ride/multiclicker"
    }
}
