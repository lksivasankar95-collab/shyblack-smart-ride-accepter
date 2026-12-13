package com.shyblack.shyblack_smart_ride_accepter.floating

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.shyblack.shyblack_smart_ride_accepter.database.DetectionStore
import com.shyblack.shyblack_smart_ride_accepter.database.MonitoringSettings
import java.lang.ref.WeakReference
import java.util.Locale

class FloatingControlPanel(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onStart()
        fun onPauseOrResume()
        fun onStop()
    }

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: LinearLayout? = null
    private var statusDot: View? = null
    private var statusText: TextView? = null
    private var fareText: TextView? = null
    private var primaryButton: TextView? = null
    private var attached = false
    private var layoutParams: WindowManager.LayoutParams? = null
    private var currentStatus = DetectionStore.STATUS_STOPPED

    val isShowing: Boolean
        get() = attached

    fun show(settings: MonitoringSettings, status: String) {
        if (!Settings.canDrawOverlays(context)) return
        val view = root ?: buildView().also { root = it }
        view.visibility = View.VISIBLE
        update(settings, status)
        if (!attached) {
            val params = buildLayoutParams()
            layoutParams = params
            try {
                windowManager.addView(view, params)
                attached = true
                active = WeakReference(this)
            } catch (_: Exception) {
                attached = false
            }
        }
    }

    fun update(settings: MonitoringSettings, status: String) {
        currentStatus = status
        val fare = if (settings.minimumFare == settings.minimumFare.toLong().toDouble()) {
            "₹${settings.minimumFare.toLong()}"
        } else {
            String.format(Locale.US, "₹%.2f", settings.minimumFare)
        }
        fareText?.text = fare
        statusText?.text = when (status) {
            DetectionStore.STATUS_RUNNING -> "RUNNING"
            DetectionStore.STATUS_PAUSED -> "PAUSED"
            DetectionStore.STATUS_STARTING -> "STARTING"
            DetectionStore.STATUS_ERROR -> "ERROR"
            else -> "STOPPED"
        }
        val color = when (status) {
            DetectionStore.STATUS_RUNNING -> COLOR_NEON
            DetectionStore.STATUS_PAUSED -> COLOR_AMBER
            DetectionStore.STATUS_ERROR -> COLOR_RED
            else -> COLOR_MUTED
        }
        statusText?.setTextColor(color)
        statusDot?.background = circle(color)
        primaryButton?.text = when (status) {
            DetectionStore.STATUS_RUNNING -> "PAUSE"
            DetectionStore.STATUS_PAUSED -> "RESUME"
            else -> "START"
        }
    }

    fun remove() {
        mainHandler.removeCallbacks(restoreRunnable)
        if (active?.get() === this) active = null
        val view = root
        if (attached && view != null) {
            try {
                windowManager.removeView(view)
            } catch (_: Exception) {
                // View may already be detached.
            }
        }
        attached = false
    }

    private fun buildView(): LinearLayout {
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(12))
            background = roundedFill(0xF20B100D.toInt(), COLOR_BORDER, dp(18).toFloat())
            elevation = dp(10).toFloat()
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(2), 0, dp(8))
        }
        val brand = TextView(context).apply {
            text = "SHYBLACK"
            setTextColor(COLOR_NEON)
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.18f
        }
        val dot = View(context).apply {
            background = circle(COLOR_MUTED)
        }
        val status = TextView(context).apply {
            text = "STOPPED"
            setTextColor(COLOR_MUTED)
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.08f
            setPadding(dp(5), 0, 0, 0)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, dp(18), 1f))
        header.addView(dot, LinearLayout.LayoutParams(dp(6), dp(6)))
        header.addView(status)
        statusDot = dot
        statusText = status

        val fareRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.BOTTOM
            setPadding(0, dp(2), 0, dp(10))
        }
        val fare = TextView(context).apply {
            text = "₹50"
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val fareLabel = TextView(context).apply {
            text = "MIN"
            setTextColor(COLOR_MUTED)
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.1f
            setPadding(dp(6), 0, 0, dp(4))
        }
        fareRow.addView(fare)
        fareRow.addView(fareLabel)
        fareText = fare

        val buttons = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val primary = actionButton("START", COLOR_NEON, Color.rgb(0, 27, 13))
        primary.setOnClickListener {
            when (currentStatus) {
                DetectionStore.STATUS_RUNNING,
                DetectionStore.STATUS_PAUSED -> listener.onPauseOrResume()

                else -> listener.onStart()
            }
        }
        val stop = actionButton("STOP", COLOR_RED, COLOR_RED)
        stop.background = roundedFill(Color.TRANSPARENT, COLOR_RED, dp(9).toFloat())
        stop.setOnClickListener { listener.onStop() }
        buttons.addView(primary, LinearLayout.LayoutParams(0, dp(34), 1.1f))
        buttons.addView(
            stop,
            LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                marginStart = dp(7)
            },
        )
        primaryButton = primary

        root.addView(header, LinearLayout.LayoutParams.MATCH_PARENT, dp(22))
        root.addView(fareRow, LinearLayout.LayoutParams.MATCH_PARENT, dp(38))
        root.addView(buttons, LinearLayout.LayoutParams.MATCH_PARENT, dp(34))

        header.setOnTouchListener(DragTouchListener())
        return root
    }

    private fun actionButton(label: String, textColor: Int, fillColor: Int): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            textSize = 9f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            letterSpacing = 0.06f
            background = roundedFill(fillColor, fillColor, dp(9).toFloat())
        }
    }

    private fun buildLayoutParams(): WindowManager.LayoutParams {
        return WindowManager.LayoutParams(
            dp(208),
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(18)
            y = dp(150)
        }
    }

    private fun roundedFill(fill: Int, stroke: Int, radius: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(fill)
            setStroke(dp(1), stroke)
        }
    }

    private fun circle(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    private fun dp(value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }

    private inner class DragTouchListener : View.OnTouchListener {
        private var initialX = 0
        private var initialY = 0
        private var touchX = 0f
        private var touchY = 0f

        override fun onTouch(view: View, event: MotionEvent): Boolean {
            val params = layoutParams ?: return false
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    val rootView = root ?: return false
                    if (attached) {
                        try {
                            windowManager.updateViewLayout(rootView, params)
                        } catch (_: Exception) {
                            return false
                        }
                    }
                    return true
                }
            }
            return false
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var hiddenUntilUptime = 0L
    private val restoreRunnable = Runnable { restoreAfterTap() }

    /** On-screen rectangle of the panel window, or null when not attached. */
    fun screenRect(): Rect? {
        val view = root ?: return null
        if (!attached || view.width <= 0 || view.height <= 0) return null
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
    }

    /**
     * U8: hide the panel window while ShyBlack taps a ride app. The panel is an
     * untrusted TYPE_APPLICATION_OVERLAY; while it overlaps the offer card the
     * ride app's touches carry FLAG_WINDOW_IS_PARTIALLY_OBSCURED, which apps can
     * reject as tapjacking (REAL DEVICE 11:11:33: Uber Confirm tap dispatched and
     * completed, card unchanged). View GONE makes the window invisible to input.
     */
    fun hideForTap(durationMs: Long) {
        val view = root ?: return
        if (!attached) return
        hiddenUntilUptime = maxOf(hiddenUntilUptime, SystemClock.uptimeMillis() + durationMs)
        view.visibility = View.GONE
        mainHandler.removeCallbacks(restoreRunnable)
        mainHandler.postAtTime(restoreRunnable, hiddenUntilUptime)
    }

    private fun restoreAfterTap() {
        if (SystemClock.uptimeMillis() < hiddenUntilUptime) {
            mainHandler.postAtTime(restoreRunnable, hiddenUntilUptime)
            return
        }
        root?.visibility = View.VISIBLE
    }

    companion object {
        @Volatile
        private var active: WeakReference<FloatingControlPanel>? = null

        /** Main thread only. No-op when no panel is attached. */
        fun hideActiveForTap(durationMs: Long) {
            active?.get()?.hideForTap(durationMs)
        }

        /** Main thread only. */
        fun activeScreenRect(): Rect? = active?.get()?.screenRect()

        private val COLOR_NEON = Color.rgb(0x3B, 0xFF, 0x8F)
        private val COLOR_AMBER = Color.rgb(0xFF, 0xC2, 0x4B)
        private val COLOR_RED = Color.rgb(0xFF, 0x5A, 0x5F)
        private val COLOR_MUTED = Color.rgb(0x94, 0xA4, 0x9A)
        private val COLOR_BORDER = Color.rgb(0x24, 0x32, 0x29)
    }
}
