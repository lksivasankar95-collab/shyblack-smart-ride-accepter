/// Phase 2: what native code reported about an offer beyond its fare.
///
/// Every field is nullable. A null means "native did not report this" (an
/// older build, or the stage was never reached); it is never filled in with a
/// guess. Columns are added by schema v6 (additive, nullable).
class OutcomeEvidence {
  const OutcomeEvidence({
    this.pickupDistanceKm,
    this.pickupStatus,
    this.pickupSource,
    this.decisionCode,
    this.autoDecision,
    this.safetyResult,
    this.dispatchResult,
    this.interactionMode,
    this.actionMethod,
    this.outcomeStage,
    this.outcomeReason,
    this.verificationSource,
    this.verificationResult,
    this.verificationEvidence,
    this.notificationStatus,
    this.dropDistanceKm,
  });

  static const empty = OutcomeEvidence();

  // From the detection record (decision time).
  final double? pickupDistanceKm;
  final String? pickupStatus;
  final String? pickupSource;
  final String? decisionCode;
  final bool? autoDecision;
  final String? safetyResult;
  final String? dispatchResult;
  final String? interactionMode;

  // From the latest lifecycle state event (dispatch / verification time).
  final String? actionMethod;
  final String? outcomeStage;
  final String? outcomeReason;
  final String? verificationSource;
  final String? verificationResult;
  final String? verificationEvidence;

  // Eligible-offer notification outcome (schema v7): posted,
  // disabled_in_settings, permission_denied, channel_blocked, failed.
  // Null = no notification attempt was reported for this offer.
  final String? notificationStatus;

  // Schema v8: the second leg distance (pickup → drop) shown on the card.
  final double? dropDistanceKm;

  /// SQLite column names, in schema order (v6).
  static const columns = <String, String>{
    'pickup_distance_km': 'REAL',
    'pickup_status': 'TEXT',
    'pickup_source': 'TEXT',
    'decision_code': 'TEXT',
    'auto_decision': 'INTEGER',
    'safety_result': 'TEXT',
    'dispatch_result': 'TEXT',
    'interaction_mode': 'TEXT',
    'action_method': 'TEXT',
    'outcome_stage': 'TEXT',
    'outcome_reason': 'TEXT',
    'verification_source': 'TEXT',
    'verification_result': 'TEXT',
    'verification_evidence': 'TEXT',
  };

  /// Columns added by schema v7 (additive, nullable).
  static const v7Columns = <String, String>{'notification_status': 'TEXT'};

  /// Columns added by schema v8 (additive, nullable).
  static const v8Columns = <String, String>{'drop_distance_km': 'REAL'};

  bool get isEmpty => toColumns().values.every((value) => value == null);

  /// Parses the detection-record keys sent by `DetectionRecord.toMap()`.
  factory OutcomeEvidence.fromNativeDetection(Map<Object?, Object?> map) =>
      OutcomeEvidence(
        pickupDistanceKm: (map['pickupDistanceKm'] as num?)?.toDouble(),
        pickupStatus: _string(map['pickupStatus']),
        pickupSource: _string(map['pickupSource']),
        decisionCode: _string(map['decisionCode']),
        autoDecision: map['autoDecision'] is bool
            ? map['autoDecision'] as bool
            : null,
        safetyResult: _string(map['safetyResult']),
        dispatchResult: _string(map['dispatchResult']),
        interactionMode: _string(map['interactionMode']),
        notificationStatus: _string(map['notificationStatus']),
        dropDistanceKm: (map['dropDistanceKm'] as num?)?.toDouble(),
      );

  Map<String, Object?> toColumns() => {
    'pickup_distance_km': pickupDistanceKm,
    'pickup_status': pickupStatus,
    'pickup_source': pickupSource,
    'decision_code': decisionCode,
    'auto_decision': autoDecision == null ? null : (autoDecision! ? 1 : 0),
    'safety_result': safetyResult,
    'dispatch_result': dispatchResult,
    'interaction_mode': interactionMode,
    'action_method': actionMethod,
    'outcome_stage': outcomeStage,
    'outcome_reason': outcomeReason,
    'verification_source': verificationSource,
    'verification_result': verificationResult,
    'verification_evidence': verificationEvidence,
    'notification_status': notificationStatus,
    'drop_distance_km': dropDistanceKm,
  };

  factory OutcomeEvidence.fromColumns(Map<String, Object?> map) {
    final auto = (map['auto_decision'] as num?)?.toInt();
    return OutcomeEvidence(
      pickupDistanceKm: (map['pickup_distance_km'] as num?)?.toDouble(),
      pickupStatus: map['pickup_status'] as String?,
      pickupSource: map['pickup_source'] as String?,
      decisionCode: map['decision_code'] as String?,
      autoDecision: auto == null ? null : auto == 1,
      safetyResult: map['safety_result'] as String?,
      dispatchResult: map['dispatch_result'] as String?,
      interactionMode: map['interaction_mode'] as String?,
      actionMethod: map['action_method'] as String?,
      outcomeStage: map['outcome_stage'] as String?,
      outcomeReason: map['outcome_reason'] as String?,
      verificationSource: map['verification_source'] as String?,
      verificationResult: map['verification_result'] as String?,
      verificationEvidence: map['verification_evidence'] as String?,
      notificationStatus: map['notification_status'] as String?,
      dropDistanceKm: (map['drop_distance_km'] as num?)?.toDouble(),
    );
  }

  static String? _string(Object? value) =>
      value is String && value.isNotEmpty ? value : null;
}
