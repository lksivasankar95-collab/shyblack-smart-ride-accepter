import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// One saved tap point.
class TapPoint {
  const TapPoint(this.x, this.y);
  final int x;
  final int y;
}

List<TapPoint> _pointsOf(Object? raw) {
  int? asInt(Object? value) => value is num ? value.toInt() : null;
  return <TapPoint>[
    if (raw is List)
      for (final p in raw)
        if (p is Map && asInt(p['x']) != null && asInt(p['y']) != null)
          TapPoint(asInt(p['x'])!, asInt(p['y'])!),
  ];
}

/// One platform's own clicker (owner request 2026-12-17): its points tap only
/// over that platform's offer card. [unlimited] taps until the offer is gone;
/// otherwise at most [count] taps per offer.
class ClickerPlatform {
  const ClickerPlatform({
    required this.platform,
    required this.label,
    this.supported = true,
    this.enabled = true,
    this.unlimited = true,
    this.count = 3,
    this.points = const [],
  });

  factory ClickerPlatform.fromMap(Map<dynamic, dynamic> map) => ClickerPlatform(
    platform: map['platform'] as String? ?? '',
    label: map['label'] as String? ?? '',
    supported: map['supported'] == true,
    enabled: map['enabled'] == true,
    unlimited: map['unlimited'] != false,
    count: (map['count'] as num?)?.toInt() ?? 3,
    points: _pointsOf(map['points']),
  );

  /// Wire name, e.g. "uber".
  final String platform;
  final String label;

  /// False for capture-only platforms (Porter): never tapped.
  final bool supported;
  final bool enabled;
  final bool unlimited;
  final int count;
  final List<TapPoint> points;

  String get summary {
    if (!supported) return 'Capture only, not yet';
    final pts = points.length == 1 ? '1 point' : '${points.length} points';
    final taps = unlimited ? 'Unlimited taps' : '$count taps per offer';
    return '${enabled ? 'On' : 'Off'} · $pts · $taps';
  }
}

/// Multi-clicker state from MethodChannel "com.shyblack.ride/multiclicker".
class MultiClickerState {
  const MultiClickerState({
    required this.available,
    this.enabled = false,
    this.points = const [],
    this.maxPoints = 10,
    this.intervalMs = 1000,
    this.minIntervalMs = 0,
    this.maxIntervalMs = 10000,
    this.serviceRunning = false,
    this.positioning = false,
    this.displayWidth,
    this.displayHeight,
    this.status,
    this.statusText,
    this.taps = 0,
    this.complianceAuthorized = false,
    this.premium = false,
    this.showUi = true,
    this.platforms = const [],
    this.minCount = 1,
    this.maxCount = 100,
  });

  factory MultiClickerState.fromMap(Map<dynamic, dynamic> map) {
    int? asInt(Object? value) => value is num ? value.toInt() : null;
    final rawPoints = map['points'];
    final points = <TapPoint>[
      if (rawPoints is List)
        for (final p in rawPoints)
          if (p is Map && asInt(p['x']) != null && asInt(p['y']) != null)
            TapPoint(asInt(p['x'])!, asInt(p['y'])!),
    ];
    return MultiClickerState(
      available: true,
      enabled: map['enabled'] == true,
      points: points,
      maxPoints: asInt(map['maxPoints']) ?? 10,
      intervalMs: asInt(map['intervalMs']) ?? 1000,
      minIntervalMs: asInt(map['minIntervalMs']) ?? 0,
      maxIntervalMs: asInt(map['maxIntervalMs']) ?? 10000,
      serviceRunning: map['serviceRunning'] == true,
      positioning: map['positioning'] == true,
      displayWidth: asInt(map['displayWidth']),
      displayHeight: asInt(map['displayHeight']),
      status: map['status'] as String?,
      statusText: map['statusText'] as String?,
      taps: asInt(map['taps']) ?? 0,
      complianceAuthorized: map['complianceAuthorized'] == true,
      premium: map['premium'] == true,
      showUi: map['showUi'] != false,
      platforms: [
        if (map['platforms'] is List)
          for (final p in map['platforms'] as List)
            if (p is Map) ClickerPlatform.fromMap(p),
      ],
      minCount: asInt(map['minCount']) ?? 1,
      maxCount: asInt(map['maxCount']) ?? 100,
    );
  }

  static const unavailable = MultiClickerState(available: false);

  final bool available;
  final bool enabled;
  final List<TapPoint> points;
  final int maxPoints;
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

  /// Verified paid subscription; Multi-clicker is Premium only.
  final bool premium;

  /// Show the rings and the per-tap flash on screen. Cosmetic: when false
  /// nothing is drawn and the taps work exactly the same.
  final bool showUi;

  /// One entry per platform, in order (Rapido, Uber, Ola, Porter).
  final List<ClickerPlatform> platforms;
  final int minCount;
  final int maxCount;

  ClickerPlatform? platform(String wire) {
    for (final p in platforms) {
      if (p.platform == wire) return p;
    }
    return null;
  }

  bool get full => points.length >= maxPoints;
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

  Future<MultiClickerResult> setShowUi(bool show) =>
      _write('setShowUi', {'show': show});

  Future<MultiClickerResult> setInterval(int intervalMs) =>
      _write('setInterval', {'intervalMs': intervalMs});

  Future<MultiClickerResult> setPlatformEnabled(String platform, bool on) =>
      _write('setPlatformEnabled', {'platform': platform, 'enabled': on});

  /// [count] is used only when [unlimited] is false.
  Future<MultiClickerResult> setPlatformMode(
    String platform, {
    required bool unlimited,
    int? count,
  }) => _write('setPlatformMode', {
    'platform': platform,
    'unlimited': unlimited,
    'count': ?count,
  });

  Future<MultiClickerResult> addPoint(String platform, int x, int y) =>
      _write('addPoint', {'platform': platform, 'x': x, 'y': y});

  Future<MultiClickerResult> updatePoint(
    String platform,
    int index,
    int x,
    int y,
  ) => _write('updatePoint', {
    'platform': platform,
    'index': index,
    'x': x,
    'y': y,
  });

  Future<MultiClickerResult> removePoint(String platform, int index) =>
      _write('removePoint', {'platform': platform, 'index': index});

  Future<MultiClickerResult> clearPoints(String platform) =>
      _write('clearPoints', {'platform': platform});

  /// Shows the draggable marker for point [index], or a new point when null.
  /// Returns an error message, or null when the marker is on screen.
  Future<String?> startPositioning(String platform, {int? index}) async {
    try {
      final shown = await _channel.invokeMethod<bool>('startPositioning', {
        'platform': platform,
        'index': ?index,
      });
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
