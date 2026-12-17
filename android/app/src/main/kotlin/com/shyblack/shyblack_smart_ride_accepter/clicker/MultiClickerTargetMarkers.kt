package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/**
 * Owner request 2026-12-16: while the multi-clicker is active (enabled and
 * monitoring started), every saved tap point is shown on screen as a small
 * numbered GREEN ring, so the driver can see where the taps go.
 *
 * The rings are TYPE_ACCESSIBILITY_OVERLAY and FLAG_NOT_TOUCHABLE: they never
 * receive touches, so the taps (and the driver's own touches) pass through to
 * the app underneath. [bounds] lets the auto-accept dispatch check recognise
 * these rings, so a ring never counts as a window "covering" an Accept button.
 * Main thread only, except [bounds] (a read-only snapshot).
 */
class MultiClickerTargetMarkers(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val views = mutableMapOf<String, View>()
    private var shown: List<MultiClickerPolicy.Marker> = emptyList()

    /** Screen rectangles of the rings currently shown. */
    @Volatile var bounds: List<MultiClickerPolicy.MarkerBox> = emptyList()
        private set

    val isShowing: Boolean get() = views.isNotEmpty()

    /** Shows exactly [markers] (labelled e.g. "U1"); empty hides them. */
    fun update(markers: List<MultiClickerPolicy.Marker>) {
        if (markers == shown) return
        hide()
        if (markers.isEmpty()) return
        val size = dp(MARKER_DP)
        val rects = mutableListOf<MultiClickerPolicy.MarkerBox>()
        try {
            for (marker in markers) {
                val left = marker.x - size / 2
                val top = marker.y - size / 2
                val view = RingView(service, marker.label)
                windowManager.addView(view, params(left, top, size))
                views[marker.key] = view
                rects += MultiClickerPolicy.MarkerBox(left, top, left + size, top + size)
            }
            shown = markers
            bounds = rects
        } catch (error: Exception) {
            Log.w(TAG, "target markers add failed: ${error.javaClass.simpleName}")
            hide()
        }
    }

    /**
     * Owner request 2026-12-17: one pulse per tap inside ring [index] (drawn
     * in the existing ring window, never a new window). Green = delivered,
     * red = cancelled. No-op when the ring is not shown.
     */
    fun pulse(key: String, delivered: Boolean) {
        (views[key] as? RingView)?.pulse(delivered)
    }

    fun hide() {
        views.values.forEach { runCatching { windowManager.removeViewImmediate(it) } }
        views.clear()
        shown = emptyList()
        bounds = emptyList()
    }

    private fun params(x: Int, y: Int, size: Int) = WindowManager.LayoutParams(
        size,
        size,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        this.x = x
        this.y = y
        title = WINDOW_TITLE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            fitInsetsTypes = 0
            layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
    }

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, service.resources.displayMetrics).toInt()

    /** Green ring with a centre dot and its number. */
    private class RingView(context: Context, private val number: String) : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = GREEN
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(0x33, 0x3B, 0xFF, 0x8F)
        }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GREEN }
        private val flash = Paint(Paint.ANTI_ALIAS_FLAG)
        private var pulseStart = 0L
        private var pulseColor = GREEN

        fun pulse(delivered: Boolean) {
            pulseColor = if (delivered) GREEN else RED
            pulseStart = android.os.SystemClock.uptimeMillis()
            invalidate()
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
            setShadowLayer(3f, 0f, 0f, Color.BLACK)
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = width / 2f - 4f
            canvas.drawCircle(cx, cy, r, fill)
            canvas.drawCircle(cx, cy, r, ring)
            canvas.drawCircle(cx, cy, 4f, dot)
            text.textSize = width / 3f
            canvas.drawText(number, cx + r / 2f, cy - r / 4f, text)
            // Tap pulse: a filled disc that grows from the centre and fades.
            val age = android.os.SystemClock.uptimeMillis() - pulseStart
            if (pulseStart != 0L && age < PULSE_MS) {
                val t = age / PULSE_MS.toFloat()
                flash.color = pulseColor
                flash.alpha = (200 * (1f - t)).toInt()
                canvas.drawCircle(cx, cy, r * (0.3f + 0.7f * t), flash)
                postInvalidateOnAnimation()
            }
        }
    }

    companion object {
        private const val TAG = "ShyBlackClicker"
        const val WINDOW_TITLE = "ShyBlack multi-clicker targets"
        private val GREEN = 0xFF3BFF8F.toInt()
        private val RED = 0xFFFF4D4D.toInt()
        private const val PULSE_MS = 220L
        private const val MARKER_DP = 36f
    }
}
