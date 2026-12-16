package com.shyblack.shyblack_smart_ride_accepter.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView

/**
 * Visual debug aid: a translucent neon-green rectangle drawn exactly over the
 * detected Match button, plus a diagnostics strip at the top of the screen.
 *
 * Both windows are TYPE_ACCESSIBILITY_OVERLAY (trusted, so they do not occlude
 * the ride app for touch filtering) and FLAG_NOT_TOUCHABLE | FLAG_NOT_FOCUSABLE,
 * so they can never receive or consume the tap. Nothing is drawn over the label
 * text itself: the tap point is shown by tick marks on the box border.
 * Main thread only.
 */
class TargetIndicatorOverlay(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var boxView: View? = null
    private var infoView: TextView? = null
    private var recordId: String? = null
    private var baseInfo: String = ""
    private val hideRunnable = Runnable { hide() }

    /** Screen rect of the box window while shown (see TargetIndicatorGeometry). */
    @Volatile
    var boxWindowBounds: MatchButtonBounds.Box? = null
        private set

    /** True while ShyBlack is showing/acting on an offer target (dispatch, verification, linger). */
    val isShowing: Boolean get() = boxView != null || infoView != null

    fun isShowingFor(id: String): Boolean = recordId == id && (boxView != null || infoView != null)

    /**
     * Shows the indicator, then calls [onShown] once it has been on screen for
     * two frames (with a time cap). [onShown] receives false if the overlay
     * could not be added; the caller decides what to do then.
     */
    fun show(
        id: String,
        button: MatchButtonBounds.Box,
        tapX: Int,
        tapY: Int,
        info: String,
        keepClear: MatchButtonBounds.Box? = null,
        onShown: (Boolean) -> Unit,
    ) {
        hide()
        handler.removeCallbacks(hideRunnable)
        val stroke = dp(3f)
        val win = TargetIndicatorGeometry.windowRect(
            TargetIndicatorGeometry.clearOf(button, keepClear, stroke),
            stroke,
        )
        val box = BoxView(service, stroke.toFloat(), tapX - win.left, tapY - win.top, drawFill = keepClear == null)
        val strip = TextView(service).apply {
            text = info
            setTextColor(ACCENT)
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setBackgroundColor(0xE60B0F0D.toInt())
            val p = dp(8f)
            setPadding(p, p / 2, p, p / 2)
        }
        try {
            windowManager.addView(box, params(win.left, win.top, win.width, win.height))
            boxView = box
            boxWindowBounds = win
            windowManager.addView(
                strip,
                params(0, INFO_TOP_PX, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT),
            )
            infoView = strip
        } catch (error: Exception) {
            Log.w(TAG, "indicator add failed: ${error.javaClass.simpleName}")
            hide()
            onShown(false)
            return
        }
        recordId = id
        baseInfo = info
        var done = false
        val finish = {
            if (!done) {
                done = true
                onShown(true)
            }
        }
        box.postOnAnimation { box.postOnAnimation { finish() } }
        handler.postDelayed({ finish() }, SHOW_CAP_MS)
    }

    /** Appends the outcome to the strip and keeps everything visible for [visibleMs]. */
    fun update(id: String, line: String, visibleMs: Long = VISIBLE_MS) {
        if (recordId != id) return
        baseInfo = "$baseInfo\n$line"
        infoView?.text = baseInfo
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, visibleMs)
    }

    /**
     * Removes only the green box (keeps the strip) once the target is no longer
     * confirmed on screen, so a stale box never sits over unrelated elements.
     */
    fun hideBox(id: String) {
        if (recordId != id) return
        boxView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        boxView = null
        boxWindowBounds = null
    }

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        boxView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        infoView?.let { runCatching { windowManager.removeViewImmediate(it) } }
        boxView = null
        infoView = null
        boxWindowBounds = null
        recordId = null
    }

    private fun params(x: Int, y: Int, w: Int, h: Int) = WindowManager.LayoutParams(
        w,
        h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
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

    private class BoxView(
        context: Context,
        private val stroke: Float,
        private val tapX: Int,
        private val tapY: Int,
        private val drawFill: Boolean,
    ) : View(context) {
        private val fill = Paint().apply { color = Color.argb(0x38, 0x3B, 0xFF, 0x8F) }
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            style = Paint.Style.STROKE
            strokeWidth = stroke
        }
        private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ACCENT
            strokeWidth = stroke
        }

        override fun onDraw(canvas: Canvas) {
            val half = stroke / 2
            val w = width.toFloat()
            val h = height.toFloat()
            if (drawFill) canvas.drawRect(half, half, w - half, h - half, fill)
            canvas.drawRect(half, half, w - half, h - half, border)
            // Tap-point ticks on the border (never over the label text).
            val t = stroke * 4
            canvas.drawLine(tapX.toFloat(), 0f, tapX.toFloat(), t, tick)
            canvas.drawLine(tapX.toFloat(), h - t, tapX.toFloat(), h, tick)
            canvas.drawLine(0f, tapY.toFloat(), t, tapY.toFloat(), tick)
            canvas.drawLine(w - t, tapY.toFloat(), w, tapY.toFloat(), tick)
        }
    }

    companion object {
        private const val TAG = "ShyBlackDiag"
        const val WINDOW_TITLE = "ShyBlack target indicator"
        val ACCENT = 0xFF3BFF8F.toInt()
        /** How long the box and diagnostics stay on screen after the attempt. */
        const val VISIBLE_MS = 2_500L
        private const val SHOW_CAP_MS = 120L
        /** Below the status bar, well above any bottom offer card. */
        private const val INFO_TOP_PX = 130
    }
}
