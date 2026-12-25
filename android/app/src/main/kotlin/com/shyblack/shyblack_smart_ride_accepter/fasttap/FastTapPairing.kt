package com.shyblack.shyblack_smart_ride_accepter.fasttap

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.shyblack.shyblack_smart_ride_accepter.R
import com.shyblack.shyblack_smart_ride_accepter.service.NotificationHelper
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android cancels the pairing code as soon as its dialog is closed, so the
 * driver types it into a notification while the dialog is still open.
 */
object FastTapPairing {
    private const val NOTIFICATION_ID = 1010
    const val KEY_CODE = "pairing_code"

    /** False when notifications are off. */
    fun ask(context: Context, text: String = "Type the 6-digit pairing code here"): Boolean {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val reply = PendingIntent.getBroadcast(
            context, NOTIFICATION_ID, Intent(context, FastTapPairingReceiver::class.java), flags,
        )
        val action = NotificationCompat.Action.Builder(0, "Enter code", reply)
            .addRemoteInput(RemoteInput.Builder(KEY_CODE).setLabel("6-digit code").build())
            .build()
        return post(context, text, action)
    }

    fun show(context: Context, text: String): Boolean = post(context, text, null)

    private fun post(context: Context, text: String, action: NotificationCompat.Action?): Boolean {
        NotificationHelper.ensureChannels(context)
        val manager = NotificationManagerCompat.from(context)
        if (!manager.areNotificationsEnabled()) return false
        val builder = NotificationCompat.Builder(context, NotificationHelper.CHANNEL_STATUS)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("ShyBlack fast tap")
            .setContentText(text)
            .setOnlyAlertOnce(true)
        if (action != null) builder.addAction(action)
        return try {
            manager.notify(NOTIFICATION_ID, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }
}

class FastTapPairingReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val code = FastTapProtocol.pairingCode(
            RemoteInput.getResultsFromIntent(intent)?.getCharSequence(FastTapPairing.KEY_CODE),
        )
        if (code == null) {
            FastTapPairing.ask(app, "That was not a 6-digit code. Try again.")
            return
        }
        FastTapPairing.show(app, "Pairing…")
        val pending = goAsync()
        // Android kills the app when a broadcast stays open for 10 s, so it is
        // released in time even if pairing is still waiting; pairing goes on.
        val open = AtomicBoolean(true)
        val release = { if (open.getAndSet(false)) pending.finish() }
        Handler(Looper.getMainLooper()).postDelayed({ release() }, MAX_BROADCAST_MS)
        FastTap.pair(app, code) { paired ->
            if (paired) {
                FastTapPairing.show(app, "Paired. Open ShyBlack to see the status.")
            } else {
                FastTapPairing.ask(app, "Pairing failed. Open a new code in Wireless debugging and type it here.")
            }
            release()
        }
    }

    private companion object {
        const val MAX_BROADCAST_MS = 7_000L
    }
}
