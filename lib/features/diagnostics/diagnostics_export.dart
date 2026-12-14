import 'dart:convert';

import '../../domain/entities/app_settings.dart';
import '../../domain/entities/dashboard_stats.dart';
import '../../domain/entities/diagnostics_snapshot.dart';
import '../../domain/entities/offer_outcome.dart';
import '../../domain/entities/ride_offer.dart';

/// Phase 3: builds the privacy-safe compatibility / diagnostics export.
///
/// Built from an allow-list: only the fields named below are copied, so a
/// new field anywhere in the app never leaks into the export by default.
/// Excluded by construction: offer ids, fingerprints, dedupe keys, pickup and
/// drop addresses, rider ratings, payment types, screen text, exception
/// messages, foreground package history, serial numbers, ANDROID_ID,
/// accounts and phone numbers (none of these are read). Every string that
/// remains passes [DiagnosticsRedactor.scrub] as a second line of defence.
class DiagnosticsExport {
  const DiagnosticsExport._();

  static const String schema = 'shyblack-diagnostics/1';
  static const int maxOffers = 50;

  static const _deviceKeys = [
    'manufacturer',
    'brand',
    'model',
    'androidRelease',
    'sdkInt',
    'appVersionName',
    'appVersionCode',
    'screenWidthPx',
    'screenHeightPx',
    'densityDpi',
    'fontScale',
    'accessibilityEnabled',
    'accessibilityConnected',
    'overlayGranted',
    'notificationsEnabled',
    'batteryOptimizationIgnored',
    'backgroundRestricted',
    'standbyBucket',
    'screenshotApiAvailable',
    'gestureApiAvailable',
    'monitoringStatus',
    'productionAutoAcceptEnabled',
    'complianceAuthorized',
    'debuggableBuild',
    'accessibilityBound',
    'monitoringState',
    'monitoringStateReason',
  ];

  static const _platformKeys = [
    'platform',
    'enabled',
    'installed',
    'packageName',
    'appVersion',
    'interactionMode',
    'evidence',
  ];

  static Map<String, Object?> build({
    required Map<Object?, Object?> deviceReport,
    required AppSettings settings,
    required DiagnosticsSnapshot diagnostics,
    required List<RideOffer> offers,
    required DateTime now,
  }) {
    final device = <String, Object?>{
      for (final key in _deviceKeys) key: _scalar(deviceReport[key]),
    };
    final rawPlatforms = deviceReport['platforms'];
    final platforms = <Map<String, Object?>>[
      if (rawPlatforms is List)
        for (final entry in rawPlatforms)
          if (entry is Map)
            {for (final key in _platformKeys) key: _scalar(entry[key])},
    ];

    final recent = [...offers]
      ..sort((a, b) => b.detectedAt.compareTo(a.detectedAt));
    final window = recent.take(maxOffers).toList();
    final stats = DashboardStats.fromOffers(offers, now: now);

    final decisionCodes = <String, int>{};
    final actionReasons = <String, int>{};
    for (final offer in window) {
      _bump(decisionCodes, offer.evidence.decisionCode);
      _bump(actionReasons, _reasonKey(offer.evidence.outcomeReason));
    }

    return {
      'schema': schema,
      'generatedAt': _minute(now),
      'privacy':
          'No names, phone numbers, addresses, account ids, offer ids or '
          'screen text. Times are rounded to the minute.',
      'device': device,
      'screenContext': _screenContext(deviceReport['screenContext']),
      'platforms': platforms,
      'settings': {
        'minimumFare': settings.minimumFare,
        'maxPickupDistanceKm': settings.maxPickupDistanceKm,
        'confidenceThreshold': settings.confidenceThreshold,
        'enabledPlatforms': [
          for (final platform in settings.enabledPlatforms) platform.name,
        ]..sort(),
        'automaticAcceptanceEnabled': settings.automaticAcceptanceEnabled,
        'upiProtectionEnabled': settings.upiProtectionEnabled,
        'overlayEnabled': settings.overlayEnabled,
        'protectedAppCount': settings.securePackages.length,
      },
      'nativeHealth': {
        'accessibilityConnected': diagnostics.accessibilityConnected,
        'foregroundServiceAlive': diagnostics.foregroundServiceAlive,
        'monitoringIntentActive': diagnostics.monitoringIntentActive,
        'detectionEngine': _code(diagnostics.detectionEngine),
        'windowInspection': _code(diagnostics.windowInspection),
        'eventCount': diagnostics.eventCount,
        'detectionCount': diagnostics.detectionCount,
        'eligibleCount': diagnostics.eligibleCount,
        'ignoredCount': diagnostics.ignoredCount,
        'rejectedCount': diagnostics.rejectedCount,
        'errorCount': diagnostics.errorCount,
        'duplicatePreventedCount': diagnostics.duplicatePreventedCount,
        'serviceStartCount': diagnostics.serviceStartCount,
        'serviceRestartCount': diagnostics.serviceRestartCount,
        'p50LatencyMs': diagnostics.p50LatencyMs,
        'p95LatencyMs': diagnostics.p95LatencyMs,
        'maxLatencyMs': diagnostics.maxLatencyMs,
        'acceptanceVerification': _code(diagnostics.acceptanceVerification),
        'autoAcceptStatus': _code(diagnostics.autoAcceptStatus),
        'autoAcceptLastGateResult': _code(diagnostics.autoAcceptLastGateResult),
        'autoAcceptLastDispatchResult': _code(
          diagnostics.autoAcceptLastDispatchResult,
        ),
        'autoAcceptTestMode': diagnostics.autoAcceptTestMode,
      },
      'today': {
        'detected': stats.detected,
        'eligible': stats.eligible,
        'tapSent': stats.tapSent,
        'accepted': stats.accepted,
        'byOutcome': {
          for (final entry in stats.byOutcome.entries)
            entry.key.code: entry.value,
        },
      },
      'recentDecisionCodes': decisionCodes,
      'recentActionReasons': actionReasons,
      // Fix 3: newest critical offer-journal lines (native, sanitized).
      'eventJournal': _journal(deviceReport['eventJournalCritical']),
      'eventJournalBytes': _scalar(deviceReport['eventJournalBytes']),
      'recentOffers': [
        for (var index = 0; index < window.length; index++)
          _offer(index + 1, window[index], now),
      ],
    };
  }

  /// Fix 3: native journal lines as structured entries. Offer ids become
  /// per-export aliases (o1, o2, …) so events of one offer stay correlated
  /// without exporting the id; times become ISO strings; any value that
  /// still looks like personal data is dropped.
  static List<Map<String, Object?>> _journal(Object? raw) {
    if (raw is! List) return const [];
    final aliases = <String, String>{};
    final entries = <Map<String, Object?>>[];
    for (final line in raw.take(100)) {
      if (line is! String) continue;
      Object? decoded;
      try {
        decoded = jsonDecode(line);
      } on FormatException {
        continue;
      }
      if (decoded is! Map) continue;
      final entry = <String, Object?>{};
      final at = decoded['t'];
      if (at is int) {
        entry['at'] = DateTime.fromMillisecondsSinceEpoch(at, isUtc: true)
            .toIso8601String();
      }
      final id = decoded['id'];
      if (id is String) {
        entry['offer'] = aliases.putIfAbsent(id, () => 'o${aliases.length + 1}');
      }
      for (final MapEntry(:key, :value) in decoded.entries) {
        if (key == 't' || key == 'id' || key is! String) continue;
        if (value is! String && value is! num) continue;
        final text = '$value';
        if (DiagnosticsRedactor.findLeaks('"$text"').isNotEmpty) continue;
        entry[key] = value;
      }
      entries.add(entry);
    }
    return entries;
  }

  static String encode(Map<String, Object?> export) =>
      const JsonEncoder.withIndent('  ').convert(export);

  static Map<String, Object?> _offer(int seq, RideOffer offer, DateTime now) {
    final evidence = offer.evidence;
    final outcome = OfferOutcomeX.of(offer, now: now);
    return {
      'seq': seq,
      'platform': offer.platform.name,
      'at': _minute(offer.detectedAt),
      'fare': offer.fare == null ? null : (offer.fare! * 100).round() / 100,
      'confidencePct': (offer.confidence * 100).round(),
      'eligibility': offer.eligibility.name,
      'outcome': outcome.code,
      'tapSent': outcome.tapSent,
      'driverReport': offer.driverConfirmation.name,
      'source': _code(offer.source),
      'actionLabel': _label(offer.actionLabel),
      'pickupKm': evidence.pickupDistanceKm == null
          ? null
          : (evidence.pickupDistanceKm! * 10).round() / 10,
      'pickupStatus': _code(evidence.pickupStatus),
      'pickupSource': _code(evidence.pickupSource),
      'decisionCode': _code(evidence.decisionCode),
      'autoDecision': evidence.autoDecision,
      'safetyResult': _code(evidence.safetyResult),
      'dispatchResult': _code(evidence.dispatchResult),
      'interactionMode': _code(evidence.interactionMode),
      'actionMethod': _code(evidence.actionMethod),
      'stage': _code(evidence.outcomeStage),
      'reason': _code(evidence.outcomeReason),
      'verificationResult': _code(evidence.verificationResult),
      'verificationSource': _code(evidence.verificationSource),
      'verificationEvidence': _code(evidence.verificationEvidence),
    };
  }

  static void _bump(Map<String, int> counts, String? key) {
    if (key == null) return;
    final code = _code(key);
    if (code == null) return;
    counts[code] = (counts[code] ?? 0) + 1;
  }

  /// `failed_foreground_platform_conflict:com.x` → `failed_foreground…`.
  static String? _reasonKey(String? reason) => reason?.split(':').first;

  static String _minute(DateTime time) {
    final utc = time.toUtc();
    return DateTime.utc(
      utc.year,
      utc.month,
      utc.day,
      utc.hour,
      utc.minute,
    ).toIso8601String();
  }

  static final _codePattern = RegExp(r'[^A-Za-z0-9_.:=, -]');

  /// Machine codes only: anything else is stripped, then scrubbed.
  static String? _code(String? value) {
    if (value == null) return null;
    // Scrub first: stripping '@' or '+' first would hide an email or phone
    // number from the detector.
    final cleaned = DiagnosticsRedactor.scrub(
      value,
    ).replaceAll(_codePattern, '').trim();
    if (cleaned.isEmpty) return null;
    return cleaned.length > 120 ? cleaned.substring(0, 120) : cleaned;
  }

  /// Button labels (e.g. "Accept", "मैच") help diagnose language issues
  /// (U5); kept to letters/spaces and 24 characters.
  static String? _label(String? value) {
    if (value == null) return null;
    final cleaned = value
        .replaceAll(RegExp(r'[^\p{L}\p{M} ]', unicode: true), '')
        .trim();
    if (cleaned.isEmpty) return null;
    return cleaned.length > 24 ? cleaned.substring(0, 24) : cleaned;
  }

  static final _screenCountKey = RegExp(r'^(on|locked|off)\.[a-z_]+$');
  static const _screens = {'on', 'locked', 'off'};

  /// Screen-off/lock counts and transitions: only known keys, integers and
  /// minute-rounded times are exported.
  static Map<String, Object?>? _screenContext(Object? raw) {
    if (raw is! Map) return null;
    final counts = <String, int>{};
    final rawCounts = raw['counts'];
    if (rawCounts is Map) {
      for (final entry in rawCounts.entries) {
        final key = entry.key;
        final value = entry.value;
        if (key is String && _screenCountKey.hasMatch(key) && value is int) {
          counts[key] = value;
        }
      }
    }
    final transitions = <Map<String, Object?>>[];
    final rawTransitions = raw['transitions'];
    if (rawTransitions is List) {
      for (final item in rawTransitions) {
        if (item is! Map) continue;
        final at = item['at'];
        final screen = item['screen'];
        if (at is! int || screen is! String || !_screens.contains(screen)) {
          continue;
        }
        transitions.add({
          'at': _minute(DateTime.fromMillisecondsSinceEpoch(at)),
          'screen': screen,
        });
      }
    }
    final screen = raw['screen'];
    return {
      'screen': screen is String && _screens.contains(screen) ? screen : null,
      'counts': counts,
      'transitions': transitions,
    };
  }

  static Object? _scalar(Object? value) => switch (value) {
    null => null,
    bool() || int() || double() => value,
    String() => _code(value),
    _ => null,
  };
}

/// Second-line redaction applied to export strings, and the leak detector
/// used by tests and by the export screen before anything is shared.
abstract final class DiagnosticsRedactor {
  static final _email = RegExp(r'[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}');
  static final _uuid = RegExp(
    r'[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}',
  );
  // 8+ digits, optionally with a + prefix and separators: phone numbers,
  // account numbers, ANDROID_ID-like values.
  static final _longNumber = RegExp(r'\+?\d(?:[\s-]?\d){7,}');

  // Minute-rounded ISO timestamps are intentional; not phone numbers.
  static final _isoTime = RegExp(
    r'\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?Z?',
  );

  static bool _hasLongNumber(String value) =>
      _longNumber.hasMatch(value.replaceAll(_isoTime, ' '));

  static String scrub(String input) {
    final withoutContacts = input
        .replaceAll(_email, '[redacted]')
        .replaceAll(_uuid, '[redacted]');
    if (!_hasLongNumber(withoutContacts)) return withoutContacts;
    return withoutContacts.replaceAll(_longNumber, '[redacted]');
  }

  /// Returns human-readable descriptions of anything in [text] that looks
  /// like personal data. Numeric JSON values (counts, versions) are skipped:
  /// only quoted strings are inspected.
  static List<String> findLeaks(String text, {Iterable<String> known = const []}) {
    final leaks = <String>[];
    final strings = RegExp(r'"((?:[^"\\]|\\.)*)"').allMatches(text);
    for (final match in strings) {
      final value = match.group(1)!;
      if (_email.hasMatch(value)) leaks.add('email: $value');
      if (_uuid.hasMatch(value)) leaks.add('uuid: $value');
      if (_hasLongNumber(value)) leaks.add('long number: $value');
    }
    for (final secret in known) {
      if (secret.isNotEmpty && text.contains(secret)) {
        leaks.add('known value present: $secret');
      }
    }
    return leaks;
  }
}
