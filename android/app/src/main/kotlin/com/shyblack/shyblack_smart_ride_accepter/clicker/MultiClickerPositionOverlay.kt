package com.shyblack.shyblack_smart_ride_accepter.clicker

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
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
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Drag-to-set overlay for one multi-clicker point: a draggable, numbered
 * neon crosshair (its centre is the tap point), small numbered markers for
 * the other saved points (not touchable), and a bar with the live
 * coordinates, Save and Cancel. TYPE_ACCESSIBILITY_OVERLAY, so it needs no
 * SYSTEM_ALERT_WINDOW. Shown only while positioning; while tapping, only the
 * non-touchable green rings of [MultiClickerTargetMarkers] mark the points.
 * Main thread only.
 */
class MultiClickerPositionOverlay(private val service: AccessibilityService) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var crosshair: View? = null
    private var bar: View? = null
    private val markers = mutableListOf<View>()
    private var crosshairParams: WindowManager.LayoutParams? = null
    private var coords: TextView? = null
    private var title: String = ""

    val isShowing: Boolean get() = crosshair != null

    /**
     * Shows crosshair number [number] at ([startX], [startY]) and the other
     * points as markers; calls [onDone] with the chosen centre on Save, or
     * null on Cancel.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun show(
        number: Int,
        startX: Int,
        startY: Int,
        others: List<Pair<Int, Pair<Int, Int>>>,
        onDone: (Pair<Int, Int>?) -> Unit,
    ) {
        hide()
        title = "Point $number"
        val size = dp(CROSSHAIR_DP)
        val markerSize = dp(MARKER_DP)
        val cross = PointView(service, number.toString(), filled = true)
        val crossParams = params(startX - size / 2, startY - size / 2, size, size, touchable = true)
        var downRawX = 0f
        var downRawY = 0f
        var startParamX = 0
        var startParamY = 0
        cross.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startParamX = crossParams.x
                    startParamY = crossParams.y
                }
                MotionEvent.ACTION_MOVE -> {
                    crossParams.x = startParamX + (event.rawX - downRawX).toInt()
                    crossParams.y = startParamY + (event.rawY - downRawY).toInt()
                    runCatching { windowManager.updateViewLayout(cross, crossParams) }
                    updateCoords()
                }
            }
            true
        }

        val label = TextView(service).apply {
            setTextColor(ACCENT)
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            val p = dp(8f)
            setPadding(p, 0, p, 0)
        }
        val save = Button(service).apply {
            text = "Save"
            setOnClickListener {
                val point = centre()
                hide()
                onDone(point)
            }
        }
        val cancel = Button(service).apply {
            text = "Cancel"
            setOnClickListener {
                hide()
                onDone(null)
            }
        }
        val barView = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(0xF00B0F0D.toInt())
            val p = dp(6f)
            setPadding(p, p, p, p)
            addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(save)
            addView(cancel)
        }
        try {
            for ((otherNumber, point) in others) {
                val marker = PointView(service, otherNumber.toString(), filled = false)
                windowManager.addView(
                    marker,
                    params(point.first - markerSize / 2, point.second - markerSize / 2, markerSize, markerSize, touchable = false),
                )
                markers += marker
            }
            windowManager.addView(cross, crossParams)
            crosshair = cross
            crosshairParams = crossParams
            coords = label
            windowManager.addView(
                barView,
                params(0, BAR_TOP_PX, WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT, touchable = true),
            )
            bar = barView
            updateCoords()
        } catch (error: Exception) {
            Log.w(TAG, "position overlay add failed: ${error.javaClass.simpleName}")
            hide()
            onDone(null)
        }
    }

    fun hide() {
        crosshair?.let { runCatching { windowManager.removeViewImmediate(it) } }
        bar?.let { runCatching { windowManager.removeViewImmediate(it) } }
        markers.forEach { runCatching { windowManager.removeViewImmediate(it) } }
        markers.clear()
        crosshair = null
        bar = null
        crosshairParams = null
        coords = null
    }

    private fun centre(): Pair<Int, Int>? {
        val p = crosshairParams ?: return null
        val size = dp(CROSSHAIR_DP)
        return (p.x + size / 2) to (p.y + size / 2)
    }

    private fun updateCoords() {
        val point = centre() ?: return
        coords?.text = "$title  X ${point.first}  Y ${point.second}"
    }

    private fun params(x: Int, y: Int, w: Int, h: Int, touchable: Boolean) = WindowManager.LayoutParams(
        w,
        h,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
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

    /** Numbered circle with a crosshair; [filled] = the one being dragged. */
    private class PointView(context: Context, private val number: String, private val filled: Boolean) : View(context) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (filled) ACCENT else AMBER
            style = Paint.Style.STROKE
            strokeWidth = 5f
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (filled) Color.argb(0x40, 0x3B, 0xFF, 0x8F) else Color.argb(0x30, 0xFF, 0xC2, 0x4B)
        }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (filled) ACCENT else AMBER
            strokeWidth = 3f
        }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            typeface = Typeface.DEFAULT_BOLD
            textAlign = Paint.Align.CENTER
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = width / 2f - 4f
            canvas.drawCircle(cx, cy, r, fill)
            canvas.drawCircle(cx, cy, r, ring)
            canvas.drawLine(cx, 0f, cx, height.toFloat(), line)
            canvas.drawLine(0f, cy, width.toFloat(), cy, line)
            text.textSize = width / 3.2f
            canvas.drawText(number, cx + r / 2.2f, cy - r / 3.5f, text)
        }
    }

    companion object {
        private const val TAG = "ShyBlackClicker"
        const val WINDOW_TITLE = "ShyBlack multi-clicker position"
        private val ACCENT = 0xFF3BFF8F.toInt()
        private val AMBER = 0xFFFFC24B.toInt()
        private const val CROSSHAIR_DP = 72f
        private const val MARKER_DP = 40f
        private const val BAR_TOP_PX = 130
    }
}
