package com.shyblack.shyblack_smart_ride_accepter.fasttap

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import com.shyblack.shyblack_smart_ride_accepter.accessibility.UberInteractionCapabilityPolicy
import com.shyblack.shyblack_smart_ride_accepter.action.ActionProviderPreference
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import io.flutter.plugin.common.MethodCall
import io.flutter.plugin.common.MethodChannel

/** MethodChannel "com.shyblack.ride/fasttap": the two Premium switches and their setup. */
class FastTapChannel(private val context: Context) {
    private val store = DetectionStore.get(context)

    fun handle(call: MethodCall, result: MethodChannel.Result) {
        when (call.method) {
            "getState" -> result.success(state())
            "setEnabled" -> {
                val method = FastTap.ORDER.firstOrNull { it.wireName == call.argument<String>("method") }
                val enabled = call.argument<Boolean>("enabled")
                if (method == null || enabled == null) {
                    result.error("bad_args", "method and enabled required", null)
                    return
                }
                if (enabled) {
                    val problem = when {
                        !supported() -> "Fast tap needs Android 11 or newer"
                        !ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED -> "Real taps are disabled in this build"
                        !EntitlementGate.isValid(context) -> "Fast tap is for Premium members only"
                        store.actionProviderPreference() == ActionProviderPreference.MANUAL_ONLY ->
                            "Manual only is on. Choose Automatic under How ShyBlack taps first"
                        else -> null
                    }
                    if (problem != null) {
                        result.error("not_allowed", problem, null)
                        return
                    }
                    // "Accessibility only" would keep this switch from doing anything.
                    store.setActionProviderPreference(ActionProviderPreference.AUTOMATIC)
                    // UC1: turning it on again gives this method a fresh Uber trial.
                    store.saveUberCapabilityState(UberInteractionCapabilityPolicy.State(), method.wireName)
                }
                FastTap.setEnabled(context, method, enabled)
                result.success(state())
            }
            "startPairing" -> {
                if (!FastTapPairing.ask(context)) {
                    result.error("notifications_off", "Allow ShyBlack notifications first", null)
                    return
                }
                openWirelessDebugging()
                result.success(state())
            }
            "openAboutPhone" -> {
                open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
                result.success(state())
            }
            "openWirelessDebugging" -> {
                openWirelessDebugging()
                result.success(state())
            }
            "reconnect" -> {
                FastTap.sync(context, retryNow = true)
                result.success(state())
            }
            else -> result.notImplemented()
        }
    }

    /** Android has no direct link to the page, so its row is scrolled to and highlighted where supported. */
    private fun openWirelessDebugging() {
        if (developerOptionsOn() == false) {
            open(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
            return
        }
        val row = "toggle_adb_wireless"
        open(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                .putExtra(":settings:fragment_args_key", row)
                .putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", row) }),
        )
    }

    private fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
            // Some phones have no such page: open Settings itself.
            runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }

    /** Read only (no app may turn these on). Null when this phone does not tell. */
    private fun developerOptionsOn(): Boolean? = globalFlag(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)

    private fun wirelessDebuggingOn(): Boolean? = globalFlag("adb_wifi_enabled")

    private fun globalFlag(name: String): Boolean? = try {
        Settings.Global.getInt(context.contentResolver, name) == 1
    } catch (_: Exception) {
        null
    }

    /** Wireless debugging exists from Android 11. */
    private fun supported() = Build.VERSION.SDK_INT >= 30

    private fun state(): Map<String, Any?> = mapOf(
        "methods" to FastTap.ORDER.associate {
            it.wireName to mapOf("enabled" to FastTap.isEnabled(context, it), "status" to FastTap.status(it).wire)
        },
        "active" to FastTap.readyMethods().firstOrNull()?.wireName,
        "paired" to FastTap.isPaired(context),
        "fixedPort" to FastTap.fixedPortReady(context),
        "automatic" to (store.actionProviderPreference() == ActionProviderPreference.AUTOMATIC),
        "developerOptions" to developerOptionsOn(),
        "wirelessDebugging" to wirelessDebuggingOn(),
        "usbDebugging" to globalFlag(Settings.Global.ADB_ENABLED),
        "premium" to EntitlementGate.isValid(context),
        "supported" to supported(),
        "complianceAuthorized" to ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
    )

    companion object {
        const val CHANNEL_NAME = "com.shyblack.ride/fasttap"
    }
}
