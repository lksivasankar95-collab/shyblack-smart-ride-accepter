import '../../core/money.dart';
import 'fare_decision.dart';
import 'ride_platform.dart';
import 'outcome_evidence.dart';

enum DriverConfirmation { pending, confirmed, dismissed }

extension DriverConfirmationX on DriverConfirmation {
  String get label => switch (this) {
    // U1: this is only the driver's own report. It never describes what
    // the app did; that is OfferOutcome.
    DriverConfirmation.pending => 'No report from you',
    DriverConfirmation.confirmed => 'You reported accepting',
    DriverConfirmation.dismissed => 'You dismissed',
  };
}

enum AcceptanceState {
  idle,
  offerDetected,
  fareExtracted,
  fareValidated,
  eligible,
  rejected,
  ineligible,
  unknown,
  acceptancePending,
  actionAttempted,
  acceptanceUnverified,
  acceptedConfirmed,
  acceptanceFailed,
  dismissed,
  driverActionRequired,
  expired,
  duplicate,
  acceptanceAuthorized,
  actionBlocked,
  actionSimulated,
  actionExecuted,

  /// 2026-12-19: the driver accepted by hand and the platform's own screen
  /// confirmed it (native ManualAcceptancePolicy). Never ShyBlack's tap.
  driverAcceptedConfirmed,
}

extension AcceptanceStateX on AcceptanceState {
  String get label => switch (this) {
    AcceptanceState.idle => 'Idle',
    AcceptanceState.offerDetected => 'Offer detected',
    AcceptanceState.fareExtracted => 'Fare extracted',
    AcceptanceState.fareValidated => 'Fare validated',
    AcceptanceState.eligible => 'Eligible',
    AcceptanceState.rejected => 'Rejected',
    AcceptanceState.ineligible => 'Ineligible',
    AcceptanceState.unknown => 'Unknown',
    AcceptanceState.acceptancePending => 'Action pending',
    AcceptanceState.actionAttempted => 'Action attempted',
    AcceptanceState.acceptanceUnverified => 'Acceptance unverified',
    AcceptanceState.acceptedConfirmed => 'Accepted (verified)',
    AcceptanceState.acceptanceFailed => 'Action failed',
    AcceptanceState.dismissed => 'Dismissed',
    AcceptanceState.driverActionRequired => 'Driver action required',
    AcceptanceState.expired => 'Expired',
    AcceptanceState.duplicate => 'Duplicate',
    AcceptanceState.acceptanceAuthorized => 'Automatic decision',
    AcceptanceState.actionBlocked => 'Action blocked',
    AcceptanceState.actionSimulated => 'Simulated (not tapped)',
    AcceptanceState.actionExecuted => 'Tap delivered (unverified)',
    AcceptanceState.driverAcceptedConfirmed => 'Accepted by you (verified)',
  };

  /// Forward-only ordering mirrored from the native AcceptanceLifecycle (H4).
  /// Null means the state is not part of the native action lifecycle.
  int? get lifecycleRank => switch (this) {
    AcceptanceState.driverActionRequired => 10,
    AcceptanceState.acceptanceAuthorized => 20,
    AcceptanceState.acceptancePending => 30,
    AcceptanceState.actionAttempted => 40,
    AcceptanceState.actionBlocked => 50,
    AcceptanceState.actionSimulated => 50,
    AcceptanceState.actionExecuted => 50,
    AcceptanceState.acceptanceUnverified => 60,
    AcceptanceState.acceptanceFailed => 70,
    AcceptanceState.acceptedConfirmed => 80,
    AcceptanceState.driverAcceptedConfirmed => 80,
    _ => null,
  };

  bool get isTerminalLifecycle =>
      this == AcceptanceState.actionBlocked ||
      this == AcceptanceState.actionSimulated ||
      this == AcceptanceState.acceptanceFailed ||
      this == AcceptanceState.acceptedConfirmed ||
      this == AcceptanceState.driverAcceptedConfirmed ||
      this == AcceptanceState.dismissed;

  /// Mirrors native AcceptanceLifecycle.DRIVER_ACCEPT_FROM: the driver may
  /// still accept after ShyBlack did not tap (blocked/simulated are terminal
  /// for ShyBlack's own action only) or after an unconfirmed tap.
  static const driverAcceptFrom = {
    AcceptanceState.driverActionRequired,
    AcceptanceState.actionBlocked,
    AcceptanceState.actionSimulated,
    AcceptanceState.actionExecuted,
    AcceptanceState.acceptanceUnverified,
  };

  /// Whether a native state event may move a record from [this] to [next].
  bool canAdvanceTo(AcceptanceState next) {
    if (next == AcceptanceState.driverAcceptedConfirmed) {
      return driverAcceptFrom.contains(this);
    }
    if (this == next || isTerminalLifecycle) return false;
    if (next == AcceptanceState.acceptedConfirmed &&
        this != AcceptanceState.actionExecuted &&
        this != AcceptanceState.acceptanceUnverified) {
      return false;
    }
    final to = next.lifecycleRank;
    if (to == null) return false;
    final from = lifecycleRank ?? 0;
    return to > from;
  }

  String get storageValue => name;

  static AcceptanceState fromStorage(String? value, {bool? eligible}) {
    final legacy = switch (value) {
      'waitingForDriverAction' => AcceptanceState.driverActionRequired,
      'driverConfirmed' => AcceptanceState.acceptedConfirmed,
      'failed' => AcceptanceState.acceptanceFailed,
      'detected' => AcceptanceState.offerDetected,
      'actionPending' => AcceptanceState.acceptancePending,
      'accepted' => AcceptanceState.acceptedConfirmed,
      _ => null,
    };
    if (legacy != null) return legacy;
    for (final entry in AcceptanceState.values) {
      if (entry.name == value) return entry;
    }
    return eligible == true
        ? AcceptanceState.acceptancePending
        : AcceptanceState.rejected;
  }
}

enum AcceptanceResult {
  notAttempted,
  driverConfirmed,
  driverDeclined,
  automaticUnavailable,
}

extension AcceptanceResultX on AcceptanceResult {
  String get label => switch (this) {
    AcceptanceResult.notAttempted => 'Not attempted',
    AcceptanceResult.driverConfirmed => 'Accepted by driver',
    AcceptanceResult.driverDeclined => 'Declined by driver',
    AcceptanceResult.automaticUnavailable => 'Auto-accept unavailable',
  };
}

class RideOffer {
  const RideOffer({
    required this.id,
    required this.platform,
    required this.detectedAt,
    required this.eligibility,
    this.fare,
    this.confidence = 0,
    this.fingerprint = '',
    this.source = 'accessibility',
    this.driverConfirmation = DriverConfirmation.pending,
    this.acceptanceResult = AcceptanceResult.notAttempted,
    this.acceptanceState = AcceptanceState.driverActionRequired,
    this.farePaise,
    this.minimumFarePaise,
    this.decisionReason,
    this.acceptanceMethod,
    this.acceptanceAttemptedAt,
    this.confirmationAt,
    this.failureReason,
    this.category,
    this.paymentType,
    this.riderRating,
    this.earningPerKm,
    this.premiumAmount,
    this.actionLabel,
    this.dedupeKey = '',
    this.pickupAddress,
    this.dropAddress,
    this.evidence = OutcomeEvidence.empty,
  });

  final String id;
  final RidePlatform platform;
  final double? fare;
  final DateTime detectedAt;
  final Eligibility eligibility;
  final double confidence;
  final String fingerprint;
  final String source;
  final DriverConfirmation driverConfirmation;
  final AcceptanceResult acceptanceResult;
  final AcceptanceState acceptanceState;
  final int? farePaise;
  final int? minimumFarePaise;
  final String? decisionReason;
  final String? acceptanceMethod;
  final DateTime? acceptanceAttemptedAt;
  final DateTime? confirmationAt;
  final String? failureReason;
  final String? category;
  final String? paymentType;
  final double? riderRating;
  final String? earningPerKm;
  final String? premiumAmount;
  final String? actionLabel;
  final String dedupeKey;
  final String? pickupAddress;
  final String? dropAddress;

  /// Phase 2: native decision / dispatch / verification evidence (nullable).
  final OutcomeEvidence evidence;

  static const Duration driverActionWindow = Duration(minutes: 2);

  bool get isEligible => eligibility == Eligibility.eligible;

  int? get resolvedFarePaise =>
      farePaise ?? (fare == null ? null : rupeesToPaise(fare!));

  bool isExpiredAt(DateTime now) =>
      acceptanceState == AcceptanceState.expired ||
      ((acceptanceState == AcceptanceState.driverActionRequired ||
              acceptanceState == AcceptanceState.acceptancePending) &&
          now.difference(detectedAt) > driverActionWindow);

  AcceptanceState resolvedAcceptanceState({DateTime? now}) {
    // Only evidence captured from Uber's own UI may mark an offer accepted.
    if (acceptanceState == AcceptanceState.acceptedConfirmed) {
      return AcceptanceState.acceptedConfirmed;
    }
    // A driver tapping "I accepted" is a local report, not Uber evidence.
    if (driverConfirmation == DriverConfirmation.confirmed) {
      return AcceptanceState.acceptanceUnverified;
    }
    if (driverConfirmation == DriverConfirmation.dismissed ||
        acceptanceState == AcceptanceState.dismissed) {
      return AcceptanceState.dismissed;
    }
    if (acceptanceState == AcceptanceState.acceptanceFailed) {
      return AcceptanceState.acceptanceFailed;
    }
    if (acceptanceState == AcceptanceState.actionAttempted) {
      return AcceptanceState.actionAttempted;
    }
    if (acceptanceState == AcceptanceState.acceptanceUnverified) {
      return AcceptanceState.acceptanceUnverified;
    }
    if (acceptanceState == AcceptanceState.duplicate) {
      return AcceptanceState.duplicate;
    }
    if (acceptanceState == AcceptanceState.unknown) {
      return AcceptanceState.unknown;
    }
    if (acceptanceState == AcceptanceState.expired ||
        isExpiredAt(now ?? DateTime.now())) {
      return AcceptanceState.expired;
    }
    if (!isEligible) return AcceptanceState.rejected;
    return AcceptanceState.acceptancePending;
  }

  RideOffer copyWith({
    String? id,
    RidePlatform? platform,
    double? fare,
    DateTime? detectedAt,
    Eligibility? eligibility,
    double? confidence,
    String? fingerprint,
    String? source,
    DriverConfirmation? driverConfirmation,
    AcceptanceResult? acceptanceResult,
    AcceptanceState? acceptanceState,
    int? farePaise,
    int? minimumFarePaise,
    String? decisionReason,
    String? acceptanceMethod,
    DateTime? acceptanceAttemptedAt,
    DateTime? confirmationAt,
    String? failureReason,
    String? category,
    String? paymentType,
    double? riderRating,
    String? earningPerKm,
    String? premiumAmount,
    String? actionLabel,
    String? dedupeKey,
    String? pickupAddress,
    String? dropAddress,
    OutcomeEvidence? evidence,
  }) {
    return RideOffer(
      id: id ?? this.id,
      platform: platform ?? this.platform,
      fare: fare ?? this.fare,
      detectedAt: detectedAt ?? this.detectedAt,
      eligibility: eligibility ?? this.eligibility,
      confidence: confidence ?? this.confidence,
      fingerprint: fingerprint ?? this.fingerprint,
      source: source ?? this.source,
      driverConfirmation: driverConfirmation ?? this.driverConfirmation,
      acceptanceResult: acceptanceResult ?? this.acceptanceResult,
      acceptanceState: acceptanceState ?? this.acceptanceState,
      farePaise: farePaise ?? this.farePaise,
      minimumFarePaise: minimumFarePaise ?? this.minimumFarePaise,
      decisionReason: decisionReason ?? this.decisionReason,
      acceptanceMethod: acceptanceMethod ?? this.acceptanceMethod,
      acceptanceAttemptedAt:
          acceptanceAttemptedAt ?? this.acceptanceAttemptedAt,
      confirmationAt: confirmationAt ?? this.confirmationAt,
      failureReason: failureReason ?? this.failureReason,
      category: category ?? this.category,
      paymentType: paymentType ?? this.paymentType,
      riderRating: riderRating ?? this.riderRating,
      earningPerKm: earningPerKm ?? this.earningPerKm,
      premiumAmount: premiumAmount ?? this.premiumAmount,
      actionLabel: actionLabel ?? this.actionLabel,
      dedupeKey: dedupeKey ?? this.dedupeKey,
      pickupAddress: pickupAddress ?? this.pickupAddress,
      dropAddress: dropAddress ?? this.dropAddress,
      evidence: evidence ?? this.evidence,
    );
  }

  Map<String, Object?> toMap() {
    return {
      'id': id,
      'platform': platform.name,
      'fare': fare,
      'detected_at': detectedAt.millisecondsSinceEpoch,
      'eligibility': eligibility.storageValue,
      'ocr_confidence': confidence,
      'fingerprint': fingerprint,
      'source': source,
      'driver_confirmation': driverConfirmation.name,
      'acceptance_result': acceptanceResult.name,
      'acceptance_state': acceptanceState.storageValue,
      'fare_paise': resolvedFarePaise,
      'minimum_fare_paise': minimumFarePaise,
      'decision_reason': decisionReason,
      'acceptance_method': acceptanceMethod,
      'acceptance_attempted_at': acceptanceAttemptedAt?.millisecondsSinceEpoch,
      'confirmation_at': confirmationAt?.millisecondsSinceEpoch,
      'failure_reason': failureReason,
      'category': category,
      'payment_type': paymentType,
      'rider_rating': riderRating,
      'earning_per_km': earningPerKm,
      'premium_amount': premiumAmount,
      'action_label': actionLabel,
      'dedupe_key': dedupeKey,
      'pickup_address': pickupAddress,
      'drop_address': dropAddress,
      ...evidence.toColumns(),
    };
  }

  factory RideOffer.fromMap(Map<String, Object?> map) {
    final platformName = map['platform'] as String? ?? 'rapido';
    final platform = RidePlatform.values.firstWhere(
      (entry) => entry.name == platformName,
      orElse: () => RidePlatform.rapido,
    );
    final confirmationName = map['driver_confirmation'] as String? ?? 'pending';
    final confirmation = DriverConfirmation.values.firstWhere(
      (entry) => entry.name == confirmationName,
      orElse: () => DriverConfirmation.pending,
    );
    final acceptanceName =
        map['acceptance_result'] as String? ?? 'notAttempted';
    final acceptance = AcceptanceResult.values.firstWhere(
      (entry) => entry.name == acceptanceName,
      orElse: () => AcceptanceResult.notAttempted,
    );
    final eligibility = EligibilityX.fromStorage(map['eligibility'] as String?);
    final stateName = map['acceptance_state'] as String?;
    final parsedState = AcceptanceStateX.fromStorage(
      stateName,
      eligible: eligibility == Eligibility.eligible,
    );
    final attemptedAt = map['acceptance_attempted_at'] as int?;
    final confirmedAt = map['confirmation_at'] as int?;
    return RideOffer(
      id: map['id'] as String,
      platform: platform,
      fare: (map['fare'] as num?)?.toDouble(),
      detectedAt: DateTime.fromMillisecondsSinceEpoch(
        (map['detected_at'] as int?) ?? 0,
      ),
      eligibility: eligibility,
      confidence: (map['ocr_confidence'] as num?)?.toDouble() ?? 0,
      fingerprint: map['fingerprint'] as String? ?? '',
      source: map['source'] as String? ?? 'accessibility',
      driverConfirmation: confirmation,
      acceptanceResult: acceptance,
      acceptanceState: parsedState,
      farePaise: (map['fare_paise'] as num?)?.toInt(),
      minimumFarePaise: (map['minimum_fare_paise'] as num?)?.toInt(),
      decisionReason: map['decision_reason'] as String?,
      acceptanceMethod: map['acceptance_method'] as String?,
      acceptanceAttemptedAt: attemptedAt == null
          ? null
          : DateTime.fromMillisecondsSinceEpoch(attemptedAt),
      confirmationAt: confirmedAt == null
          ? null
          : DateTime.fromMillisecondsSinceEpoch(confirmedAt),
      failureReason: map['failure_reason'] as String?,
      category: map['category'] as String?,
      paymentType: map['payment_type'] as String?,
      riderRating: (map['rider_rating'] as num?)?.toDouble(),
      earningPerKm: map['earning_per_km'] as String?,
      premiumAmount: map['premium_amount'] as String?,
      actionLabel: map['action_label'] as String?,
      dedupeKey: map['dedupe_key'] as String? ?? '',
      pickupAddress: map['pickup_address'] as String?,
      dropAddress: map['drop_address'] as String?,
      evidence: OutcomeEvidence.fromColumns(map),
    );
  }

  String get fareLabel => fare == null ? '—' : formatRupees(fare!);
}
