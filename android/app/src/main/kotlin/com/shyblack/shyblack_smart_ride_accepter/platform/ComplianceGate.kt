package com.shyblack.shyblack_smart_ride_accepter.platform

/**
 * Hard compliance gate for real ride-platform actions.
 *
 * Build-level switch for real Accept/Match/Confirm taps inside Uber, Rapido
 * or Ola. Every authorization path (AutoAcceptPolicy, PlatformInteractionPolicy,
 * DispatchAuthorizationPolicy, AcceptancePipeline, DetectionStore and the two
 * execute* methods of the accessibility service) ANDs with it.
 *
 * History: enabled 2026-12-11 at the owner's request; disabled 2026-12-12
 * (no ride platform had provided verified authorization); RE-ENABLED
 * 2026-12-13 by explicit owner instruction: with the Settings "Automatic
 * acceptance" switch ON, eligible offers on every platform are tapped.
 * No ride platform has provided written authorization for this; the owner
 * accepts that risk. Every other safety check (confirmed opt-in dialog,
 * default OFF and reset after updates, dispatch re-validation, call gate,
 * one tap per offer, fail-closed fare/pickup) is unchanged. The Dart mirror
 * is `kPlatformAcceptanceAuthorized` in lib/core/compliance.dart.
 */
object ComplianceGate {
    const val PLATFORM_ACCEPTANCE_AUTHORIZED: Boolean = true

    const val BLOCKED_REASON: String = "blocked_by_compliance_gate"

    val STATUS_LABEL: String =
        if (PLATFORM_ACCEPTANCE_AUTHORIZED) {
            "Automatic acceptance follows the Settings switch: when it is ON, ShyBlack taps " +
                "Accept/Match/Confirm on eligible offers."
        } else {
            "Automatic acceptance is disabled in this build: no ride platform has authorized it. " +
                "Eligible offers are highlighted; you accept them yourself."
        }

    /** A real platform action is allowed only when compliance AND the caller's own gate allow it. */
    fun permits(requested: Boolean, authorized: Boolean = PLATFORM_ACCEPTANCE_AUTHORIZED): Boolean =
        authorized && requested
}
