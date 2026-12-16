package com.shyblack.shyblack_smart_ride_accepter.reject

import android.content.Context
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/** MethodChannel "com.shyblack.ride/autoreject" (own channel; control channel unchanged). */
class AutoRejectChannel(private val context: Context) {
    private val store = AutoRejectStore(context)

    fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getState" -> result.success(state())
            "setEnabled" -> {
                val enabled = call.argument<Boolean>("enabled") == true
                if (enabled && !ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
                    result.error("compliance_blocked", "Real taps are disabled in this build", null)
                    return
                }
                // Premium members only: a verified paid subscription on this device.
                if (enabled && !EntitlementGate.isValid(context)) {
                    result.error("not_premium", "Auto reject is for Premium members only", null)
                    return
                }
                store.setEnabled(enabled)
                result.success(state())
            }
            else -> result.notImplemented()
        }
    }

    private fun state(): Map<String, Any?> = mapOf(
        "enabled" to store.isEnabled(),
        "premium" to EntitlementGate.isValid(context),
        "complianceAuthorized" to ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
        "rejects" to store.rejects(),
        "lastAt" to store.lastAt().takeIf { it > 0 },
        "lastResult" to store.lastResult(),
    )

    companion object {
        const val CHANNEL_NAME = "com.shyblack.ride/autoreject"
    }
}
