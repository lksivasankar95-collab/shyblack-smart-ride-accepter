import '../../core/money.dart';
import 'fare_decision.dart';
import 'ride_platform.dart';

enum DriverConfirmation { pending, confirmed, dismissed }

extension DriverConfirmationX on DriverConfirmation {
  String get label => switch (this) {
    DriverConfirmation.pending => 'Awaiting driver',
    DriverConfirmation.confirmed => 'Driver accepted',
    DriverConfirmation.dismissed => 'Driver dismissed',
  };
}

enum AcceptanceState {
  idle,
  offerDetected,
  fareExtracted,
  fareValidated,
  eligible,
  rejected,
  unknown,
  acceptancePending,
  acceptedConfirmed,
  acceptanceFailed,
  driverActionRequired,
  expired,
  duplicate,
}

extension AcceptanceStateX on AcceptanceState {
  String get label => switch (this) {
    AcceptanceState.idle => 'Idle',
    AcceptanceState.offerDetected => 'Offer detected',
    AcceptanceState.fareExtracted => 'Fare extracted',
    AcceptanceState.fareValidated => 'Fare validated',
    AcceptanceState.eligible => 'Eligible',
    AcceptanceState.rejected => 'Rejected',
    AcceptanceState.unknown => 'Unknown',
    AcceptanceState.acceptancePending => 'Acceptance pending',
    AcceptanceState.acceptedConfirmed => 'Accepted confirmed',
    AcceptanceState.acceptanceFailed => 'Acceptance failed',
    AcceptanceState.driverActionRequired => 'Driver action required',
    AcceptanceState.expired => 'Expired',
    AcceptanceState.duplicate => 'Duplicate',
  };

  String get storageValue => name;

  static AcceptanceState fromStorage(String? value, {bool? eligible}) {
    final legacy = switch (value) {
      'waitingForDriverAction' => AcceptanceState.driverActionRequired,
      'driverConfirmed' => AcceptanceState.acceptedConfirmed,
      'failed' => AcceptanceState.acceptanceFailed,
      'detected' => AcceptanceState.offerDetected,
      _ => null,
    };
    if (legacy != null) return legacy;
    for (final entry in AcceptanceState.values) {
      if (entry.name == value) return entry;
    }
    return eligible == true
        ? AcceptanceState.driverActionRequired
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
    if (driverConfirmation == DriverConfirmation.confirmed ||
        acceptanceState == AcceptanceState.acceptedConfirmed) {
      return AcceptanceState.acceptedConfirmed;
    }
    if (driverConfirmation == DriverConfirmation.dismissed ||
        acceptanceState == AcceptanceState.acceptanceFailed) {
      return AcceptanceState.acceptanceFailed;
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
    if (acceptanceState == AcceptanceState.acceptancePending) {
      return AcceptanceState.acceptancePending;
    }
    return AcceptanceState.driverActionRequired;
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
    );
  }

  String get fareLabel => fare == null ? '—' : formatRupees(fare!);
}
