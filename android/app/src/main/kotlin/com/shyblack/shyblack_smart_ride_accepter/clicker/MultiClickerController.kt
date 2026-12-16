package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityWindowInfo
import com.shyblack.shyblack_smart_ride_accepter.platform.ComplianceGate
import com.shyblack.shyblack_smart_ride_accepter.platform.RidePlatform

/**
 * Runs the multi-clicker inside ShyBlack's accessibility service. Every tick
 * re-evaluates [MultiClickerPolicy] with live state; only a TAP decision
 * dispatches one accessibility tap at the saved position. Main thread only.
 *
 * The service supplies its existing safety signals through [Signals], so the
 * clicker uses exactly the same call gate, UPI/secure-app state and
 * monitoring state as auto-accept.
 */
class MultiClickerController(
    private val service: AccessibilityService,
    private val signals: Signals,
) {
    interface Signals {
        fun monitoringRunning(): Boolean
        fun phoneCallBlocks(): Boolean
        fun secureAppActive(): Boolean
        fun shyBlackActing(): Boolean
        fun enabledPlatforms(): Set<RidePlatform>
        fun packageForWindow(windowId: Int): String?
    }

    private val handler = Handler(Looper.getMainLooper())
    private val store = MultiClickerStore(service)
    private val overlay = MultiClickerPositionOverlay(service)
    private var running = false
    private var tapInFlight = false

    @Volatile var lastReason: MultiClickerPolicy.Reason = MultiClickerPolicy.Reason.OFF
        private set

    @Volatile var taps: Long = 0
        private set

    @Volatile var lastTapAtMs: Long = 0
        private set

    val positioning: Boolean get() = overlay.isShowing

    private val tick = object : Runnable {
        override fun run() {
            if (!running) return
            val delay = runTick()
            handler.postDelayed(this, delay)
        }
    }

    fun start() {
        if (running) return
        running = true
        active = this
        handler.post(tick)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(tick)
        overlay.hide()
        if (active === this) active = null
    }

    /** Shows the draggable crosshair; tapping pauses until Save or Cancel. */
    fun startPositioning(): Boolean {
        if (!running) return false
        val config = store.load()
        val (width, height) = displaySize()
        val startX = if (config.hasPosition && config.x < width) config.x else width / 2
        val startY = if (config.hasPosition && config.y < height) config.y else height / 2
        overlay.show(startX, startY) { point ->
            if (point != null) {
                val (w, h) = displaySize()
                val x = point.first.coerceIn(0, w - 1)
                val y = point.second.coerceIn(0, h - 1)
                store.setPosition(x, y, w, h)
                Log.i(TAG, "position-saved source=drag x=$x y=$y display=${w}x$h")
            }
        }
        return overlay.isShowing
    }

    fun displaySize(): Pair<Int, Int> {
        val wm = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            @Suppress("DEPRECATION")
            val point = Point().also { wm.defaultDisplay.getRealSize(it) }
            point.x to point.y
        }
    }

    /** One evaluation; returns the delay before the next tick. */
    private fun runTick(): Long {
        val config = store.load()
        val (width, height) = displaySize()
        val base = MultiClickerPolicy.Inputs(
            config = config,
            complianceAuthorized = ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED,
            monitoringRunning = safe { signals.monitoringRunning() },
            positioning = overlay.isShowing,
            displayWidth = width,
            displayHeight = height,
            screenInteractive = safe {
                (service.getSystemService(Context.POWER_SERVICE) as PowerManager).isInteractive
            },
            phoneCallBlocks = !safe { !signals.phoneCallBlocks() },
            secureAppActive = !safe { !signals.secureAppActive() },
            shyBlackActing = !safe { !signals.shyBlackActing() },
            previousTapInFlight = tapInFlight,
            targetPackage = null,
            enabledPlatforms = signals.enabledPlatforms(),
        )
        // Cheap gates first; read windows only when everything else allows a tap.
        var decision = MultiClickerPolicy.decide(base)
        if (decision.reason == MultiClickerPolicy.Reason.NOT_RIDE_APP) {
            decision = MultiClickerPolicy.decide(base.copy(targetPackage = packageAt(config.x, config.y)))
        }
        if (decision.reason != lastReason) {
            Log.i(TAG, "state ${lastReason.wireName}->${decision.reason.wireName}")
            lastReason = decision.reason
        }
        if (decision.tap) dispatchTap(config.x, config.y, decision.platform)
        return if (decision.tap || decision.reason == MultiClickerPolicy.Reason.TAP_IN_FLIGHT) {
            config.intervalMs
        } else {
            IDLE_CHECK_MS
        }
    }

    /** Package of the topmost window (excluding ShyBlack's accessibility overlays) under the point. */
    private fun packageAt(x: Int, y: Int): String? = try {
        val bounds = Rect()
        service.windows
            .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .filter { window ->
                window.getBoundsInScreen(bounds)
                bounds.contains(x, y)
            }
            .maxByOrNull { it.layer }
            ?.let { window ->
                window.root?.packageName?.toString() ?: signals.packageForWindow(window.id)
            }
    } catch (_: Exception) {
        null
    }

    private fun dispatchTap(x: Int, y: Int, platform: RidePlatform?) {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, MultiClickerPolicy.tapDurationMs(platform)))
            .build()
        // Last gate, immediately before the tap (same rule as auto-accept).
        if (signals.phoneCallBlocks()) return
        tapInFlight = true
        val sent = try {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        tapInFlight = false
                        taps++
                        lastTapAtMs = System.currentTimeMillis()
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        tapInFlight = false
                    }
                },
                handler,
            )
        } catch (error: Exception) {
            Log.w(TAG, "tap failed: ${error.javaClass.simpleName}")
            false
        }
        if (!sent) tapInFlight = false
        if (taps % LOG_EVERY_TAPS == 0L) {
            Log.i(TAG, "taps=$taps platform=${platform?.wireName} at=${SystemClock.elapsedRealtime()}")
        }
    }

    /** Any failure reading a safety signal counts as "blocked" (fail closed). */
    private inline fun safe(block: () -> Boolean): Boolean = try {
        block()
    } catch (_: Exception) {
        false
    }

    companion object {
        private const val TAG = "ShyBlackClicker"
        private const val IDLE_CHECK_MS = 1_000L
        private const val LOG_EVERY_TAPS = 50L

        /** The running controller (set by the accessibility service), for MainActivity. */
        @Volatile var active: MultiClickerController? = null
            private set
    }
}
