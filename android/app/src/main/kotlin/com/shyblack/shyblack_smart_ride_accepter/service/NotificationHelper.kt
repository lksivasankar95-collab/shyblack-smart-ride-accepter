package com.shyblack.shyblack_smart_ride_accepter.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.shyblack.shyblack_smart_ride_accepter.MainActivity
import com.shyblack.shyblack_smart_ride_accepter.R
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

object NotificationHelper {
    const val CHANNEL_MONITORING = "shyblack_monitoring"
    const val CHANNEL_ELIGIBLE = "shyblack_eligible"

    /**
     * OLA-5 (2026-12-15): offers ShyBlack is tapping itself. Default importance:
     * sound, but no heads-up banner. REAL DEVICE 06:55:10: the high-importance
     * alert popped over the Ola card 9 ms before the first tap.
     */
    const val CHANNEL_ELIGIBLE_AUTO = "shyblack_eligible_auto"
    const val CHANNEL_STATUS = "shyblack_status"
    /** SE1: something stops automatic acceptance until the driver acts. */
    const val CHANNEL_ATTENTION = "shyblack_attention"
    private const val PASS_ENDED_NOTIFICATION_ID = 1003
    private const val FAST_TAP_NOTIFICATION_ID = 1004
    const val AUTO_ACCEPT_FORCED_OFF_NOTIFICATION_ID = 1002
    const val MONITORING_NOTIFICATION_ID = 1001
    const val EXTRA_OPEN_TAB = "shyblack_open_tab"
    const val TAB_HISTORY = "history"
    const val AUTO_ACCEPT_UNAVAILABLE =
        "Automatic acceptance unavailable \u2014 platform authorization required."

    private const val ACCENT = 0xFF3BFF8F.toInt()

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val monitoring = NotificationChannel(
            CHANNEL_MONITORING,
            "ShyBlack monitoring",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Persistent status of the ShyBlack ride-offer monitor."
            setShowBadge(false)
        }

        val eligible = NotificationChannel(
            CHANNEL_ELIGIBLE,
            "Eligible ride offers",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "One alert per eligible offer, with a button to open the ride app. ShyBlack never accepts for you."
            enableVibration(true)
        }

        manager.createNotificationChannel(monitoring)
        manager.createNotificationChannel(eligible)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ATTENTION,
                "Offers are not being accepted",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Your pass ended, or Fast tap is not connected."
                enableVibration(true)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ELIGIBLE_AUTO,
                "Offers ShyBlack is tapping",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Eligible offers ShyBlack is tapping for you. No pop-up over the ride app."
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_STATUS,
                "Auto-accept status",
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "Tells you when automatic acceptance was turned off."
            },
        )
    }

    fun buildMonitoringNotification(
        context: Context,
        settings: MonitoringSettings,
        status: String,
        upiProtectionActive: Boolean = false,
        secureAppActive: Boolean = false,
    ): Notification {
        val fare = formatPaise(settings.minimumFarePaise)
        // NT1: the real auto-accept state (refreshed by the 5 s heartbeat).
        val autoLine = AutoAcceptStatusText.monitoringLine(autoAcceptState(context, settings))
        val platforms = if (settings.platforms.isEmpty()) {
            "No platforms"
        } else {
            settings.platforms.joinToString(", ") { it.displayName }
        }
        val statusLabel = when {
            upiProtectionActive && status == DetectionStore.STATUS_RUNNING -> "UPI protection"
            secureAppActive && status == DetectionStore.STATUS_RUNNING -> "Safe pause"
            status == DetectionStore.STATUS_RUNNING -> "Monitoring"
            status == DetectionStore.STATUS_PAUSED -> "Paused"
            status == DetectionStore.STATUS_STARTING -> "Starting"
            status == DetectionStore.STATUS_ERROR -> "Error"
            else -> "Stopped"
        }
        val detailText = when {
            upiProtectionActive ->
                "UPI protection is active. Overlay and offer capture are paused until " +
                    "you explicitly resume monitoring."
            secureAppActive ->
                "Detection is paused while a payment or banking app is open. " +
                    "Overlay and offer capture resume automatically when you return."
            else ->
                "Minimum fare $fare. Watching: $platforms. " +
                    "Offers are filtered on-device. $autoLine."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle("ShyBlack • $statusLabel")
            .setContentText("Min $fare • $autoLine")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    detailText,
                ),
            )
            .setContentIntent(openAppIntent(context))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (!upiProtectionActive && !secureAppActive) {
            if (status == DetectionStore.STATUS_PAUSED) {
                builder.addAction(
                    0,
                    "Resume",
                    serviceIntent(context, MonitoringActions.ACTION_RESUME, 31),
                )
            } else {
                builder.addAction(
                    0,
                    "Pause",
                    serviceIntent(context, MonitoringActions.ACTION_PAUSE, 32),
                )
            }
        }
        builder.addAction(
            0,
            "Stop",
            serviceIntent(context, MonitoringActions.ACTION_STOP, 33),
        )
        return builder.build()
    }

    /**
     * Posts the eligible-offer alert and returns what happened. The body opens
     * ShyBlack's History; the explicit action opens the ride app so the driver
     * accepts there. ShyBlack never taps the ride app (ComplianceGate).
     * Privacy: only platform, fare, minimum and pickup distance; no addresses.
     */
    fun showEligibleOffer(
        context: Context,
        platform: RidePlatform,
        farePaise: Long,
        sourcePackage: String?,
        notificationId: Int,
        minimumPaise: Long? = null,
        pickupKm: Double? = null,
        acceptLineOverride: String? = null,
        noHeadsUp: Boolean = false,
    ): OfferNotificationPolicy.Status {
        val manager = NotificationManagerCompat.from(context)
        val channelId = if (noHeadsUp) CHANNEL_ELIGIBLE_AUTO else CHANNEL_ELIGIBLE
        val channelEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(channelId)
                ?.importance != NotificationManager.IMPORTANCE_NONE
        } else {
            true
        }
        OfferNotificationPolicy.preflight(
            enabledInSettings = true,
            appNotificationsAllowed = manager.areNotificationsEnabled(),
            channelEnabled = channelEnabled,
        )?.let { return it }

        val fareLabel = formatPaise(farePaise)
        val title = "$fareLabel eligible offer \u2022 ${platform.displayName}"
        val historyIntent = historyIntent(context)
        val rideIntent = rideAppIntent(context, sourcePackage)
        // NT1: the line says what will really happen to this offer.
        val acceptLine = acceptLineOverride ?: if (ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
            "Accept it yourself if ShyBlack does not tap it."
        } else {
            AUTO_ACCEPT_UNAVAILABLE
        }
        val facts = eligibleOfferFacts(platform.displayName, farePaise, minimumPaise, pickupKm)
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle(title)
            .setContentText(acceptLine)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$facts $acceptLine " +
                        if (rideIntent != null) {
                            "Use \"Open ${platform.displayName} to accept\" and accept it yourself."
                        } else {
                            "${platform.displayName} is not installed or cannot be opened."
                        },
                ),
            )
            .setContentIntent(historyIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setPriority(if (noHeadsUp) NotificationCompat.PRIORITY_DEFAULT else NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setTimeoutAfter(10 * 60 * 1000L)
        if (rideIntent != null) {
            builder.addAction(0, "Open ${platform.displayName} to accept", rideIntent)
        }
        return try {
            manager.notify(notificationId, builder.build())
            OfferNotificationPolicy.Status.POSTED
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS revoked between the check and the post.
            OfferNotificationPolicy.Status.PERMISSION_DENIED
        } catch (_: RuntimeException) {
            OfferNotificationPolicy.Status.FAILED
        }
    }

    /**
     * Fast alert (2026-12-19): ShyBlack tapped an eligible offer but the
     * platform ignored the tap (card still on screen after verification;
     * REAL DEVICE: Uber and Ola ignore accessibility input). OLA-5 kept the
     * first alert quiet so it would not cover the card before the tap; once
     * the tap is known to be ignored, the driver must accept by hand, so this
     * alert is high-importance (heads-up + vibration). Separate id so it is
     * not swallowed by setOnlyAlertOnce on the first alert.
     * Privacy: platform name only.
     */
    fun showTapIgnoredAlert(
        context: Context,
        platform: RidePlatform,
        notificationId: Int,
    ): OfferNotificationPolicy.Status {
        val manager = NotificationManagerCompat.from(context)
        val channelEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.getSystemService(NotificationManager::class.java)
                ?.getNotificationChannel(CHANNEL_ELIGIBLE)
                ?.importance != NotificationManager.IMPORTANCE_NONE
        } else {
            true
        }
        OfferNotificationPolicy.preflight(
            enabledInSettings = true,
            appNotificationsAllowed = manager.areNotificationsEnabled(),
            channelEnabled = channelEnabled,
        )?.let { return it }
        val rideIntent = rideAppIntent(context, platform.packageNames.firstOrNull())
        val builder = NotificationCompat.Builder(context, CHANNEL_ELIGIBLE)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle(tapIgnoredTitle(platform.displayName))
            .setContentText(TAP_IGNORED_TEXT)
            .setContentIntent(rideIntent ?: historyIntent(context))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setTimeoutAfter(60 * 1000L)
        if (rideIntent != null) {
            builder.addAction(0, "Open ${platform.displayName}", rideIntent)
        }
        return try {
            manager.notify(notificationId, builder.build())
            OfferNotificationPolicy.Status.POSTED
        } catch (_: SecurityException) {
            OfferNotificationPolicy.Status.PERMISSION_DENIED
        } catch (_: RuntimeException) {
            OfferNotificationPolicy.Status.FAILED
        }
    }

    fun tapIgnoredTitle(platformName: String): String = "$platformName did not take ShyBlack's tap"

    const val TAP_IGNORED_TEXT = "Accept the offer yourself now if you want it."

    /** Distinct from the eligible-offer id of the same record. */
    fun tapIgnoredNotificationId(eligibleNotificationId: Int): Int = eligibleNotificationId xor 0x5A5A0000

    /** Opens ShyBlack on the History tab (see MainActivity.EXTRA_OPEN_TAB). */
    fun historyIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TAB, TAB_HISTORY)
        }
        return PendingIntent.getActivity(
            context,
            41,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun rideAppIntent(context: Context, packageName: String?): PendingIntent? {
        if (packageName.isNullOrBlank()) return null
        val resolved = resolveRidePackage(context, packageName) ?: return null
        val launch = context.packageManager.getLaunchIntentForPackage(resolved) ?: return null
        launch.flags = Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
        return PendingIntent.getActivity(
            context,
            50 + (resolved.hashCode() and 0xFFFF),
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun resolveRidePackage(context: Context, packageName: String): String? {
        if (context.packageManager.getLaunchIntentForPackage(packageName) != null) {
            return packageName
        }
        val platform = RidePlatform.fromPackage(packageName) ?: return null
        return platform.packageNames.firstOrNull { candidate ->
            context.packageManager.getLaunchIntentForPackage(candidate) != null
        }
    }

    fun openAppIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            40,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun serviceIntent(
        context: Context,
        action: String,
        requestCode: Int,
    ): PendingIntent {
        val intent = Intent(context, MonitoringForegroundService::class.java)
            .setAction(action)
            .putExtra(MonitoringActions.EXTRA_SOURCE, "notification")
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * The facts sentence of an eligible-offer notification. [minimumPaise] must
     * be the configured minimum the offer was evaluated against (the single
     * MonitoringSettings.minimumFarePaise); pure, so it is unit-tested.
     */
    /** NT1: the driver-facing auto-accept state (no effect on taps). */
    fun autoAcceptState(context: Context, settings: MonitoringSettings): AutoAcceptStatusText.State =
        AutoAcceptStatusText.state(
            platformAuthorized = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
            testMode = settings.autoAcceptTestMode,
            switchOn = settings.automaticAcceptanceEnabled,
            entitled = runCatching { EntitlementGate.isValid(context) }.getOrDefault(false),
            passEnded = runCatching { EntitlementGate.isPassEnded(context) }.getOrDefault(false),
        )

    /** SE1: one alert per problem ([DriverAlertPolicy]); tapping it opens ShyBlack. */
    fun showDriverAlert(context: Context, alert: DriverAlertPolicy.Alert): Boolean {
        val (id, title, text) = when (alert) {
            DriverAlertPolicy.Alert.PASS_ENDED -> Triple(
                PASS_ENDED_NOTIFICATION_ID, AutoAcceptStatusText.PASS_ENDED_TITLE, AutoAcceptStatusText.PASS_ENDED_TEXT,
            )
            DriverAlertPolicy.Alert.FAST_TAP_OFF -> Triple(
                FAST_TAP_NOTIFICATION_ID, AutoAcceptStatusText.FAST_TAP_OFF_TITLE, AutoAcceptStatusText.FAST_TAP_OFF_TEXT,
            )
        }
        ensureChannels(context)
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_ATTENTION)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return try {
            manager.notify(id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    /**
     * NT1: a reboot or update forced auto-accept OFF (M6). Tell the driver once,
     * so they do not wait for taps that will not come. Never turns it back on.
     */
    fun showAutoAcceptForcedOff(context: Context): Boolean {
        ensureChannels(context)
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle(AutoAcceptStatusText.FORCED_OFF_TITLE)
            .setContentText(AutoAcceptStatusText.FORCED_OFF_TEXT)
            .setStyle(NotificationCompat.BigTextStyle().bigText(AutoAcceptStatusText.FORCED_OFF_TEXT))
            .setContentIntent(openAppIntent(context))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        return try {
            manager.notify(AUTO_ACCEPT_FORCED_OFF_NOTIFICATION_ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    internal fun eligibleOfferFacts(
        platformName: String,
        farePaise: Long,
        minimumPaise: Long?,
        pickupKm: Double?,
    ): String = buildString {
        append("${formatPaise(farePaise)} on $platformName")
        minimumPaise?.let { append(" meets your ${formatPaise(it)} minimum") }
        pickupKm?.let { append(", pickup ${"%.1f".format(java.util.Locale.US, it)} km") }
        append(".")
    }

    private fun formatPaise(paise: Long): String {
        val absolute = kotlin.math.abs(paise)
        val whole = absolute / 100L
        val fraction = absolute % 100L
        val sign = if (paise < 0) "-" else ""
        return if (fraction == 0L) {
            "$sign₹$whole"
        } else {
            "$sign₹$whole.${fraction.toString().padStart(2, '0')}"
        }
    }
}
