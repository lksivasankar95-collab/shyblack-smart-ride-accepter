package com.shyblack.shyblack_smart_ride_accepter.entitlement

import android.content.Context
import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Keeps the 1-minute entitlement token fresh while the accessibility service
 * runs, so auto-accept keeps working when the Flutter UI is closed. Calls the
 * `getEntitlement` callable over HTTPS with the user's Firebase ID token.
 *
 * Any failure simply stops refreshing: the stored token then ages out within
 * one minute and auto-accept turns off (fail closed).
 */
class EntitlementRefresher(
    private val context: Context,
    /** Refresh only while production auto-accept is switched on. */
    private val wanted: () -> Boolean,
) {
    private var executor: ScheduledExecutorService? = null
    private var task: ScheduledFuture<*>? = null

    @Synchronized
    fun start() {
        if (task != null) return
        val ex = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "ShyBlackEntitlement").apply { isDaemon = true }
        }
        executor = ex
        task = ex.scheduleWithFixedDelay(
            { runCatching { refreshOnce() } },
            0L,
            REFRESH_INTERVAL_MS,
            TimeUnit.MILLISECONDS,
        )
    }

    @Synchronized
    fun stop() {
        task?.cancel(false)
        task = null
        executor?.shutdownNow()
        executor = null
    }

    private fun refreshOnce() {
        if (!wanted()) return
        if (!EntitlementGate.isConfigured) return
        val sessionId = EntitlementGate.sessionId(context) ?: return
        if (EntitlementGate.isSessionRevoked(context)) return
        val user = FirebaseAuth.getInstance().currentUser ?: run {
            EntitlementGate.clearToken(context)
            return
        }
        val idToken = Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).token ?: return
        val projectId = FirebaseApp.getInstance().options.projectId ?: return
        val url = URL("https://$REGION-$projectId.cloudfunctions.net/getEntitlement")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8_000
            readTimeout = 8_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $idToken")
        }
        try {
            val body = JSONObject().put("data", JSONObject().put("sessionId", sessionId))
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            if (conn.responseCode != 200) {
                Log.i(TAG, "Entitlement refresh HTTP ${conn.responseCode}")
                return
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val result = JSONObject(text).optJSONObject("result") ?: return
            applyResult(
                context,
                entitled = result.optBoolean("entitled", false),
                token = result.optString("token", "").takeIf { it.isNotEmpty() && it != "null" },
                reason = result.optString("reason", ""),
            )
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val TAG = "ShyBlackEntitlement"
        const val REGION = "asia-south1"
        const val REFRESH_INTERVAL_MS = 30_000L

        /** Shared by the refresher and the Flutter bridge. */
        fun applyResult(context: Context, entitled: Boolean, token: String?, reason: String) {
            when {
                entitled && token != null -> EntitlementGate.ingestToken(context, token)
                reason == "session_revoked" || reason == "no_session" ->
                    EntitlementGate.markSessionRevoked(context)
                else -> EntitlementGate.clearToken(context)
            }
        }
    }
}
