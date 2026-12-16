import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Multi-clicker state from MethodChannel "com.shyblack.ride/multiclicker".
class MultiClickerState {
  const MultiClickerState({
    required this.available,
    this.enabled = false,
    this.x,
    this.y,
    this.intervalMs = 1000,
    this.minIntervalMs = 300,
    this.maxIntervalMs = 10000,
    this.serviceRunning = false,
    this.positioning = false,
    this.displayWidth,
    this.displayHeight,
    this.status,
    this.statusText,
    this.taps = 0,
    this.complianceAuthorized = false,
  });

  factory MultiClickerState.fromMap(Map<dynamic, dynamic> map) {
    int? asInt(Object? value) => value is num ? value.toInt() : null;
    return MultiClickerState(
      available: true,
      enabled: map['enabled'] == true,
      x: asInt(map['x']),
      y: asInt(map['y']),
      intervalMs: asInt(map['intervalMs']) ?? 1000,
      minIntervalMs: asInt(map['minIntervalMs']) ?? 300,
      maxIntervalMs: asInt(map['maxIntervalMs']) ?? 10000,
      serviceRunning: map['serviceRunning'] == true,
      positioning: map['positioning'] == true,
      displayWidth: asInt(map['displayWidth']),
      displayHeight: asInt(map['displayHeight']),
      status: map['status'] as String?,
      statusText: map['statusText'] as String?,
      taps: asInt(map['taps']) ?? 0,
      complianceAuthorized: map['complianceAuthorized'] == true,
    );
  }

  static const unavailable = MultiClickerState(available: false);

  final bool available;
  final bool enabled;
  final int? x;
  final int? y;
  final int intervalMs;
  final int minIntervalMs;
  final int maxIntervalMs;
  final bool serviceRunning;
  final bool positioning;
  final int? displayWidth;
  final int? displayHeight;
  final String? status;
  final String? statusText;
  final int taps;
  final bool complianceAuthorized;

  bool get hasPosition => x != null && y != null;
}

/// Result of a write: the new state, or a driver-readable error.
class MultiClickerResult {
  const MultiClickerResult(this.state, [this.error]);
  final MultiClickerState? state;
  final String? error;
}

class MultiClickerBridge {
  const MultiClickerBridge([
    this._channel = const MethodChannel('com.shyblack.ride/multiclicker'),
  ]);

  final MethodChannel _channel;

  Future<MultiClickerState> getState() async {
    try {
      final map = await _channel.invokeMapMethod<dynamic, dynamic>('getState');
      return map == null
          ? MultiClickerState.unavailable
          : MultiClickerState.fromMap(map);
    } on MissingPluginException {
      return MultiClickerState.unavailable;
    } on PlatformException {
      return MultiClickerState.unavailable;
    }
  }

  Future<MultiClickerResult> setEnabled(bool enabled) =>
      _write('setEnabled', {'enabled': enabled});

  Future<MultiClickerResult> setInterval(int intervalMs) =>
      _write('setInterval', {'intervalMs': intervalMs});

  Future<MultiClickerResult> setPosition(int x, int y) =>
      _write('setPosition', {'x': x, 'y': y});

  /// Shows the draggable crosshair over the screen. False if it could not.
  Future<String?> startPositioning() async {
    try {
      final shown = await _channel.invokeMethod<bool>('startPositioning');
      return shown == true ? null : 'Could not show the position marker';
    } on MissingPluginException {
      return 'Not available on this device';
    } on PlatformException catch (error) {
      return error.message ?? error.code;
    }
  }

  Future<MultiClickerResult> _write(
    String method,
    Map<String, Object> args,
  ) async {
    try {
      final map = await _channel.invokeMapMethod<dynamic, dynamic>(
        method,
        args,
      );
      return MultiClickerResult(
        map == null ? null : MultiClickerState.fromMap(map),
      );
    } on MissingPluginException {
      return const MultiClickerResult(null, 'Not available on this device');
    } on PlatformException catch (error) {
      return MultiClickerResult(null, error.message ?? error.code);
    }
  }
}

final multiClickerBridgeProvider = Provider<MultiClickerBridge>(
  (ref) => const MultiClickerBridge(),
);

final multiClickerStateProvider = FutureProvider.autoDispose<MultiClickerState>(
  (ref) => ref.watch(multiClickerBridgeProvider).getState(),
);
