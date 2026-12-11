package com.shyblack.shyblack_smart_ride_accepter.accessibility

/**
 * Fix 1 (phone-call gate): no real platform action may be dispatched while a
 * call is ringing, active, being screened/redirected, or a VoIP call
 * (MODE_IN_COMMUNICATION) is in progress.
 *
 * Input is AudioManager.getMode(), which needs no runtime permission and
 * covers cellular and VoIP calls. Anything other than MODE_NORMAL, and an
 * unreadable mode (null), blocks: fail closed.
 *
 * REAL DEVICE motivation: 2026-12-11 09:36:00 a gesture was dispatched during
 * an active call after the offer had already disappeared.
 */
object CallSafetyPolicy {
    /** android.media.AudioManager.MODE_NORMAL */
    const val MODE_NORMAL = 0

    const val BLOCK_REASON = "failed_phone_call_active"

    fun blocksDispatch(audioMode: Int?): Boolean = audioMode != MODE_NORMAL
}
