package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.content.Context
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/** MethodChannel "com.shyblack.ride/multiclicker" (own channel; control channel unchanged). */
class MultiClickerChannel(context: Context) {
    private val store = MultiClickerStore(context)

    fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getState" -> result.success(state())
            "setEnabled" -> {
                val enabled = call.argument<Boolean>("enabled") == true
                if (enabled && !ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
                    result.error("compliance_blocked", "Real taps are disabled in this build", null)
                    return
                }
                store.setEnabled(enabled)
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
            "setPosition" -> {
                val x = call.argument<Number>("x")?.toInt()
                val y = call.argument<Number>("y")?.toInt()
                val controller = MultiClickerController.active
                if (x == null || y == null) {
                    result.error("bad_args", "x and y required", null)
                    return
                }
                if (controller == null) {
                    result.error("service_unavailable", "Accessibility service is not running", null)
                    return
                }
                val (w, h) = controller.displaySize()
                if (!MultiClickerPolicy.validPosition(x, y, w, h)) {
                    result.error("out_of_screen", "Position must be inside 0..${w - 1} x 0..${h - 1}", null)
                    return
                }
                store.setPosition(x, y, w, h)
                result.success(state())
            }
            "startPositioning" -> {
                val controller = MultiClickerController.active
                if (controller == null) {
                    result.error("service_unavailable", "Accessibility service is not running", null)
                    return
                }
                result.success(controller.startPositioning())
            }
            else -> result.notImplemented()
        }
    }

    private fun state(): Map<String, Any?> {
        val config = store.load()
        val controller = MultiClickerController.active
        val display = controller?.displaySize()
        return mapOf(
            "enabled" to config.enabled,
            "x" to config.x.takeIf { config.hasPosition },
            "y" to config.y.takeIf { config.hasPosition },
            "savedWidth" to config.savedWidth,
            "savedHeight" to config.savedHeight,
            "intervalMs" to config.intervalMs,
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
        )
    }

    companion object {
        const val CHANNEL_NAME = "com.shyblack.ride/multiclicker"
    }
}
