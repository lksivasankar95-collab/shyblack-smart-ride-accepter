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

        /** Verified paid subscription (Premium). */
        fun premium(): Boolean

        /** Platforms whose offer card ShyBlack sees on screen right now. */
        fun offerPlatforms(): Set<RidePlatform>

        /** A tap was delivered over [platform] (for the History label). */
        fun onTapDelivered(platform: RidePlatform)

        /** Start time of the current offer run of [platform] (new offer = new value), or null. */
        fun offerRunStart(platform: RidePlatform): Long?
    }

    private val handler = Handler(Looper.getMainLooper())
    private val store = MultiClickerStore(service)
    private val overlay = MultiClickerPositionOverlay(service)
    private val markers = MultiClickerTargetMarkers(service)
    private var running = false
    private var tapInFlight = false
    private var cursor = 0
    private var premiumCached = false
    private var premiumCheckedAt = 0L

    /** Taps sent per platform for its current offer run (run start, taps). */
    private val offerTaps = mutableMapOf<RidePlatform, Pair<Long, Int>>()

    private fun tapsThisOffer(platform: RidePlatform?): Int {
        if (platform == null) return 0
        val run = runCatching { signals.offerRunStart(platform) }.getOrNull() ?: return 0
        val (start, count) = offerTaps[platform] ?: return 0
        return if (start == run) count else 0
    }

    private fun countTap(platform: RidePlatform?) {
        if (platform == null) return
        val run = runCatching { signals.offerRunStart(platform) }.getOrNull() ?: return
        val (start, count) = offerTaps[platform] ?: (run to 0)
        offerTaps[platform] = run to (if (start == run) count + 1 else 1)
    }

    @Volatile var lastReason: MultiClickerPolicy.Reason = MultiClickerPolicy.Reason.OFF
        private set

    @Volatile var taps: Long = 0
        private set

    @Volatile var lastTapAtMs: Long = 0
        private set

    val positioning: Boolean get() = overlay.isShowing

    /** Screen rectangles of the green target rings shown now (any thread). */
    val markerBounds: List<MultiClickerPolicy.MarkerBox> get() = markers.bounds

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
        markers.hide()
        if (active === this) active = null
    }

    /**
     * Shows the draggable crosshair for point [index] (null = add a new point);
     * tapping pauses until Save or Cancel. Returns an error message, or null.
     */
    fun startPositioning(platform: RidePlatform, index: Int?): String? {
        if (!running) return "Accessibility service is not running"
        if (platform !in MultiClickerPolicy.clickerPlatforms) return "${platform.displayName} cannot have a clicker yet"
        val points = store.points(platform)
        if (index == null && points.size >= MultiClickerPolicy.MAX_POINTS) {
            return "Up to ${MultiClickerPolicy.MAX_POINTS} points"
        }
        if (index != null && index !in points.indices) return "That point no longer exists"
        val (width, height) = displaySize()
        val existing = index?.let { points[it] }?.takeIf { it.x < width && it.y < height }
        val startX = existing?.x ?: (width / 2)
        val startY = existing?.y ?: (height / 2)
        val others = points.withIndex()
            .filter { it.index != index && it.value.x < width && it.value.y < height }
            .map { (it.index + 1) to (it.value.x to it.value.y) }
        overlay.show(number = (index ?: points.size) + 1, startX, startY, others) { point ->
            if (point != null) {
                val (w, h) = displaySize()
                val tapPoint = MultiClickerPolicy.TapPoint(
                    point.first.coerceIn(0, w - 1), point.second.coerceIn(0, h - 1), w, h, platform,
                )
                val saved = if (index == null) {
                    store.addPoint(platform, tapPoint)
                } else {
                    store.updatePoint(platform, index, tapPoint)
                }
                Log.i(TAG, "point-saved source=drag platform=${platform.wireName} index=${index ?: "new"} ok=$saved x=${tapPoint.x} y=${tapPoint.y} display=${w}x$h")
            }
        }
        return if (overlay.isShowing) null else "Could not show the position marker"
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
            point = MultiClickerPolicy.pointAt(config.points, cursor),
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
            premium = premium(),
            offerPlatforms = safeSet { signals.offerPlatforms() },
        )
        // Green rings at the saved points while the clicker is active.
        markers.update(
            if (MultiClickerPolicy.showTargets(base)) {
                MultiClickerPolicy.visibleMarkers(config.points, width, height)
            } else {
                emptyList()
            },
        )
        // Cheap global gates first; windows are read only when they all pass.
        var decision = MultiClickerPolicy.decide(base)
        var tapped: MultiClickerPolicy.TapPoint? = null
        var tappedKey = ""
        var lastPackage: String? = null
        if (decision.reason.pointSpecific) {
            // Try each point once, in order from the cursor; a point over a
            // non-ride window (or saved before a rotation) is skipped.
            repeat@ for (attempt in config.points.indices) {
                val point = MultiClickerPolicy.pointAt(config.points, cursor) ?: break
                val key = keyOf(config.points, cursor)
                lastPackage = packageAt(point.x, point.y)
                decision = MultiClickerPolicy.decide(
                    base.copy(
                        point = point,
                        targetPackage = lastPackage,
                        tapsThisOffer = tapsThisOffer(point.platform ?: RidePlatform.fromPackage(lastPackage)),
                    ),
                )
                cursor = MultiClickerPolicy.nextIndex(cursor, config.points.size)
                if (decision.tap) {
                    tapped = point
                    tappedKey = key
                    break
                }
                if (!decision.reason.pointSpecific) break
            }
        }
        if (decision.reason != lastReason) {
            // Point-specific skips name the window under the last point tried
            // (e.g. no_offer over Uber vs. a point over a non-ride window).
            Log.i(TAG, "state ${lastReason.wireName}->${decision.reason.wireName} pkg=${lastPackage ?: "-"} live=${base.offerPlatforms.joinToString(",") { it.wireName }}")
            lastReason = decision.reason
        }
        if (tapped != null) dispatchTap(tappedKey, tapped.x, tapped.y, decision.platform, config.showUi)
        return if (tapped != null) {
            config.intervalMs
        } else if (decision.reason == MultiClickerPolicy.Reason.TAP_IN_FLIGHT) {
            MultiClickerPolicy.inFlightDelay(config.intervalMs)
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

    /** Ring key of the point at [cursor]: its platform and its index within that platform. */
    private fun keyOf(points: List<MultiClickerPolicy.TapPoint>, cursor: Int): String {
        if (points.isEmpty()) return ""
        val at = cursor.mod(points.size)
        val platform = points[at].platform
        val index = (0 until at).count { points[it].platform == platform }
        return MultiClickerPolicy.markerKey(platform, index)
    }

    private fun dispatchTap(key: String, x: Int, y: Int, platform: RidePlatform?, showUi: Boolean) {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, MultiClickerPolicy.tapDurationMs(platform)))
            .build()
        // Last gate, immediately before the tap (same rule as auto-accept).
        if (signals.phoneCallBlocks()) return
        tapInFlight = true
        countTap(platform)
        val sent = try {
            service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        tapInFlight = false
                        taps++
                        lastTapAtMs = System.currentTimeMillis()
                        if (platform != null) runCatching { signals.onTapDelivered(platform) }
                        tapResult(key, x, y, platform, completed = true, showUi = showUi)
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        tapInFlight = false
                        tapResult(key, x, y, platform, completed = false, showUi = showUi)
                    }
                },
                handler,
            )
        } catch (error: Exception) {
            Log.w(TAG, "tap failed: ${error.javaClass.simpleName}")
            false
        }
        if (!sent) tapInFlight = false
    }

    /**
     * One line per tap (point, where, which app, completed/cancelled) and,
     * when the clicker is shown, a pulse in that point's ring: green =
     * Android delivered the tap ("tap sent", not "accepted"), red = cancelled.
     */
    private fun tapResult(key: String, x: Int, y: Int, platform: RidePlatform?, completed: Boolean, showUi: Boolean) {
        Log.i(
            TAG,
            "tap point=$key x=$x y=$y platform=${platform?.wireName ?: "-"} " +
                "result=${if (completed) "completed" else "cancelled"} offerTaps=${tapsThisOffer(platform)} taps=$taps",
        )
        if (showUi) runCatching { markers.pulse(key, completed) }
    }

    /** Premium is re-verified at most every [PREMIUM_CHECK_MS] (signature check is not free). */
    private fun premium(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (premiumCheckedAt == 0L || now - premiumCheckedAt > PREMIUM_CHECK_MS) {
            premiumCached = safe { signals.premium() }
            premiumCheckedAt = now
        }
        return premiumCached
    }

    private inline fun safeSet(block: () -> Set<RidePlatform>): Set<RidePlatform> = try {
        block()
    } catch (_: Exception) {
        emptySet()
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
        private const val PREMIUM_CHECK_MS = 30_000L

        /** The running controller (set by the accessibility service), for MainActivity. */
        @Volatile var active: MultiClickerController? = null
            private set
    }
}
