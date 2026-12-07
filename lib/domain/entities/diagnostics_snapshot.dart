class DiagnosticsSnapshot {
  const DiagnosticsSnapshot({
    this.lastEventAt = 0,
    this.lastEventPackage,
    this.lastEventType = 0,
    this.eventCount = 0,
    this.lastDetectedAt = 0,
    this.lastPlatform,
    this.detectionCount = 0,
    this.lastFare,
    this.lastFarePaise,
    this.lastConfidence = 0,
    this.lastFareReason,
    this.lastExtractedAt = 0,
    this.lastDecision,
    this.lastDecisionReason,
    this.lastDecidedAt = 0,
    this.lastMinimumFare,
    this.lastMinimumFarePaise,
    this.lastDurationMs = 0,
    this.lastPersistedAt = 0,
    this.persistedCount = 0,
    this.lastNotifiedAt = 0,
    this.notificationCount = 0,
    this.eligibleCount = 0,
    this.ignoredCount = 0,
    this.rejectedCount = 0,
    this.errorCount = 0,
    this.lastError,
    this.lastErrorAt = 0,
    this.serviceStartCount = 0,
    this.serviceRestartCount = 0,
    this.duplicatePreventedCount = 0,
    this.foregroundServiceAlive = false,
    this.monitoringIntentActive = false,
    this.lastRestoreSource,
    this.lastRestoreSuccess = false,
    this.lastRestoreAt = 0,
    this.accessibilityConnected = false,
    this.accessibilityChangedAt = 0,
    this.uberEventReception = 'INACTIVE',
    this.lastUberWindowEventAt = 0,
    this.lastUberWindowId = 0,
    this.windowInspection = 'FAILED',
    this.windowInspectionMs = 0,
    this.detectionEngine = 'ACTIVE',
    this.detectionFailureReason,
    this.lastDetectionLatencyMs = 0,
    this.p50LatencyMs = 0,
    this.p95LatencyMs = 0,
    this.p99LatencyMs = 0,
    this.maxLatencyMs = 0,
    this.lastAcceptanceAttempt = 0,
    this.acceptanceVerification = 'automaticAcceptanceUnavailable',
    this.productionAutoAcceptEnabled = false,
    this.autoAcceptTestMode = false,
    this.autoAcceptTestDecisionEnabled = false,
    this.realPlatformActionsAllowed = false,
    this.autoAcceptTestScenario = 'unset',
    this.autoAcceptTestResultCount = 0,
    this.autoAcceptLastDecision,
    this.autoAcceptLastFare,
    this.autoAcceptLastDispatchResult,
    this.autoAcceptLastGateResult,
    this.autoAcceptStatus = 'UNKNOWN',
  });

  final int lastEventAt;
  final String? lastEventPackage;
  final int lastEventType;
  final int eventCount;
  final int lastDetectedAt;
  final String? lastPlatform;
  final int detectionCount;
  final double? lastFare;
  final int? lastFarePaise;
  final double lastConfidence;
  final String? lastFareReason;
  final int lastExtractedAt;
  final String? lastDecision;
  final String? lastDecisionReason;
  final int lastDecidedAt;
  final double? lastMinimumFare;
  final int? lastMinimumFarePaise;
  final int lastDurationMs;
  final int lastPersistedAt;
  final int persistedCount;
  final int lastNotifiedAt;
  final int notificationCount;
  final int eligibleCount;
  final int ignoredCount;
  final int rejectedCount;
  final int errorCount;
  final String? lastError;
  final int lastErrorAt;
  final int serviceStartCount;
  final int serviceRestartCount;
  final int duplicatePreventedCount;
  final bool foregroundServiceAlive;
  final bool monitoringIntentActive;
  final String? lastRestoreSource;
  final bool lastRestoreSuccess;
  final int lastRestoreAt;
  final bool accessibilityConnected;
  final int accessibilityChangedAt;
  final String uberEventReception;
  final int lastUberWindowEventAt;
  final int lastUberWindowId;
  final String windowInspection;
  final int windowInspectionMs;
  final String detectionEngine;
  final String? detectionFailureReason;
  final int lastDetectionLatencyMs;
  final int p50LatencyMs;
  final int p95LatencyMs;
  final int p99LatencyMs;
  final int maxLatencyMs;
  final int lastAcceptanceAttempt;
  final String acceptanceVerification;
  final bool productionAutoAcceptEnabled;
  final bool autoAcceptTestMode;
  final bool autoAcceptTestDecisionEnabled;
  final bool realPlatformActionsAllowed;
  final String autoAcceptTestScenario;
  final int autoAcceptTestResultCount;
  final bool? autoAcceptLastDecision;
  final double? autoAcceptLastFare;
  final String? autoAcceptLastDispatchResult;
  final String? autoAcceptLastGateResult;
  final String autoAcceptStatus;

  DateTime? get lastEventTime => _time(lastEventAt);
  DateTime? get lastDetectedTime => _time(lastDetectedAt);
  DateTime? get lastExtractedTime => _time(lastExtractedAt);
  DateTime? get lastDecidedTime => _time(lastDecidedAt);
  DateTime? get lastPersistedTime => _time(lastPersistedAt);
  DateTime? get lastNotifiedTime => _time(lastNotifiedAt);
  DateTime? get lastErrorTime => _time(lastErrorAt);
  DateTime? get lastRestoreTime => _time(lastRestoreAt);
  DateTime? get accessibilityChangedTime => _time(accessibilityChangedAt);
  DateTime? get lastUberWindowEventTime => _time(lastUberWindowEventAt);
  DateTime? get lastAcceptanceAttemptTime => _time(lastAcceptanceAttempt);

  static DateTime? _time(int millis) =>
      millis > 0 ? DateTime.fromMillisecondsSinceEpoch(millis) : null;

  factory DiagnosticsSnapshot.fromMap(Map<Object?, Object?> map) {
    return DiagnosticsSnapshot(
      lastEventAt: _int(map['lastEventAt']),
      lastEventPackage: map['lastEventPackage'] as String?,
      lastEventType: _int(map['lastEventType']),
      eventCount: _int(map['eventCount']),
      lastDetectedAt: _int(map['lastDetectedAt']),
      lastPlatform: map['lastPlatform'] as String?,
      detectionCount: _int(map['detectionCount']),
      lastFare: _double(map['lastFare']),
      lastFarePaise: _intOrNull(map['lastFarePaise']),
      lastConfidence: _double(map['lastConfidence']) ?? 0,
      lastFareReason: map['lastFareReason'] as String?,
      lastExtractedAt: _int(map['lastExtractedAt']),
      lastDecision: map['lastDecision'] as String?,
      lastDecisionReason: map['lastDecisionReason'] as String?,
      lastDecidedAt: _int(map['lastDecidedAt']),
      lastMinimumFare: _double(map['lastMinimumFare']),
      lastMinimumFarePaise: _intOrNull(map['lastMinimumFarePaise']),
      lastDurationMs: _int(map['lastDurationMs']),
      lastPersistedAt: _int(map['lastPersistedAt']),
      persistedCount: _int(map['persistedCount']),
      lastNotifiedAt: _int(map['lastNotifiedAt']),
      notificationCount: _int(map['notificationCount']),
      eligibleCount: _int(map['eligibleCount']),
      ignoredCount: _int(map['ignoredCount']),
      rejectedCount: _int(map['rejectedCount']),
      errorCount: _int(map['errorCount']),
      lastError: map['lastError'] as String?,
      lastErrorAt: _int(map['lastErrorAt']),
      serviceStartCount: _int(map['serviceStartCount']),
      serviceRestartCount: _int(map['serviceRestartCount']),
      duplicatePreventedCount: _int(map['duplicatePreventedCount']),
      foregroundServiceAlive: map['foregroundServiceAlive'] as bool? ?? false,
      monitoringIntentActive: map['monitoringIntentActive'] as bool? ?? false,
      lastRestoreSource: map['lastRestoreSource'] as String?,
      lastRestoreSuccess: map['lastRestoreSuccess'] as bool? ?? false,
      lastRestoreAt: _int(map['lastRestoreAt']),
      accessibilityConnected: map['accessibilityConnected'] as bool? ?? false,
      accessibilityChangedAt: _int(map['accessibilityChangedAt']),
      uberEventReception: map['uberEventReception'] as String? ?? 'INACTIVE',
      lastUberWindowEventAt: _int(map['lastUberWindowEventAt']),
      lastUberWindowId: _int(map['lastUberWindowId']),
      windowInspection: map['windowInspection'] as String? ?? 'FAILED',
      windowInspectionMs: _int(map['windowInspectionMs']),
      detectionEngine: map['detectionEngine'] as String? ?? 'ACTIVE',
      detectionFailureReason: map['detectionFailureReason'] as String?,
      lastDetectionLatencyMs: _int(map['lastDetectionLatencyMs']),
      p50LatencyMs: _int(map['p50LatencyMs']),
      p95LatencyMs: _int(map['p95LatencyMs']),
      p99LatencyMs: _int(map['p99LatencyMs']),
      maxLatencyMs: _int(map['maxLatencyMs']),
      lastAcceptanceAttempt: _int(map['lastAcceptanceAttempt']),
      acceptanceVerification:
          map['acceptanceVerification'] as String? ??
          'automaticAcceptanceUnavailable',
      productionAutoAcceptEnabled:
          map['productionAutoAcceptEnabled'] as bool? ?? false,
      autoAcceptTestMode: map['autoAcceptTestMode'] as bool? ?? false,
      autoAcceptTestDecisionEnabled:
          map['autoAcceptTestDecisionEnabled'] as bool? ?? false,
      realPlatformActionsAllowed:
          map['realPlatformActionsAllowed'] as bool? ?? false,
      autoAcceptTestScenario:
          map['autoAcceptTestScenario'] as String? ?? 'unset',
      autoAcceptTestResultCount: _int(map['autoAcceptTestResultCount']),
      autoAcceptLastDecision: map['autoAcceptLastDecision'] as bool?,
      autoAcceptLastFare: _double(map['autoAcceptLastFare']),
      autoAcceptLastDispatchResult:
          map['autoAcceptLastDispatchResult'] as String?,
      autoAcceptLastGateResult: map['autoAcceptLastGateResult'] as String?,
      autoAcceptStatus: map['autoAcceptStatus'] as String? ?? 'UNKNOWN',
    );
  }

  static int _int(Object? value) => (value as num?)?.toInt() ?? 0;

  static int? _intOrNull(Object? value) => (value as num?)?.toInt();

  static double? _double(Object? value) => (value as num?)?.toDouble();
}
