package com.shyblack.shyblack_smart_ride_accepter.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper

/**
 * Tracks which offer ShyBlack is acting on (dispatch, verification, linger).
 *
 * Owner request 2026-12-24: nothing is drawn any more. The neon-green box over
 * the accept button and the diagnostics strip at the top-left of the screen
 * were removed end to end; the same target details still go to the
 * ShyBlackTiming log. The acting state is kept because the multi-clicker pauses
 * while ShyBlack is acting on an offer ([isShowing]). Main thread only.
 */
class TargetIndicatorOverlay(@Suppress("UNUSED_PARAMETER") service: AccessibilityService) {
    private val handler = Handler(Looper.getMainLooper())
    private var recordId: String? = null
    private val hideRunnable = Runnable { hide() }

    /** Always null: no indicator window is ever added. */
    @Volatile
    var boxWindowBounds: MatchButtonBounds.Box? = null
        private set

    /** True while ShyBlack is acting on an offer target (dispatch, verification, linger). */
    val isShowing: Boolean get() = recordId != null

    fun isShowingFor(id: String): Boolean = recordId == id

    /**
     * Marks [id] as the offer being acted on and calls [onShown] at once with
     * false (nothing is drawn, so nothing has to reach the screen first).
     */
    @Suppress("UNUSED_PARAMETER")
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
        recordId = id
        handler.postDelayed(hideRunnable, VISIBLE_MS)
        onShown(false)
    }

    /** Keeps the acting state for [visibleMs] more. */
    @Suppress("UNUSED_PARAMETER")
    fun update(id: String, line: String, visibleMs: Long = VISIBLE_MS) {
        if (recordId != id) return
        handler.removeCallbacks(hideRunnable)
        handler.postDelayed(hideRunnable, visibleMs)
    }

    @Suppress("UNUSED_PARAMETER")
    fun hideBox(id: String) = Unit

    fun hide() {
        handler.removeCallbacks(hideRunnable)
        recordId = null
    }

    companion object {
        const val WINDOW_TITLE = "ShyBlack target indicator"
        /** How long the acting state lasts after the attempt. */
        const val VISIBLE_MS = 2_500L
    }
}
