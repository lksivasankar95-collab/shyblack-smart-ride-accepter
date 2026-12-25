import 'fare_decision.dart';
import 'outcome_evidence.dart';
import 'ride_offer.dart';

/// Phase 1: the one canonical, user-facing outcome of an offer.
///
/// Dashboard totals, history rows, the detail sheet and the diagnostics
/// export all call [OfferOutcomeX.of], so they cannot disagree. The stored
/// native lifecycle state stays the source; this only names it truthfully.
///
/// Mission states: detected … verificationUnknown. Documented extras:
/// actionAuthorized, actionSimulated, actionFailed, duplicate,
/// driverReportedAccepted, driverDismissed (see STATE_MODEL.md).
enum OfferOutcome {
  detected,
  parsed,
  eligible,
  ineligible,
  actionAuthorized,
  actionBlocked,
  actionSimulated,
  actionDispatched,
  actionFailed,
  platformResponsePending,
  acceptedConfirmed,
  notAccepted,
  offerExpired,
  verificationUnknown,
  duplicate,
  driverReportedAccepted,
  driverDismissed,

  /// The driver accepted by hand; the ride app's screen confirmed it.
  driverAcceptedConfirmed,
}

extension OfferOutcomeX on OfferOutcome {
  /// How long a sent tap may wait for platform evidence before the outcome
  /// is reported as unknown rather than pending.
  static const Duration responseWindow = RideOffer.driverActionWindow;

  /// Wire/diagnostics name, e.g. `ACTION_DISPATCHED`.
  String get code => name
      .replaceAllMapped(RegExp('[A-Z]'), (m) => '_${m[0]}')
      .toUpperCase();

  String get label => switch (this) {
    OfferOutcome.detected => 'Detected',
    OfferOutcome.parsed => 'Fare read',
    OfferOutcome.eligible => 'Eligible — no tap sent',
    OfferOutcome.ineligible => 'Not eligible',
    OfferOutcome.actionAuthorized => 'Approved — tap not yet sent',
    OfferOutcome.actionBlocked => 'Tap blocked by safety check',
    OfferOutcome.actionSimulated => 'Simulated — no tap sent',
    OfferOutcome.actionDispatched => 'Tap sent',
    OfferOutcome.actionFailed => 'Tap could not be delivered',
    OfferOutcome.platformResponsePending => 'Tap delivered — awaiting app',
    OfferOutcome.acceptedConfirmed => 'Accepted (app confirmed)',
    OfferOutcome.notAccepted => 'Not accepted',
    OfferOutcome.offerExpired => 'Offer expired',
    OfferOutcome.verificationUnknown => 'Tap delivered — result unknown',
    OfferOutcome.duplicate => 'Duplicate',
    OfferOutcome.driverReportedAccepted => 'You reported accepting',
    OfferOutcome.driverDismissed => 'You dismissed',
    OfferOutcome.driverAcceptedConfirmed => 'You accepted (app confirmed)',
  };

  /// True only when native code reports a tap reached the platform app.
  /// "Eligible" never implies this.
  bool get tapSent => switch (this) {
    OfferOutcome.actionDispatched ||
    OfferOutcome.platformResponsePending ||
    OfferOutcome.acceptedConfirmed ||
    OfferOutcome.verificationUnknown => true,
    _ => false,
  };

  /// The outcomes counted as "Accepted": the ride app itself confirmed the
  /// acceptance, whether ShyBlack's tap or the driver's own did it.
  bool get isPlatformVerified =>
      this == OfferOutcome.acceptedConfirmed ||
      this == OfferOutcome.driverAcceptedConfirmed;

  static OfferOutcome of(RideOffer offer, {DateTime? now}) {
    final clock = now ?? DateTime.now();
    final evidence = offer.evidence;
    final state = offer.acceptanceState;
    // Since when a dispatched tap has waited for platform evidence.
    final waitedSince = offer.acceptanceAttemptedAt ?? offer.detectedAt;
    final waitedTooLong = clock.difference(waitedSince) > responseWindow;

    switch (state) {
      case AcceptanceState.acceptedConfirmed:
        // Only native platform verification writes this state.
        return OfferOutcome.acceptedConfirmed;
      case AcceptanceState.driverAcceptedConfirmed:
        // After an ignored ShyBlack tap the confirmation may be either tap:
        // shown with the neutral "Accepted (app confirmed)" wording.
        return AcceptanceMethodText.actorAmbiguous(offer)
            ? OfferOutcome.acceptedConfirmed
            : OfferOutcome.driverAcceptedConfirmed;
      case AcceptanceState.actionBlocked:
        return OfferOutcome.actionBlocked;
      case AcceptanceState.actionSimulated:
        return OfferOutcome.actionSimulated;
      case AcceptanceState.acceptanceFailed:
        return switch (evidence.outcomeStage) {
          'dispatch_blocked' => OfferOutcome.actionBlocked,
          'dispatch' => OfferOutcome.actionFailed,
          // Verification saw the offer stay or a failure; or a legacy row
          // with no stage: in every case the offer was not accepted.
          _ => OfferOutcome.notAccepted,
        };
      case AcceptanceState.actionExecuted:
        return waitedTooLong
            ? OfferOutcome.verificationUnknown
            : OfferOutcome.platformResponsePending;
      case AcceptanceState.actionAttempted:
        return waitedTooLong
            ? OfferOutcome.verificationUnknown
            : OfferOutcome.actionDispatched;
      case AcceptanceState.acceptanceUnverified:
        final nativeVerification =
            evidence.outcomeStage == 'verification' ||
            (offer.acceptanceMethod != 'driver-reported' &&
                offer.driverConfirmation != DriverConfirmation.confirmed);
        return nativeVerification
            ? OfferOutcome.verificationUnknown
            : OfferOutcome.driverReportedAccepted;
      case AcceptanceState.acceptanceAuthorized:
        return waitedTooLong
            ? OfferOutcome.offerExpired
            : OfferOutcome.actionAuthorized;
      case AcceptanceState.dismissed:
        return OfferOutcome.driverDismissed;
      case AcceptanceState.duplicate:
        return OfferOutcome.duplicate;
      case AcceptanceState.expired:
        return OfferOutcome.offerExpired;
      case AcceptanceState.idle:
      case AcceptanceState.offerDetected:
      case AcceptanceState.unknown:
        return offer.fare == null ? OfferOutcome.detected : OfferOutcome.parsed;
      case AcceptanceState.fareExtracted:
      case AcceptanceState.fareValidated:
        return OfferOutcome.parsed;
      case AcceptanceState.rejected:
      case AcceptanceState.ineligible:
        return OfferOutcome.ineligible;
      case AcceptanceState.eligible:
      case AcceptanceState.driverActionRequired:
      case AcceptanceState.acceptancePending:
        if (offer.driverConfirmation == DriverConfirmation.confirmed) {
          return OfferOutcome.driverReportedAccepted;
        }
        if (offer.driverConfirmation == DriverConfirmation.dismissed) {
          return OfferOutcome.driverDismissed;
        }
        if (offer.eligibility != Eligibility.eligible) {
          return OfferOutcome.ineligible;
        }
        if (offer.isExpiredAt(clock)) return OfferOutcome.offerExpired;
        return OfferOutcome.eligible;
    }
  }
}

/// Plain-language text for native reason codes. Unknown codes are shown
/// verbatim rather than guessed at.
abstract final class OutcomeReasonText {
  static const Map<String, String> _decision = {
    'approved': 'Approved for automatic tap',
    'approved_on_reevaluation': 'Approved after the offer was re-read',
    'fare_below_minimum': 'Fare below your minimum',
    'fare_ambiguous': 'Fare unclear — needs a manual look',
    'fare_unreadable_or_low_confidence': 'Fare could not be read reliably',
    'offer_expired': 'Offer had already expired',
    'pickup_over_limit': 'Pickup farther than your limit',
    'pickup_unreadable': 'Pickup distance not readable — no tap (fail closed)',
    'duplicate': 'Same offer already handled',
    'test_mode': 'Test mode — real taps disabled',
    'platform_manual_only':
        'Manual only — automatic acceptance needs platform authorization',
    'auto_accept_off': 'Auto-accept is off',
    'not_approved': 'Not approved for automatic tap',
  };

  static const Map<String, String> _action = {
    'failed_dispatch_not_authorized': 'Safety check: dispatch not authorised',
    // Since 1.0.48 (owner decision 2026-12-22) a call no longer blocks auto
    // accept; older rows keep this reason.
    'failed_phone_call_active':
        'Blocked: phone call active (older version — calls no longer block auto accept)',
    'failed_stale_action_node': 'Blocked: the button went stale',
    'failed_node_not_actionable': 'Blocked: the button was not tappable',
    'failed_action_label_stale': 'Blocked: button label changed',
    'failed_stale_offer_window': 'Blocked: offer screen changed',
    'failed_duplicate_dispatch_suppressed': 'Blocked: tap already sent',
    'failed_target_changed_before_dispatch': 'Blocked: offer changed before tap',
    'no_action_target': 'No Accept/Confirm button found',
    // OLA-8 (2026-12-15): Ola took the card away while its Accept button was
    // still counting down ("ACCEPT IN n", disabled); nothing could tap it.
    'ola_withdrawn_during_countdown':
        'Ola withdrew the offer before its Accept button was enabled',
    // Until 1.0.55 this code also stood for a pass that had ended.
    'blocked_by_safety_gate':
        'Blocked by safety gate (often: your pass had ended)',
    'blocked_pass_ended': 'Not tapped: your ShyBlack pass had ended',
    'blocked_subscription_not_verified':
        'Not tapped: your pass could not be verified (no internet?)',
    'blocked_by_compliance_gate': autoAcceptUnavailable,
    'click_started': 'Tap started',
    'click_executed': 'Tap delivered (button click)',
    'failed_click_returned_false': 'Button click was refused',
    'failed_exception': 'Tap failed with an error',
    'gesture_dispatched': 'Tap gesture sent',
    'gesture_completed': 'Tap gesture delivered',
    'gesture_cancelled': 'Tap gesture was cancelled',
    'failed_gesture_not_dispatched': 'Tap gesture could not be sent',
    'verify_confirmed': 'App screen changed to an accepted state',
    'verify_failed': 'App showed a failure — not accepted',
    'verify_unverified': 'No clear evidence either way',
    // Fix 2 (2026-12-14): explicit result-check endings, never acceptance.
    'verify_timeout': 'Result check timed out — acceptance not confirmed',
    'verify_superseded': 'Result unknown — a newer offer was tapped during the check',
    'verify_still_offering': 'Offer still showing after the tap',
    'failed_action_node_package': 'Blocked: button belonged to another app',
    'failed_confirmation_stale': 'Blocked: confirmation screen went stale',
    'failed_final_capture': 'Blocked: final screen check failed',
    'failed_offer_not_stable_or_gone': 'Blocked: offer moved or disappeared',
    'failed_target_bounds_unknown': 'Blocked: button position unknown',
    'failed_target_not_revalidated': 'Blocked: button could not be re-checked',
    // AR1: the single-flight guard refused a second attempt at an offer
    // (same app and fare) that another attempt already claimed.
    'blocked_duplicate_action':
        'Not tapped: this offer (same app and fare) already had a tap attempt',
    // UC1: Uber left the card on screen after the last automatic taps on
    // this Uber version; no further tap is sent until it changes or the
    // driver re-confirms auto accept in Settings.
    'blocked_platform_ignored_taps':
        'Not tapped: Uber ignored the last automatic taps on this phone. Accept it yourself',
    // Owner request 2026-12-16: several apps showed orders at once; only the
    // biggest fare is accepted (CrossPlatformFareArbiter).
    'blocked_higher_fare_other_platform':
        'Not tapped: another app showed a higher fare at the same time',
    'blocked_other_platform_accepting':
        'Not tapped: another app\'s order was being accepted',
  };

  /// Shown wherever an offer was not tapped because of the build-level
  /// compliance gate (no platform has authorized automated acceptance).
  static const autoAcceptUnavailable =
      'Automatic acceptance unavailable — platform authorization required';

  static const Map<String, String> _notification = {
    'posted': 'Notification sent',
    'disabled_in_settings': 'Not sent — notifications are off in Settings',
    'permission_denied': 'Failed — Android notification permission is off',
    'channel_blocked': 'Failed — "Eligible ride offers" channel is blocked',
    'failed': 'Failed — Android refused the notification',
  };

  /// Notification outcome for an offer, or null when nothing was reported.
  static String? notification(String? status) {
    if (status == null || status.isEmpty) return null;
    return _notification[status] ?? status;
  }

  static bool isComplianceBlocked(OutcomeEvidence evidence) =>
      (evidence.outcomeReason ?? '').contains('blocked_by_compliance_gate') ||
      (evidence.dispatchResult ?? '').contains('blocked_by_compliance_gate');

  /// The row/detail label: the canonical outcome, except that a simulated or
  /// blocked action caused by the compliance gate says so explicitly.
  static String outcomeLabel(OfferOutcome outcome, OutcomeEvidence evidence) {
    if ((outcome == OfferOutcome.actionSimulated ||
            outcome == OfferOutcome.actionBlocked) &&
        isComplianceBlocked(evidence)) {
      return 'Auto-accept unavailable — authorization required';
    }
    return outcome.label;
  }

  static String? describe(String? code) {
    if (code == null || code.isEmpty) return null;
    final exact = _decision[code] ?? _action[code];
    if (exact != null) return exact;
    // e.g. simulated_not_executed:blocked_by_compliance_gate
    if (code.startsWith('simulated_not_executed:')) {
      final inner = describe(code.substring('simulated_not_executed:'.length));
      return 'Simulated, no tap sent: ${inner ?? 'unknown reason'}';
    }
    final prefix = code.split(':').first;
    if (prefix == 'failed_foreground_platform_conflict') {
      return 'Blocked: another ride app was in front of the offer';
    }
    return _decision[prefix] ?? _action[prefix] ?? code;
  }
}

/// AR1 (2026-12-13): how an offer was (or was not) accepted, derived only
/// from native evidence and the driver's own report.
///
/// Before AR1 the history sheet showed the stored method or, for every
/// eligible offer, "Notification + manual driver action". A delivered or even
/// platform-verified automatic tap was therefore labelled manual, and a
/// driver's report could never be told apart from an automatic tap.
abstract final class AcceptanceMethodText {
  /// 2026-12-19: Uber/Ola were seen ignoring ShyBlack's taps, so a
  /// confirmation after a ShyBlack tap may be the driver's own tap.
  static const verifiedActorAmbiguous =
      'Accepted — confirmed by the app (ShyBlack\'s tap or yours; '
      'this app often ignores ShyBlack\'s taps)';
  static const driverVerified =
      'Manual — you accepted, confirmed by the app (no ShyBlack tap credited)';
  static const automaticVerified =
      'Automatic tap — acceptance confirmed by the app';
  static const automaticUnverified =
      'Automatic tap sent — acceptance not confirmed by the app';
  static const automaticNotAccepted =
      'Automatic tap sent — the app did not accept it';
  static const manualReported = 'Manual — you reported accepting (no tap sent)';
  static const manualAfterTap =
      'Automatic tap sent, not confirmed — you reported accepting';
  static const noTap = 'No automatic tap — notification for manual action';
  /// Fix 1: a failed row with no recorded stage or method (e.g. its native
  /// detail was lost before Fix 1). Whether a tap was sent is unknown; the
  /// sheet must not claim "No automatic tap".
  static const notRecorded = 'Not recorded — tap evidence unavailable';
  static const none = 'None';

  static String of(RideOffer offer, {DateTime? now}) {
    final outcome = OfferOutcomeX.of(offer, now: now);
    final tapEvidence =
        offer.evidence.actionMethod != null ||
        offer.acceptanceMethod == 'native-verified' ||
        outcome.tapSent;
    final driverSaidAccepted =
        offer.driverConfirmation == DriverConfirmation.confirmed ||
        offer.acceptanceMethod == 'driver-reported';
    if (outcome == OfferOutcome.driverAcceptedConfirmed) return driverVerified;
    if (outcome == OfferOutcome.acceptedConfirmed ||
        offer.acceptanceState == AcceptanceState.driverAcceptedConfirmed) {
      return actorAmbiguous(offer) ? verifiedActorAmbiguous : automaticVerified;
    }
    if (tapEvidence) {
      if (driverSaidAccepted) return manualAfterTap;
      if (outcome == OfferOutcome.notAccepted) return automaticNotAccepted;
      return automaticUnverified;
    }
    if (driverSaidAccepted) return manualReported;
    if (evidenceMissingFor(offer)) return notRecorded;
    return offer.isEligible ? noTap : none;
  }

  /// Native evidence marks a confirmation after a tap on a platform that
  /// ignores accessibility input (ManualAcceptancePolicy.actorAmbiguous).
  static bool actorAmbiguous(RideOffer offer) =>
      offer.evidence.verificationEvidence?.contains('actor=ambiguous') ?? false;

  /// A native failure without any stage, reason or method: the History row
  /// cannot say what happened (Fix 1, explicit unknown instead of a guess).
  static bool evidenceMissingFor(RideOffer offer) =>
      offer.acceptanceState == AcceptanceState.acceptanceFailed &&
      offer.evidence.outcomeStage == null &&
      offer.evidence.outcomeReason == null &&
      offer.evidence.actionMethod == null &&
      (offer.failureReason == null || offer.failureReason!.isEmpty);
}
