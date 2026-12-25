package com.shyblack.shyblack_smart_ride_accepter.fasttap

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import android.util.Log
import com.shyblack.shyblack_smart_ride_accepter.action.ActionProvider
import com.shyblack.shyblack_smart_ride_accepter.database.EventJournal
import com.shyblack.shyblack_smart_ride_accepter.entitlement.EntitlementGate
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Owns the two optional tap methods (Settings, Fast tap; Premium only):
 *  - BUILT_IN_HELPER: [TapHelperServer], started once over Wireless debugging;
 *  - WIRELESS_ADB: one `input` command per tap over a live ADB connection.
 *
 * Each has its own switch and both may be on. An offer gets one tap by one
 * method: the first connected one in [ORDER], or accessibility when none is
 * (owner request 2026-12-23). Every safety gate stays in the accessibility
 * service; this only delivers the touch it asks for.
 */
object FastTap {
    private const val TAG = "ShyBlackFastTap"
    private const val PREFS = "shyblack_fast_tap"
    private const val KEY_ENABLED = "enabled_"
    private const val KEY_PORT = "helper_port"
    private const val KEY_TOKEN = "helper_token"
    private const val KEY_PAIRED = "paired"
    /** Boot count when the fixed port was opened (it closes itself at restart). */
    private const val KEY_FIXED_BOOT = "fixed_port_boot"
    private const val CHECK_S = 15L
    private const val RETRY_MS = 60_000L
    /** Wireless debugging needs a moment after Wi-Fi joins before it can be found. */
    private const val WIFI_JOINED_DELAY_S = 3L
    private const val WIFI_LOST_DELAY_S = 1L

    enum class Status(val wire: String) {
        OFF("off"),
        CONNECTING("connecting"),
        READY("ready"),
        NOT_CONNECTED("not_connected"),
        PAIRING_FAILED("pairing_failed"),
    }

    /** Fastest first. */
    val ORDER = listOf(ActionProvider.BUILT_IN_HELPER, ActionProvider.WIRELESS_ADB)

    private val statuses = ConcurrentHashMap<ActionProvider, Status>()
    @Volatile private var helper: TapHelperClient? = null
    @Volatile private var adb: LocalAdb? = null
    private var checks: ScheduledFuture<*>? = null
    private var lastAttemptAt = 0L
    private var wifiCallback: ConnectivityManager.NetworkCallback? = null
    /** Null until this process tried; false when the opened port no longer answers. */
    @Volatile private var fixedPortAnswers: Boolean? = null
    @Volatile private var appContext: Context? = null
    private var lastLinkLine: String? = null

    /** Pairing and connecting can take seconds, so they never share a thread with a tap. */
    private val linkThread = Executors.newSingleThreadScheduledExecutor { Thread(it, "FastTapLink").apply { isDaemon = true } }
    private val tapThread = Executors.newSingleThreadExecutor { Thread(it, "FastTap").apply { isDaemon = true } }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isEnabled(context: Context, method: ActionProvider): Boolean =
        method in ORDER && prefs(context).getBoolean(KEY_ENABLED + method.wireName, false)

    fun status(method: ActionProvider): Status = statuses[method] ?: Status.OFF

    /** True once this phone's Wireless debugging accepted ShyBlack (pairing or a connection worked). */
    fun isPaired(context: Context): Boolean = prefs(context).getBoolean(KEY_PAIRED, false)

    private fun markPaired(app: Context) {
        if (!isPaired(app)) prefs(app).edit().putBoolean(KEY_PAIRED, true).apply()
    }

    fun isReady(method: ActionProvider): Boolean = status(method) == Status.READY

    /** Connected methods, best first. Local state only: safe on the dispatch path. */
    fun readyMethods(): List<ActionProvider> = ORDER.filter(::isReady)

    fun setEnabled(context: Context, method: ActionProvider, enabled: Boolean) {
        require(method in ORDER)
        prefs(context).edit().putBoolean(KEY_ENABLED + method.wireName, enabled).apply()
        // Off takes effect at once, before the connection is closed.
        if (!enabled) statuses[method] = Status.OFF
        sync(context, retryNow = enabled)
    }

    /**
     * Owner request 2026-12-24: like auto accept, auto reject and the
     * multi-clicker, Fast tap is OFF after an app update/reinstall or a phone
     * restart; the driver turns it on again. Pairing is kept. Returns true
     * when a method was on.
     */
    fun forceOff(context: Context): Boolean {
        val wasOn = ORDER.filter { isEnabled(context, it) }
        if (wasOn.isEmpty()) return false
        val edit = prefs(context).edit()
        wasOn.forEach { edit.putBoolean(KEY_ENABLED + it.wireName, false); statuses[it] = Status.OFF }
        edit.commit()
        sync(context)
        return true
    }

    /** Follows the saved switches. Call after a change and when the service starts. */
    fun sync(context: Context, retryNow: Boolean = false) {
        val app = context.applicationContext
        appContext = app
        linkThread.execute {
            if (retryNow) lastAttemptAt = 0L
            check(app)
            val wanted = ORDER.any { isEnabled(app, it) }
            if (wanted && checks == null) {
                checks = linkThread.scheduleWithFixedDelay({ runCatching { check(app) } }, CHECK_S, CHECK_S, TimeUnit.SECONDS)
            } else if (!wanted) {
                checks?.cancel(false)
                checks = null
            }
            watchWifi(app, wanted)
        }
    }

    /**
     * Link thread only. Connects by itself as soon as Wi-Fi or a hotspot joins
     * (which also opens the fixed port), and checks the link when it leaves,
     * instead of waiting for the next timed try. Waits for no internet.
     */
    private fun watchWifi(app: Context, wanted: Boolean) {
        val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        if (!wanted) {
            wifiCallback?.let { runCatching { manager.unregisterNetworkCallback(it) } }
            wifiCallback = null
            return
        }
        if (wifiCallback != null) return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = recheck(app, "joined", WIFI_JOINED_DELAY_S)
            override fun onLost(network: Network) = recheck(app, "lost", WIFI_LOST_DELAY_S)
        }
        try {
            manager.registerNetworkCallback(
                NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build(),
                callback,
            )
            wifiCallback = callback
        } catch (error: Exception) {
            Log.w(TAG, "wifi-watch-failed error=${error.javaClass.simpleName}") // The timer still retries.
        }
    }

    private fun recheck(app: Context, wifi: String, delayS: Long) {
        linkThread.schedule({
            runCatching {
                lastAttemptAt = 0L
                check(app, "wifi_$wifi")
            }
        }, delayS, TimeUnit.SECONDS)
    }

    /** Link thread only; one line per change, so a long outage cannot fill the journal. */
    private fun journalLink(app: Context, cause: String) {
        val line = ORDER.joinToString(" ") { "${it.wireName}=${status(it).wire}" } +
            " fixedPort=${fixedPortReady(app)}"
        if (line == lastLinkLine) return
        lastLinkLine = line
        journal(app, "fasttap-link cause=$cause $line")
    }

    private fun journal(app: Context, line: String) {
        Log.i(TAG, line)
        EventJournal(java.io.File(app.filesDir, EventJournal.DIRECTORY_NAME), synchronous = true).recordLogLine(line)
    }

    /** [onDone] runs on the link thread. */
    fun pair(context: Context, code: String, onDone: (Boolean) -> Unit) {
        val app = context.applicationContext
        linkThread.execute {
            val paired = attempt("pair") { open(app).pairWithCode(app, code) }
            if (paired) {
                markPaired(app)
                // The caller may hold a broadcast open: answer before connecting,
                // which can take far longer (ANR on a real phone, 2026-12-24).
                onDone(true)
                lastAttemptAt = 0L
                check(app)
            } else {
                ORDER.filter { isEnabled(app, it) && !isReady(it) }.forEach { statuses[it] = Status.PAIRING_FAILED }
                onDone(false)
            }
        }
    }

    /**
     * Sends one touch by [method] only. A failed touch is never repeated by
     * another method, because part of it may have reached the ride app.
     * Blocks for the length of the press: never call on the main thread.
     */
    fun touch(method: ActionProvider, touch: FastTapProtocol.Touch): Boolean {
        if (!isReady(method) || !FastTapProtocol.valid(touch)) return false
        return try {
            when (method) {
                ActionProvider.BUILT_IN_HELPER -> helper?.send(FastTapProtocol.encode(touch)) ?: false
                ActionProvider.WIRELESS_ADB -> adb?.touch(touch) ?: false
                else -> false
            }
        } catch (error: Exception) {
            Log.w(TAG, "touch-failed method=${method.wireName} error=${error.javaClass.simpleName}")
            // A late reply on this connection must never answer the next touch.
            if (method == ActionProvider.BUILT_IN_HELPER) helper?.close()
            // The next offer uses the next connected method; reconnect at once.
            statuses.replace(method, Status.READY, Status.NOT_CONNECTED)
            appContext?.let { app ->
                linkThread.execute {
                    runCatching {
                        journal(app, "fasttap-touch-failed method=${method.wireName} error=${error.javaClass.simpleName}")
                        lastAttemptAt = 0L
                        check(app, "touch_failed")
                    }
                }
            }
            false
        }
    }

    /** Queues one touch. False when it could not be queued; then [onResult] is never called. */
    fun touchAsync(method: ActionProvider, touch: FastTapProtocol.Touch, onResult: (Boolean) -> Unit): Boolean {
        if (!isReady(method) || !FastTapProtocol.valid(touch)) return false
        tapThread.execute { onResult(touch(method, touch)) }
        return true
    }

    /** Link thread only. */
    private fun check(app: Context, cause: String = "check") {
        val wantHelper = isEnabled(app, ActionProvider.BUILT_IN_HELPER)
        val wantAdb = isEnabled(app, ActionProvider.WIRELESS_ADB)
        if (!wantHelper) stopHelper(app)
        if (!wantAdb) statuses[ActionProvider.WIRELESS_ADB] = Status.OFF
        val helperUp = wantHelper && helperAlive(app)
        val adbUp = wantAdb && adb?.isConnected == true
        val down = buildList {
            if (wantHelper) if (helperUp) set(app, ActionProvider.BUILT_IN_HELPER, Status.READY) else add(ActionProvider.BUILT_IN_HELPER)
            if (wantAdb) if (adbUp) set(app, ActionProvider.WIRELESS_ADB, Status.READY) else add(ActionProvider.WIRELESS_ADB)
        }
        if (down.isNotEmpty()) connect(app, down)
        // The helper does not need the ADB session once it runs.
        if (!wantAdb && adb?.isConnected == true) attempt("disconnect") { adb?.disconnect(); true }
        // Fast tap fully off: close the fixed port again (never left open).
        if (!wantHelper && !wantAdb && fixedPortOpen(app)) {
            attempt("fixed-port-close") { open(app).closeFixedPort() }
            prefs(app).edit().remove(KEY_FIXED_BOOT).apply()
            fixedPortAnswers = null
            journal(app, "fasttap-port state=closed")
        }
        journalLink(app, cause)
    }

    /** What the screens show: opened since the restart and not seen dead since. */
    fun fixedPortReady(context: Context): Boolean = fixedPortOpen(context) && fixedPortAnswers != false

    /** True when ShyBlack opened the fixed port since the last phone restart. */
    fun fixedPortOpen(context: Context): Boolean {
        val saved = prefs(context).getInt(KEY_FIXED_BOOT, -1)
        return saved >= 0 && saved == bootCount(context)
    }

    private fun bootCount(context: Context): Int =
        android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -2)

    private fun connect(app: Context, down: List<ActionProvider>) {
        down.forEach { if (isReady(it)) statuses[it] = Status.NOT_CONNECTED }
        // Premium only: no new connection once the subscription is not valid.
        if (!EntitlementGate.isValid(app)) return
        val now = SystemClock.elapsedRealtime()
        if (lastAttemptAt != 0L && now - lastAttemptAt < RETRY_MS) return
        lastAttemptAt = now
        down.forEach { set(app, it, Status.CONNECTING) }
        val link = open(app)
        var linked = attempt("connect") { link.connectLocal(app) }
        if (linked) markPaired(app)
        if (linked && link.onFixedPort) {
            prefs(app).edit().putInt(KEY_FIXED_BOOT, bootCount(app)).apply()
        } else if (linked) {
            // Owner request 2026-12-24: switch to the fixed port so Wi-Fi can go off.
            val fixed = attempt("fixed-port") { link.openFixedPort() }
            if (fixed) prefs(app).edit().putInt(KEY_FIXED_BOOT, bootCount(app)).apply()
            journal(app, "fasttap-port state=${if (fixed) "opened" else "open_failed"}")
            if (!fixed) linked = attempt("reconnect") { link.connectLocal(app) }
        }
        fixedPortAnswers = linked && link.onFixedPort
        for (method in down) {
            val up = linked && (method == ActionProvider.WIRELESS_ADB || attempt("helper-start") { startHelper(app) })
            set(app, method, if (up) Status.READY else Status.NOT_CONNECTED)
            Log.i(TAG, "link method=${method.wireName} status=${status(method).wire}")
        }
    }

    /** A switch turned off while a connection was being made stays off. */
    private fun set(app: Context, method: ActionProvider, value: Status) {
        statuses[method] = if (isEnabled(app, method)) value else Status.OFF
    }

    private fun helperAlive(app: Context): Boolean {
        val open = helper
        if (open != null) {
            if (attempt("ping") { open.send(FastTapProtocol.PING) }) return true
            open.close()
            helper = null
        }
        // The app may have been restarted while the helper kept running.
        val token = prefs(app).getString(KEY_TOKEN, null) ?: return false
        helper = TapHelperClient.connect(prefs(app).getInt(KEY_PORT, 0), token)
        return helper != null
    }

    private fun startHelper(app: Context): Boolean {
        val link = adb ?: return false
        val token = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val port = link.startHelper(app.applicationInfo.sourceDir, token) ?: return false
        prefs(app).edit().putInt(KEY_PORT, port).putString(KEY_TOKEN, token).apply()
        helper = TapHelperClient.connect(port, token)
        return helper != null
    }

    private fun stopHelper(app: Context) {
        statuses[ActionProvider.BUILT_IN_HELPER] = Status.OFF
        if (prefs(app).getString(KEY_TOKEN, null) == null) return
        attempt("quit") { helperAlive(app) && helper?.send(FastTapProtocol.QUIT) == true }
        helper?.close()
        helper = null
        prefs(app).edit().remove(KEY_PORT).remove(KEY_TOKEN).apply()
    }

    private fun open(app: Context): LocalAdb = adb ?: LocalAdb.open(app).also { adb = it }

    private fun attempt(step: String, block: () -> Boolean): Boolean = try {
        block()
    } catch (error: Throwable) {
        // Class name only: no address, code or key in the log.
        Log.w(TAG, "$step-failed error=${error.javaClass.simpleName}")
        false
    }
}
