import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Background reliability diagnostics for ShyBlack itself (standard Android
/// APIs; read-only). Mirrors `BackgroundReliabilityPolicy.toMap()` in
/// android/.../reliability/BackgroundReliabilityPolicy.kt.
class ExitRecord {
  const ExitRecord({
    required this.reason,
    required this.at,
    this.mainProcess = true,
    this.disruptive = false,
    this.crash = false,
  });

  final String reason;
  final int at;
  final bool mainProcess;
  final bool disruptive;
  final bool crash;
}

class BackgroundReliability {
  const BackgroundReliability({
    required this.available,
    this.batteryOptimizationIgnored = false,
    this.backgroundRestricted = false,
    this.standbyBucket,
    this.recentExits = const [],
    this.warnings = const [],
    this.errors = const [],
  });

  const BackgroundReliability.unavailable([this.errors = const []])
    : available = false,
      batteryOptimizationIgnored = false,
      backgroundRestricted = false,
      standbyBucket = null,
      recentExits = const [],
      warnings = const [];

  factory BackgroundReliability.fromMap(Map<Object?, Object?> map) =>
      BackgroundReliability(
        available: true,
        batteryOptimizationIgnored: map['batteryOptimizationIgnored'] == true,
        backgroundRestricted: map['backgroundRestricted'] == true,
        standbyBucket: map['standbyBucket'] as String?,
        recentExits: [
          for (final entry in (map['recentExits'] as List?) ?? const [])
            if (entry is Map)
              ExitRecord(
                reason: entry['reason'] as String? ?? 'unknown',
                at: (entry['at'] as num?)?.toInt() ?? 0,
                mainProcess: entry['mainProcess'] != false,
                disruptive: entry['disruptive'] == true,
                crash: entry['crash'] == true,
              ),
        ],
        warnings: [
          for (final warning in (map['warnings'] as List?) ?? const [])
            if (warning is String) warning,
        ],
        errors: [
          for (final error in (map['errors'] as List?) ?? const [])
            if (error is String) error,
        ],
      );

  final bool available;
  final bool batteryOptimizationIgnored;
  final bool backgroundRestricted;
  final String? standbyBucket;
  final List<ExitRecord> recentExits;
  final List<String> warnings;
  final List<String> errors;

  /// Exits of the main app process only (helper processes are noise).
  List<ExitRecord> get appExits =>
      recentExits.where((exit) => exit.mainProcess).toList();
}

class BackgroundReliabilityBridge {
  BackgroundReliabilityBridge({MethodChannel? channel})
    : _channel = channel ?? const MethodChannel(channelName);

  static const String channelName = 'com.shyblack.ride/reliability';

  final MethodChannel _channel;

  /// Never throws: a missing or failing native side reads as unavailable.
  Future<BackgroundReliability> getBackgroundReliability() async {
    try {
      final map = await _channel.invokeMapMethod<Object?, Object?>(
        'getBackgroundReliability',
      );
      return map == null
          ? const BackgroundReliability.unavailable()
          : BackgroundReliability.fromMap(map);
    } on MissingPluginException {
      return const BackgroundReliability.unavailable();
    } on PlatformException catch (error) {
      return BackgroundReliability.unavailable([error.message ?? error.code]);
    }
  }
}

final backgroundReliabilityBridgeProvider =
    Provider<BackgroundReliabilityBridge>(
      (ref) => BackgroundReliabilityBridge(),
    );

final backgroundReliabilityProvider =
    FutureProvider.autoDispose<BackgroundReliability>(
      (ref) => ref
          .read(backgroundReliabilityBridgeProvider)
          .getBackgroundReliability(),
    );
