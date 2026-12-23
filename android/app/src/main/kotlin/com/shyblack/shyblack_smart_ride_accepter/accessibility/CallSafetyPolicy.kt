package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Fix 1 (phone-call gate): detects a call that is ringing, active, being
 * screened/redirected, or a VoIP call (MODE_IN_COMMUNICATION).
 *
 * Input is AudioManager.getMode(), which needs no runtime permission and
 * covers cellular and VoIP calls. Anything other than MODE_NORMAL, and an
 * unreadable mode (null), counts as a call: fail closed.
 *
 * REAL DEVICE motivation: 2026-12-11 09:36:00 a gesture was dispatched during
 * an active call after the offer had already disappeared.
 *
 * Owner decision 2026-12-22 (REAL DEVICE history: 7 eligible offers lost to
 * this gate in one day while the driver was on calls): automatic ACCEPTANCE
 * is allowed during a call ([blocksAutoAccept] is always false). The other
 * dispatch checks still apply during a call: the offer must still be on
 * screen and the same offer (stale/freshness checks), the right ride app must
 * be in front, the button must belong to that app, and an OCR gesture is
 * sent only when the ride app's window is topmost at the tap point, so a tap
 * can never land on the call screen. Multi-clicker and auto reject keep
 * pausing during calls ([blocksDispatch]).
 */
object CallSafetyPolicy {
    /** android.media.AudioManager.MODE_NORMAL */
    const val MODE_NORMAL = 0

    const val BLOCK_REASON = "failed_phone_call_active"

    /** Owner decision 2026-12-22: auto accept continues during calls. */
    const val AUTO_ACCEPT_DURING_CALL_ALLOWED = true

    /** True while a call is ringing/active, or the audio mode is unreadable. */
    fun callActive(audioMode: Int?): Boolean = audioMode != MODE_NORMAL

    /** Multi-clicker and auto reject: no tap during a call. */
    fun blocksDispatch(audioMode: Int?): Boolean = callActive(audioMode)

    /** Automatic acceptance: allowed during a call (owner decision 2026-12-22). */
    fun blocksAutoAccept(audioMode: Int?): Boolean =
        !AUTO_ACCEPT_DURING_CALL_ALLOWED && callActive(audioMode)
}
