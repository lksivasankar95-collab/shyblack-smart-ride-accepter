import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../money.dart';
import '../../domain/entities/detection_event.dart';
import '../../domain/entities/diagnostics_snapshot.dart';
import '../../domain/entities/monitoring_state.dart';
import '../../domain/entities/permissions_state.dart';
import '../../domain/entities/ride_platform.dart';

class NativeMonitoringSnapshot {
  const NativeMonitoringSnapshot({
    required this.status,
    required this.minimumFare,
    required this.enabledPlatforms,
    required this.overlayVisible,
    this.upiProtectionActive = false,
    this.secureAppActive = false,
    this.productionAutoAcceptEnabled = false,
    this.complianceAuthorized = false,
    this.capability = MonitoringCapability.unknown,
    this.capabilityReason,
    this.capabilityIssues = const [],
  });

  final MonitoringStatus status;
  final double minimumFare;
  final Set<RidePlatform> enabledPlatforms;
  final bool overlayVisible;
  final bool upiProtectionActive;
  final bool secureAppActive;
  final bool productionAutoAcceptEnabled;
  final bool complianceAuthorized;

  /// Explicit native monitoring state; [MonitoringCapability.unknown] when
  /// the native build does not report it.
  final MonitoringCapability capability;
  final String? capabilityReason;
  final List<String> capabilityIssues;
}

/// A durable acceptance-state change produced by Android (H4), with the
/// Phase 2 detail (stage, reason, method, verification). Detail fields are
/// null when the native build did not report them.
class NativeStateEvent {
  const NativeStateEvent({
    required this.eventId,
    required this.recordId,
    required this.state,
    required this.at,
    this.stage,
    this.reason,
    this.actionMethod,
    this.verificationSource,
    this.verificationResult,
    this.evidence,
  });

  factory NativeStateEvent.fromMap(Map<Object?, Object?> map) =>
      NativeStateEvent(
        eventId: map['eventId'] as String? ?? '',
        recordId: map['recordId'] as String? ?? '',
        state: map['state'] as String? ?? '',
        at: (map['at'] as num?)?.toInt() ?? 0,
        stage: _text(map['stage']),
        reason: _text(map['reason']),
        actionMethod: _text(map['actionMethod']),
        verificationSource: _text(map['verificationSource']),
        verificationResult: _text(map['verificationResult']),
        evidence: _text(map['evidence']),
      );

  static String? _text(Object? value) =>
      value is String && value.isNotEmpty ? value : null;

  final String eventId;
  final String recordId;
  final String state;
  final int at;
  final String? stage;
  final String? reason;
  final String? actionMethod;
  final String? verificationSource;
  final String? verificationResult;
  final String? evidence;
}

/// Thrown when a safety-relevant native call fails (M6). These calls must
/// never fail silently: the UI shows the error instead.
class NativeBridgeException implements Exception {
  NativeBridgeException(this.method, this.message);

  final String method;
  final String? message;

  @override
  String toString() => '$method failed: ${message ?? 'unknown error'}';
}

class NativeBridge {
  NativeBridge({MethodChannel? channel})
    : _channel = channel ?? const MethodChannel(channelName);

  static const String channelName = 'com.shyblack.ride/control';

  final MethodChannel _channel;

  bool get _isAndroid =>
      !kIsWeb && defaultTargetPlatform == TargetPlatform.android;

  Future<PermissionsState> getPermissions() async {
    if (!_isAndroid) return const PermissionsState();
    try {
      final map = await _channel.invokeMapMethod<String, Object?>(
        'getPermissions',
      );
      return PermissionsState(
        accessibilityEnabled: map?['accessibilityEnabled'] as bool? ?? false,
        overlayGranted: map?['overlayGranted'] as bool? ?? false,
        notificationsEnabled: map?['notificationsEnabled'] as bool? ?? false,
        batteryOptimizationIgnored:
            map?['batteryOptimizationIgnored'] as bool? ?? false,
      );
    } on PlatformException catch (error) {
      debugPrint('getPermissions failed: ${error.message}');
      return const PermissionsState();
    }
  }

  Future<void> openAccessibilitySettings() async {
    if (!_isAndroid) return;
    await _invoke('openAccessibilitySettings');
  }

  Future<void> openOverlaySettings() async {
    if (!_isAndroid) return;
    await _invoke('openOverlaySettings');
  }

  Future<void> openNotificationSettings() async {
    if (!_isAndroid) return;
    await _invoke('openNotificationSettings');
  }

  /// The tab a notification tap asked for ('history'), returned once.
  Future<String?> consumeLaunchTab() async {
    if (!_isAndroid) return null;
    try {
      return await _channel.invokeMethod<String>('consumeLaunchTab');
    } on PlatformException catch (error) {
      debugPrint('consumeLaunchTab failed: ${error.message}');
    } on MissingPluginException {
      debugPrint('consumeLaunchTab unavailable on this platform');
    }
    return null;
  }

  Future<void> requestNotificationPermission() async {
    if (!_isAndroid) return;
    await _invoke('requestNotificationPermission');
  }

  Future<void> openBatteryOptimizationSettings() async {
    if (!_isAndroid) return;
    await _invoke('openBatteryOptimizationSettings');
  }

  Future<void> syncSettings({
    required double minimumFare,
    required double maxPickupDistanceKm,
    required Set<RidePlatform> platforms,
    required bool notificationsEnabled,
    required bool overlayEnabled,
    required Set<String> securePackages,
    required bool upiProtectionEnabled,
    bool automaticAcceptanceEnabled = false,
  }) async {
    if (!_isAndroid) return;
    await _invokeChecked('syncSettings', {
      'minimumFare': minimumFare,
      'minimumFarePaise': rupeesToPaise(minimumFare),
      'maxPickupDistanceKm': maxPickupDistanceKm,
      'platforms': platforms.map((platform) => platform.name).toList(),
      'notificationsEnabled': notificationsEnabled,
      'overlayEnabled': overlayEnabled,
      'securePackages': securePackages.toList(growable: false),
      'upiProtectionEnabled': upiProtectionEnabled,
      'automaticAcceptanceEnabled': automaticAcceptanceEnabled,
    });
  }

  /// Called only after the user confirms the enable dialog; lets the next
  /// settings sync turn native production auto accept on (M6).
  Future<void> armAutomaticAcceptance() async {
    if (!_isAndroid) return;
    await _invokeChecked('armAutomaticAcceptance');
  }

  /// Official ShyBlack Telegram channel: every new update is posted here.
  static const String officialTelegramUrl = 'https://t.me/+4P_CvYDkLJAwNDg9';

  /// Opens the official Telegram channel; false when no app can open it.
  Future<bool> openOfficialTelegram() async {
    if (!_isAndroid) return false;
    try {
      final opened = await _channel.invokeMethod<bool>('openTelegram', {
        'url': officialTelegramUrl,
      });
      return opened ?? false;
    } on PlatformException {
      return false;
    } on MissingPluginException {
      return false;
    }
  }

  /// Official ShyBlack website (Firebase Hosting, deployed 2026-12-18).
  static const String websiteUrl =
      'https://shyblack-trading-intelli-3ce5b.web.app/';
  static const String downloadPageUrl = '${websiteUrl}download';
  static const String privacyPolicyUrl = '${websiteUrl}privacy';
  static const String supportUrl = '${websiteUrl}contact';

  /// Opens an official ShyBlack link (website or Telegram) in the external
  /// browser. Native code refuses any other URL. False when nothing opened.
  Future<bool> openOfficialLink(String url) async {
    if (!_isAndroid) return false;
    try {
      final opened = await _channel.invokeMethod<bool>('openOfficialLink', {
        'url': url,
      });
      return opened ?? false;
    } on PlatformException {
      return false;
    } on MissingPluginException {
      return false;
    }
  }

  /// Installed version, e.g. `1.0.37 (39)`; null when unavailable.
  Future<String?> getAppVersion() async {
    if (!_isAndroid) return null;
    try {
      final raw = await _channel.invokeMapMethod<String, Object?>(
        'getAppVersion',
      );
      final name = raw?['versionName'] as String?;
      if (name == null) return null;
      final code = raw?['versionCode'];
      return code == null ? name : '$name ($code)';
    } on PlatformException {
      return null;
    } on MissingPluginException {
      return null;
    }
  }

  /// Owner request 2026-12-17: each ride app's own minimum fare and pickup
  /// limit (null = the global setting). Stored natively.
  Future<List<PlatformRuleState>> getPlatformRules() async {
    if (!_isAndroid) return const [];
    try {
      final raw = await _channel.invokeMethod<List<Object?>>(
        'getPlatformRules',
      );
      return (raw ?? const [])
          .whereType<Map<Object?, Object?>>()
          .map(PlatformRuleState.fromMap)
          .toList(growable: false);
    } on PlatformException {
      return const [];
    } on MissingPluginException {
      return const [];
    }
  }

  /// Saves [platform]'s own limits; null clears a field (global applies).
  Future<bool> setPlatformRule({
    required String platform,
    int? minimumFarePaise,
    double? maxPickupDistanceKm,
  }) async {
    if (!_isAndroid) return false;
    try {
      final saved = await _channel.invokeMethod<bool>('setPlatformRule', {
        'platform': platform,
        'minimumFarePaise': minimumFarePaise,
        'maxPickupDistanceKm': maxPickupDistanceKm,
      });
      return saved ?? false;
    } on PlatformException catch (error) {
      throw NativeBridgeException('setPlatformRule', error.message);
    }
  }

  /// Wait before an automatic accept tap, 0–1000 ms (stored natively).
  static const int acceptDelayMinMs = 0;
  static const int acceptDelayMaxMs = 1000;

  Future<int> getAcceptDelayMs() async {
    if (!_isAndroid) return 0;
    try {
      final ms = await _channel.invokeMethod<int>('getAcceptDelayMs');
      return (ms ?? 0).clamp(acceptDelayMinMs, acceptDelayMaxMs);
    } on PlatformException {
      return 0;
    } on MissingPluginException {
      return 0;
    }
  }

  /// Saves [ms] (clamped natively to 0–1000) and returns the stored value.
  Future<int> setAcceptDelayMs(int ms) async {
    final safe = ms.clamp(acceptDelayMinMs, acceptDelayMaxMs);
    if (!_isAndroid) return safe;
    try {
      final stored = await _channel.invokeMethod<int>('setAcceptDelayMs', {
        'ms': safe,
      });
      return stored ?? safe;
    } on PlatformException catch (error) {
      throw NativeBridgeException('setAcceptDelayMs', error.message);
    }
  }

  Future<bool> startMonitoring() async {
    if (!_isAndroid) return false;
    try {
      final result = await _channel.invokeMethod<bool>('startMonitoring');
      return result ?? false;
    } on PlatformException catch (error) {
      debugPrint('startMonitoring failed: ${error.message}');
      return false;
    }
  }

  Future<void> pauseMonitoring() async {
    if (!_isAndroid) return;
    await _invokeChecked('pauseMonitoring');
  }

  Future<void> resumeMonitoring() async {
    if (!_isAndroid) return;
    await _invokeChecked('resumeMonitoring');
  }

  Future<void> stopMonitoring() async {
    if (!_isAndroid) return;
    await _invokeChecked('stopMonitoring');
  }

  Future<void> setUpiProtectionActive(bool active) async {
    if (!_isAndroid) return;
    await _invokeChecked('setUpiProtectionActive', {'active': active});
  }

  Future<void> setOverlayEnabled(bool enabled) async {
    if (!_isAndroid) return;
    await _invoke('setOverlayEnabled', {'enabled': enabled});
  }

  Future<NativeMonitoringSnapshot> getMonitoringSnapshot() async {
    const fallback = NativeMonitoringSnapshot(
      status: MonitoringStatus.stopped,
      minimumFare: 50,
      enabledPlatforms: {
        RidePlatform.rapido,
        RidePlatform.uber,
        RidePlatform.ola,
      },
      overlayVisible: false,
      upiProtectionActive: false,
      secureAppActive: false,
    );
    if (!_isAndroid) return fallback;
    try {
      final map = await _channel.invokeMapMethod<String, Object?>(
        'getMonitoringSnapshot',
      );
      if (map == null) return fallback;
      final platforms = (map['enabledPlatforms'] as List<Object?>? ?? const [])
          .whereType<String>()
          .toSet();
      return NativeMonitoringSnapshot(
        status: MonitoringStatusX.fromNative(map['status'] as String?),
        minimumFare: (map['minimumFare'] as num?)?.toDouble() ?? 50,
        enabledPlatforms: platforms.isEmpty
            ? const {}
            : RidePlatform.values
                  .where((platform) => platforms.contains(platform.name))
                  .toSet(),
        overlayVisible: map['overlayVisible'] as bool? ?? false,
        upiProtectionActive: map['upiProtectionActive'] as bool? ?? false,
        secureAppActive: map['secureAppActive'] as bool? ?? false,
        productionAutoAcceptEnabled:
            map['productionAutoAcceptEnabled'] as bool? ?? false,
        complianceAuthorized: map['complianceAuthorized'] as bool? ?? false,
        capability: MonitoringCapabilityX.fromNative(
          map['monitoringState'] as String?,
        ),
        capabilityReason: map['monitoringStateReason'] as String?,
        capabilityIssues:
            (map['monitoringIssues'] as List<Object?>? ?? const [])
                .whereType<String>()
                .toList(growable: false),
      );
    } on PlatformException catch (error) {
      debugPrint('getMonitoringSnapshot failed: ${error.message}');
      return fallback;
    }
  }

  /// Phase 3: device compatibility facts (no serial, ANDROID_ID, accounts).
  Future<Map<Object?, Object?>> getDeviceReport() async {
    if (!_isAndroid) return const {};
    try {
      final map = await _channel.invokeMapMethod<Object?, Object?>(
        'getDeviceReport',
      );
      return map ?? const {};
    } on PlatformException catch (error) {
      debugPrint('getDeviceReport failed: ${error.message}');
      return const {};
    }
  }

  /// Phase 3: opens the Android share sheet with already-redacted text.
  /// Nothing is sent anywhere unless the user picks a destination.
  Future<bool> shareText({
    required String text,
    required String subject,
  }) async {
    if (!_isAndroid) return false;
    try {
      final shared = await _channel.invokeMethod<bool>('shareText', {
        'text': text,
        'subject': subject,
      });
      return shared ?? false;
    } on PlatformException catch (error) {
      debugPrint('shareText failed: ${error.message}');
      return false;
    }
  }

  Future<DiagnosticsSnapshot> getDiagnostics() async {
    if (!_isAndroid) return const DiagnosticsSnapshot();
    try {
      final map = await _channel.invokeMapMethod<Object?, Object?>(
        'getDiagnostics',
      );
      if (map == null) return const DiagnosticsSnapshot();
      return DiagnosticsSnapshot.fromMap(map);
    } on PlatformException catch (error) {
      debugPrint('getDiagnostics failed: ${error.message}');
      return const DiagnosticsSnapshot();
    }
  }

  Future<List<NativeDetection>> getPendingDetections() async {
    if (!_isAndroid) return const [];
    try {
      final rows = await _channel.invokeListMethod<Object?>(
        'getPendingDetections',
      );
      if (rows == null) return const [];
      return rows
          .whereType<Map<Object?, Object?>>()
          .map(NativeDetection.fromMap)
          .where((detection) => detection.id.isNotEmpty)
          .toList(growable: false);
    } on PlatformException catch (error) {
      debugPrint('getPendingDetections failed: ${error.message}');
      return const [];
    }
  }

  /// Acknowledges detections that were durably committed to SQLite (H4).
  /// Failures propagate so the caller does not assume the native queue was
  /// trimmed; the detections are then redelivered and deduplicated by id.
  Future<void> acknowledgeDetections(List<String> ids) async {
    if (!_isAndroid || ids.isEmpty) return;
    await _invokeChecked('acknowledgeDetections', {'ids': ids});
  }

  Future<List<NativeStateEvent>> getPendingStateEvents() async {
    if (!_isAndroid) return const [];
    try {
      final rows = await _channel.invokeListMethod<Object?>(
        'getPendingStateEvents',
      );
      if (rows == null) return const [];
      return rows
          .whereType<Map<Object?, Object?>>()
          .map(NativeStateEvent.fromMap)
          .where((event) => event.eventId.isNotEmpty)
          .toList(growable: false);
    } on PlatformException catch (error) {
      debugPrint('getPendingStateEvents failed: ${error.message}');
      return const [];
    } on MissingPluginException {
      return const [];
    }
  }

  Future<void> acknowledgeStateEvents(List<String> eventIds) async {
    if (!_isAndroid || eventIds.isEmpty) return;
    await _invokeChecked('acknowledgeStateEvents', {'ids': eventIds});
  }

  /// Evaluates offer text with the production Kotlin policies. The result is
  /// SIMULATED: nothing is tapped and no ride app is touched.
  Future<Map<String, Object?>?> evaluateOfferText({
    required String text,
    required RidePlatform platform,
    bool ocr = true,
  }) async {
    if (!_isAndroid) return null;
    try {
      return await _channel.invokeMapMethod<String, Object?>(
        'evaluateOfferText',
        {'text': text, 'platform': platform.name, 'ocr': ocr},
      );
    } on PlatformException catch (error) {
      debugPrint('evaluateOfferText failed: ${error.message}');
      return null;
    }
  }

  Future<void> _invokeChecked(String method, [Object? arguments]) async {
    try {
      await _channel.invokeMethod<Object?>(method, arguments);
    } on PlatformException catch (error) {
      throw NativeBridgeException(method, error.message);
    }
  }

  Future<void> _invoke(String method, [Object? arguments]) async {
    try {
      await _channel.invokeMethod<Object?>(method, arguments);
    } on PlatformException catch (error) {
      debugPrint('$method failed: ${error.message}');
    } on MissingPluginException {
      debugPrint('$method unavailable on this platform');
    }
  }
}

/// One ride app's own limits as stored natively (null = global setting).
class PlatformRuleState {
  const PlatformRuleState({
    required this.platform,
    required this.label,
    required this.effectiveMinimumFarePaise,
    required this.effectiveMaxPickupDistanceKm,
    this.minimumFarePaise,
    this.maxPickupDistanceKm,
  });

  factory PlatformRuleState.fromMap(Map<Object?, Object?> map) =>
      PlatformRuleState(
        platform: map['platform'] as String? ?? '',
        label: map['label'] as String? ?? '',
        minimumFarePaise: (map['minimumFarePaise'] as num?)?.toInt(),
        maxPickupDistanceKm: (map['maxPickupDistanceKm'] as num?)?.toDouble(),
        effectiveMinimumFarePaise:
            (map['effectiveMinimumFarePaise'] as num?)?.toInt() ?? 0,
        effectiveMaxPickupDistanceKm:
            (map['effectiveMaxPickupDistanceKm'] as num?)?.toDouble() ?? 0,
      );

  final String platform;
  final String label;
  final int? minimumFarePaise;
  final double? maxPickupDistanceKm;
  final int effectiveMinimumFarePaise;
  final double effectiveMaxPickupDistanceKm;

  bool get hasOwnRule =>
      minimumFarePaise != null || maxPickupDistanceKm != null;
}
