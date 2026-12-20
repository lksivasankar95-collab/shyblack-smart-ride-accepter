import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:sqflite/sqflite.dart';

import '../../core/dependencies.dart';

/// Capability diagnostics for the three action providers (multi-platform
/// engine, 2026-12-19). Mirrors `getActionCapabilities` in MainActivity.kt.
/// Read-only except for the provider preference.
enum CapabilityStatus {
  supported('SUPPORTED'),
  unsupported('UNSUPPORTED'),
  notAuthorized('NOT_AUTHORIZED'),
  notInstalled('NOT_INSTALLED'),
  notVerified('NOT_VERIFIED');

  const CapabilityStatus(this.wire);
  final String wire;

  /// Unknown wire values are NOT_VERIFIED: never a false "supported".
  static CapabilityStatus fromWire(Object? value) => CapabilityStatus.values
      .firstWhere((s) => s.wire == value, orElse: () => notVerified);
}

enum ActionProviderPreference {
  automatic('automatic', 'Automatic (capability-based)'),
  accessibility('accessibility', 'Accessibility gesture'),
  shizuku('shizuku', 'Shizuku'),
  privilegedInput('privilegedInput', 'Privileged input'),
  manualOnly('manualOnly', 'Manual only');

  const ActionProviderPreference(this.wire, this.label);
  final String wire;
  final String label;

  static ActionProviderPreference fromWire(Object? value) =>
      ActionProviderPreference.values.firstWhere(
        (p) => p.wire == value,
        orElse: () => automatic,
      );
}

@immutable
class ProviderCapabilityView {
  const ProviderCapabilityView(this.provider, this.status, this.reason);
  final String provider;
  final CapabilityStatus status;
  final String reason;

  String get label => switch (provider) {
    'accessibility' => 'Accessibility gesture',
    'shizuku' => 'Shizuku',
    'privilegedInput' => 'Privileged input',
    _ => provider,
  };
}

@immutable
class PlatformSupportView {
  const PlatformSupportView(this.name, this.level, this.packages, this.note);
  final String name;
  final String level;
  final List<String> packages;
  final String note;
}

@immutable
class ActionCapabilities {
  const ActionCapabilities({
    required this.androidRelease,
    required this.sdkInt,
    required this.preference,
    required this.activeProvider,
    required this.activeReason,
    required this.providers,
    required this.platforms,
    this.lastProvider,
    this.lastReason,
    this.error,
  });

  const ActionCapabilities.unavailable(this.error)
    : androidRelease = '',
      sdkInt = 0,
      preference = ActionProviderPreference.automatic,
      activeProvider = null,
      activeReason = 'unavailable',
      providers = const [],
      platforms = const [],
      lastProvider = null,
      lastReason = null;

  final String androidRelease;
  final int sdkInt;
  final ActionProviderPreference preference;
  final String? activeProvider;
  final String activeReason;
  final List<ProviderCapabilityView> providers;
  final List<PlatformSupportView> platforms;
  final String? lastProvider;
  final String? lastReason;
  final String? error;

  factory ActionCapabilities.fromMap(Map<Object?, Object?> map) {
    final last = (map['lastSelection'] as Map?) ?? const {};
    return ActionCapabilities(
      androidRelease: '${map['androidRelease'] ?? ''}',
      sdkInt: (map['sdkInt'] as num?)?.toInt() ?? 0,
      preference: ActionProviderPreference.fromWire(map['preference']),
      activeProvider: map['activeProvider'] as String?,
      activeReason: '${map['activeReason'] ?? ''}',
      providers: [
        for (final raw in (map['providers'] as List?) ?? const [])
          if (raw is Map)
            ProviderCapabilityView(
              '${raw['provider']}',
              CapabilityStatus.fromWire(raw['status']),
              '${raw['reason'] ?? ''}',
            ),
      ],
      platforms: [
        for (final raw in (map['platforms'] as List?) ?? const [])
          if (raw is Map)
            PlatformSupportView('${raw['displayName']}', '${raw['level']}', [
              for (final p in (raw['packages'] as List?) ?? const []) '$p',
            ], '${raw['note'] ?? ''}'),
      ],
      lastProvider: last['provider'] as String?,
      lastReason: last['reason'] as String?,
    );
  }
}

class ActionCapabilitiesBridge {
  const ActionCapabilitiesBridge([
    this._channel = const MethodChannel('com.shyblack.ride/control'),
  ]);
  final MethodChannel _channel;

  Future<ActionCapabilities> load() async {
    try {
      final map = await _channel.invokeMapMethod<Object?, Object?>(
        'getActionCapabilities',
      );
      if (map == null) return const ActionCapabilities.unavailable('empty');
      return ActionCapabilities.fromMap(map);
    } on PlatformException catch (e) {
      return ActionCapabilities.unavailable(e.message ?? e.code);
    } on MissingPluginException {
      return const ActionCapabilities.unavailable('not_android');
    }
  }

  Future<void> setPreference(ActionProviderPreference preference) =>
      _channel.invokeMethod<String>('setActionProviderPreference', {
        'preference': preference.wire,
      });
}

final actionCapabilitiesBridgeProvider = Provider<ActionCapabilitiesBridge>(
  (ref) => const ActionCapabilitiesBridge(),
);

/// Appends one `action_provider_diagnostics` row per provider (schema v9).
Future<void> recordProviderDiagnostics(
  DatabaseExecutor db,
  ActionCapabilities caps, {
  DateTime? at,
}) async {
  final checkedAt = (at ?? DateTime.now()).millisecondsSinceEpoch;
  for (final c in caps.providers) {
    await db.insert('action_provider_diagnostics', {
      'checked_at': checkedAt,
      'provider': c.provider,
      'status': c.status.wire,
      'reason': c.reason,
    });
  }
}

/// Where a capability check is recorded; tests override it.
final actionDiagnosticsSinkProvider =
    Provider<Future<void> Function(ActionCapabilities)>((ref) {
      return (caps) async {
        final db = await ref.read(databaseProvider.future);
        await recordProviderDiagnostics(db, caps);
      };
    });

final actionCapabilitiesProvider =
    FutureProvider.autoDispose<ActionCapabilities>((ref) async {
      final caps = await ref.read(actionCapabilitiesBridgeProvider).load();
      if (caps.error == null) {
        try {
          await ref.read(actionDiagnosticsSinkProvider)(caps);
        } catch (_) {
          // History is best effort; the live status is still shown.
        }
      }
      return caps;
    });

/// Shizuku connection state (official API, 2026-12-19). Mirrors
/// `getShizukuStatus` / `ShizukuStatusPolicy.Status.toWire` in Kotlin.
/// Connection and authorization only: [inputSupported] is always false.
@immutable
class ShizukuStatusView {
  const ShizukuStatusView({
    required this.state,
    required this.compatibility,
    required this.managerInstalled,
    required this.binderAlive,
    required this.permissionGranted,
    required this.canRequestPermission,
    required this.inputSupported,
    required this.inputReason,
    this.serverVersion,
    this.serverMode = 'unknown',
    this.error,
    this.events = const [],
  });

  const ShizukuStatusView.unavailable(String this.error)
    : state = 'UNAVAILABLE',
      compatibility = 'NOT_VERIFIED',
      managerInstalled = false,
      binderAlive = false,
      permissionGranted = false,
      canRequestPermission = false,
      inputSupported = false,
      inputReason = '',
      serverVersion = null,
      serverMode = 'unknown',
      events = const [];

  final String state;
  final String compatibility;
  final bool managerInstalled;
  final bool binderAlive;
  final bool permissionGranted;
  final bool canRequestPermission;
  final bool inputSupported;
  final String inputReason;
  final int? serverVersion;
  final String serverMode;
  final String? error;
  final List<String> events;

  bool get connected => state == 'CONNECTED';

  String get headline => switch (state) {
    'NOT_INSTALLED' => 'Shizuku is not installed',
    'NOT_RUNNING' => 'Shizuku is installed but not running',
    'UNSUPPORTED_PRE_V11' => 'Shizuku server is too old (before v11)',
    'PERMISSION_REQUIRED' => 'Shizuku is running — permission not granted yet',
    'PERMISSION_DENIED' => 'Shizuku permission was denied',
    'CONNECTED' => 'Connected to Shizuku',
    'ERROR' => 'Shizuku answered with an error',
    _ => 'Shizuku status unavailable',
  };

  factory ShizukuStatusView.fromMap(Map<Object?, Object?> map) =>
      ShizukuStatusView(
        state: '${map['state'] ?? 'ERROR'}',
        compatibility: '${map['compatibility'] ?? 'NOT_VERIFIED'}',
        managerInstalled: map['managerInstalled'] == true,
        binderAlive: map['binderAlive'] == true,
        permissionGranted: map['permissionGranted'] == true,
        canRequestPermission: map['canRequestPermission'] == true,
        // Never trust a "true" here: ShyBlack has no Shizuku input route.
        inputSupported: false,
        inputReason: '${map['inputReason'] ?? ''}',
        serverVersion: (map['serverVersion'] as num?)?.toInt(),
        serverMode: '${map['serverMode'] ?? 'unknown'}',
        error: map['error'] as String?,
        events: [for (final e in (map['events'] as List?) ?? const []) '$e'],
      );
}

class ShizukuBridge {
  const ShizukuBridge([
    this._channel = const MethodChannel('com.shyblack.ride/control'),
  ]);
  final MethodChannel _channel;

  Future<ShizukuStatusView> _call(String method) async {
    try {
      final map = await _channel.invokeMapMethod<Object?, Object?>(method);
      if (map == null) return const ShizukuStatusView.unavailable('empty');
      return ShizukuStatusView.fromMap(map);
    } on PlatformException catch (e) {
      return ShizukuStatusView.unavailable(e.message ?? e.code);
    } on MissingPluginException {
      return const ShizukuStatusView.unavailable('not_android');
    } catch (e) {
      // A status card must never break the providers screen.
      return ShizukuStatusView.unavailable(e.runtimeType.toString());
    }
  }

  Future<ShizukuStatusView> load() => _call('getShizukuStatus');

  /// Driver-initiated: shows Shizuku's own permission dialog.
  Future<ShizukuStatusView> requestPermission() =>
      _call('requestShizukuPermission');
}

final shizukuBridgeProvider = Provider<ShizukuBridge>(
  (ref) => const ShizukuBridge(),
);

final shizukuStatusProvider = FutureProvider.autoDispose<ShizukuStatusView>(
  (ref) => ref.read(shizukuBridgeProvider).load(),
);
