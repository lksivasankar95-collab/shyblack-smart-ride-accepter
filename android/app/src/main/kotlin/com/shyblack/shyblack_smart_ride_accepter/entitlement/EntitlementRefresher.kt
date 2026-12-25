package com.shyblack.shyblack_smart_ride_accepter.entitlement

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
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
 * A failed refresh never extends anything: the stored token still ages out
 * within one minute and auto-accept turns off (fail closed). Since 1.0.55 a
 * failure is retried within seconds and a new network refreshes at once, so
 * moving from Wi-Fi to mobile data does not leave a gap ([RefreshBackoff]).
 */
class EntitlementRefresher(
    private val context: Context,
    /** Refresh only while production auto-accept is switched on. */
    private val wanted: () -> Boolean,
) {
    private var executor: ScheduledExecutorService? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    /** Refresh thread only. */
    private var next: ScheduledFuture<*>? = null
    private var failures = 0
    private var lastRunAt = 0L

    @Synchronized
    fun start() {
        if (executor != null) return
        val ex = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "ShyBlackEntitlement").apply { isDaemon = true }
        }
        executor = ex
        ex.execute { run(ex) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Rejected only when stopped meanwhile.
                runCatching { ex.execute { if (RefreshBackoff.runOnNewNetwork(sinceLastRunMs())) run(ex) } }
            }
        }
        networkCallback = try {
            connectivity()?.registerDefaultNetworkCallback(callback)
            callback
        } catch (_: Exception) {
            null // The timer alone still refreshes.
        }
    }

    private fun connectivity() =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private fun sinceLastRunMs() = SystemClock.elapsedRealtime() - lastRunAt

    /** One refresh, then schedules the next one. */
    private fun run(ex: ScheduledExecutorService) {
        next?.cancel(false)
        val answered = runCatching { refreshOnce() }.getOrDefault(false)
        failures = if (answered) 0 else failures + 1
        lastRunAt = SystemClock.elapsedRealtime()
        next = runCatching {
            ex.schedule({ run(ex) }, RefreshBackoff.nextDelayMs(failures), TimeUnit.MILLISECONDS)
        }.getOrNull()
    }

    @Synchronized
    fun stop() {
        networkCallback?.let { runCatching { connectivity()?.unregisterNetworkCallback(it) } }
        networkCallback = null
        executor?.shutdownNow()
        executor = null
    }

    /** False only when the server could not be asked, so asking again soon makes sense. */
    private fun refreshOnce(): Boolean {
        if (!wanted()) return true
        if (!EntitlementGate.isConfigured) return true
        val sessionId = EntitlementGate.sessionId(context) ?: return true
        if (EntitlementGate.isSessionRevoked(context)) return true
        val user = FirebaseAuth.getInstance().currentUser ?: run {
            EntitlementGate.clearToken(context)
            return true
        }
        val idToken = Tasks.await(user.getIdToken(false), 10, TimeUnit.SECONDS).token ?: return false
        val projectId = FirebaseApp.getInstance().options.projectId ?: return true
        val url = URL("https://$REGION-$projectId.cloudfunctions.net/getEntitlement")
        // On the current network: never a kept-alive connection of the one just lost.
        val network = connectivity()?.activeNetwork
        val conn = ((network?.openConnection(url) ?: url.openConnection()) as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 5_000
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
                return false
            }
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            val result = JSONObject(text).optJSONObject("result") ?: return false
            applyResult(
                context,
                entitled = result.optBoolean("entitled", false),
                token = result.optString("token", "").takeIf { it.isNotEmpty() && it != "null" },
                reason = result.optString("reason", ""),
            )
            return true
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val TAG = "ShyBlackEntitlement"
        const val REGION = "asia-south1"

        /** Server answers (functions/src/core/entitlement.ts) that mean "no running pass". */
        val PASS_ENDED_REASONS = setOf("expired", "no_subscription", "revoked")

        /** Shared by the refresher and the Flutter bridge. */
        fun applyResult(context: Context, entitled: Boolean, token: String?, reason: String) {
            when {
                entitled && token != null -> EntitlementGate.ingestToken(context, token)
                reason == "session_revoked" || reason == "no_session" ->
                    EntitlementGate.markSessionRevoked(context)
                reason in PASS_ENDED_REASONS -> EntitlementGate.markPassEnded(context)
                else -> EntitlementGate.clearToken(context)
            }
        }
    }
}

/** When to ask the server again. The token itself always dies after one minute. */
object RefreshBackoff {
    const val REFRESH_INTERVAL_MS = 30_000L
    private const val NEW_NETWORK_MIN_GAP_MS = 2_000L

    fun nextDelayMs(consecutiveFailures: Int): Long = when {
        consecutiveFailures <= 0 -> REFRESH_INTERVAL_MS
        consecutiveFailures == 1 -> 3_000L
        consecutiveFailures == 2 -> 5_000L
        consecutiveFailures <= 5 -> 10_000L
        else -> REFRESH_INTERVAL_MS
    }

    /** A flapping network must not flood the server. */
    fun runOnNewNetwork(sinceLastRunMs: Long): Boolean = sinceLastRunMs >= NEW_NETWORK_MIN_GAP_MS
}
