package com.shyblack.shyblack_smart_ride_accepter.service

/**
 * NT1 (2026-12-13): what the driver is told about automatic acceptance.
 *
 * Device evidence 23:15:01: an eligible Rapido ₹109 offer got no tap because
 * native auto-accept had been switched off by the app update (M6, by design),
 * yet the eligible-offer alert said "With automatic acceptance on, ShyBlack
 * taps Accept/Match/Confirm for you" and the monitoring notification said
 * "Automatic acceptance follows your Settings". Nothing told the driver that
 * no tap would come. Every line here states the real state; none of it
 * changes whether a tap is sent.
 */
object AutoAcceptStatusText {
    enum class State { ACTIVE, SWITCH_OFF, SUBSCRIPTION_NOT_VERIFIED, PASS_ENDED, TEST_MODE, PLATFORM_NOT_AUTHORIZED }

    /** Same order of gates as the decision: platform, test mode, switch, entitlement. */
    fun state(
        platformAuthorized: Boolean,
        testMode: Boolean,
        switchOn: Boolean,
        entitled: Boolean,
        passEnded: Boolean = false,
    ): State = when {
        !platformAuthorized -> State.PLATFORM_NOT_AUTHORIZED
        testMode -> State.TEST_MODE
        !switchOn -> State.SWITCH_OFF
        !entitled && passEnded -> State.PASS_ENDED
        !entitled -> State.SUBSCRIPTION_NOT_VERIFIED
        else -> State.ACTIVE
    }

    const val PLATFORM_NOT_AUTHORIZED_LINE =
        "Automatic acceptance unavailable — platform authorization required."

    /**
     * Eligible-offer alert line. [tapRequested] is true only when a real tap
     * is being dispatched for this offer; it never claims an acceptance.
     */
    fun eligibleOfferLine(
        state: State,
        tapRequested: Boolean,
        platformName: String,
        platformIgnoresTaps: Boolean = false,
        awaitingButton: Boolean = false,
    ): String = when {
        // UC1: the tap is withheld because this app ignored the last ones.
        platformIgnoresTaps && state == State.ACTIVE ->
            "$platformName ignored ShyBlack's last automatic taps on this phone, so none is sent. " +
                "Accept it yourself in $platformName."
        tapRequested -> "ShyBlack is trying to tap Confirm. If $platformName still shows the offer, accept it yourself."
        // OLA-5: approved, and ShyBlack taps as soon as the Accept button is readable.
        awaitingButton && state == State.ACTIVE ->
            "ShyBlack will tap Accept as soon as $platformName shows the button. " +
                "If the offer is still showing, accept it yourself."
        state == State.ACTIVE -> "No automatic tap for this offer. Accept it yourself in $platformName."
        state == State.SWITCH_OFF ->
            "Automatic acceptance is OFF (it turns off after an app update or phone restart). " +
                "Accept it yourself, and turn it on again in ShyBlack Settings."
        state == State.SUBSCRIPTION_NOT_VERIFIED ->
            "Automatic acceptance is blocked: subscription not verified on this phone. Accept it yourself."
        state == State.PASS_ENDED -> "Your ShyBlack pass has ended, so no tap is sent. Accept it yourself."
        state == State.TEST_MODE -> "Test mode: no real tap is sent. Accept it yourself."
        else -> PLATFORM_NOT_AUTHORIZED_LINE
    }

    /** Short status for the persistent monitoring notification. */
    fun monitoringLine(state: State): String = when (state) {
        State.ACTIVE -> "Auto-accept ON"
        State.SWITCH_OFF -> "Auto-accept OFF — turn on in Settings"
        State.SUBSCRIPTION_NOT_VERIFIED -> "Auto-accept blocked — subscription not verified"
        State.PASS_ENDED -> "Pass ended — offers are NOT accepted"
        State.TEST_MODE -> "Auto-accept test mode (no real taps)"
        State.PLATFORM_NOT_AUTHORIZED -> "You accept offers yourself"
    }

    /** Should a reboot/update that forced auto-accept OFF tell the driver? */
    fun notifyForcedOff(wasOn: Boolean, platformAuthorized: Boolean): Boolean = wasOn && platformAuthorized

    const val PASS_ENDED_TITLE = "Your ShyBlack pass has ended"
    const val PASS_ENDED_TEXT =
        "Offers are NOT being accepted automatically. Open ShyBlack and pay for a new pass to continue."
    const val FAST_TAP_OFF_TITLE = "Fast tap is not connected"
    const val FAST_TAP_OFF_TEXT =
        "Ola and Uber often ignore taps without it. Join Wi-Fi or a hotspot once, turn on Wireless " +
            "debugging, then open Tap method & Fast tap in ShyBlack."

    const val FORCED_OFF_TITLE = "Automatic acceptance turned OFF"
    const val FORCED_OFF_TEXT =
        "For safety, auto-accept turns off after an app update or phone restart. " +
            "Offers are not tapped until you turn it on again in ShyBlack Settings."
}
