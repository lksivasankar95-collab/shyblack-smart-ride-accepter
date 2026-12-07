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
  });

  final MonitoringStatus status;
  final double minimumFare;
  final Set<RidePlatform> enabledPlatforms;
  final bool overlayVisible;
  final bool upiProtectionActive;
  final bool secureAppActive;
}

class NativeBridge {
  NativeBridge({MethodChannel? channel})
    : _channel = channel ?? const MethodChannel(channelName);

  static const String channelName = 'com.shyblack.ride/control';
  static const EventChannel eventChannel = EventChannel(
    'com.shyblack.ride/events',
  );

  final MethodChannel _channel;

  Stream<Object?> get detectionEvents => eventChannel.receiveBroadcastStream();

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
    await _invoke('syncSettings', {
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
    await _invoke('pauseMonitoring');
  }

  Future<void> resumeMonitoring() async {
    if (!_isAndroid) return;
    await _invoke('resumeMonitoring');
  }

  Future<void> stopMonitoring() async {
    if (!_isAndroid) return;
    await _invoke('stopMonitoring');
  }

  Future<void> setUpiProtectionActive(bool active) async {
    if (!_isAndroid) return;
    await _invoke('setUpiProtectionActive', {'active': active});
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
      );
    } on PlatformException catch (error) {
      debugPrint('getMonitoringSnapshot failed: ${error.message}');
      return fallback;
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

  Future<void> acknowledgeDetections(List<String> ids) async {
    if (!_isAndroid || ids.isEmpty) return;
    await _invoke('acknowledgeDetections', {'ids': ids});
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
