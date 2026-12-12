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
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

object NotificationHelper {
    const val CHANNEL_MONITORING = "shyblack_monitoring"
    const val CHANNEL_ELIGIBLE = "shyblack_eligible"
    const val MONITORING_NOTIFICATION_ID = 1001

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
            description = "Alerts when a detected fare meets your minimum."
            enableVibration(true)
        }

        manager.createNotificationChannel(monitoring)
        manager.createNotificationChannel(eligible)
    }

    fun buildMonitoringNotification(
        context: Context,
        settings: MonitoringSettings,
        status: String,
        upiProtectionActive: Boolean = false,
        secureAppActive: Boolean = false,
    ): Notification {
        val fare = formatPaise(settings.minimumFarePaise)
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
                    "Offers are filtered on-device. " + if (ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
                        "Automatic acceptance follows your Settings."
                    } else {
                        "You accept offers yourself."
                    }
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_MONITORING)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle("ShyBlack • $statusLabel")
            .setContentText("Min $fare • $platforms")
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

    fun showEligibleOffer(
        context: Context,
        platform: RidePlatform,
        farePaise: Long,
        sourcePackage: String? = null,
    ) {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return

        val fareLabel = formatPaise(farePaise)
        val title = "$fareLabel offer • ${platform.displayName}"
        val returnIntent = rideAppIntent(context, sourcePackage) ?: openAppIntent(context)
        val returnLabel = if (sourcePackage == null) {
            "Open ShyBlack"
        } else {
            "Open ${platform.displayName}"
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ELIGIBLE)
            .setSmallIcon(R.drawable.ic_stat_shyblack)
            .setColor(ACCENT)
            .setContentTitle(title)
            .setContentText(
                "Meets your minimum. Tap to return to ${platform.displayName}.",
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "$fareLabel offer on ${platform.displayName} meets your configured minimum. " +
                        "Tap to return to the ride app and inspect the offer." +
                        if (ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED) {
                            " With automatic acceptance on, ShyBlack taps Accept/Match/Confirm for you."
                        } else {
                            " Accept it yourself in the ride app."
                        },
                ),
            )
            .setContentIntent(returnIntent)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setTimeoutAfter(10 * 60 * 1000L)
            .addAction(0, returnLabel, returnIntent)
            .addAction(0, "Details", openAppIntent(context))
            .build()

        val id = 2000 + (System.currentTimeMillis() % 100000L).toInt()
        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted; monitoring continues without an alert.
        }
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
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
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
