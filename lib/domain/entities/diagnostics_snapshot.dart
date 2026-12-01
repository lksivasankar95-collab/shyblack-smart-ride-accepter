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

  DateTime? get lastEventTime => _time(lastEventAt);
  DateTime? get lastDetectedTime => _time(lastDetectedAt);
  DateTime? get lastExtractedTime => _time(lastExtractedAt);
  DateTime? get lastDecidedTime => _time(lastDecidedAt);
  DateTime? get lastPersistedTime => _time(lastPersistedAt);
  DateTime? get lastNotifiedTime => _time(lastNotifiedAt);
  DateTime? get lastErrorTime => _time(lastErrorAt);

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
    );
  }

  static int _int(Object? value) => (value as num?)?.toInt() ?? 0;

  static int? _intOrNull(Object? value) => (value as num?)?.toInt();

  static double? _double(Object? value) => (value as num?)?.toDouble();
}
