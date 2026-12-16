import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// Auto reject state from MethodChannel "com.shyblack.ride/autoreject".
class AutoRejectState {
  const AutoRejectState({
    required this.available,
    this.enabled = false,
    this.premium = false,
    this.complianceAuthorized = false,
    this.rejects = 0,
    this.lastAt,
    this.lastResult,
  });

  static const unavailable = AutoRejectState(available: false);

  factory AutoRejectState.fromMap(Map<dynamic, dynamic> map) {
    int? asInt(Object? value) => value is num ? value.toInt() : null;
    return AutoRejectState(
      available: true,
      enabled: map['enabled'] == true,
      premium: map['premium'] == true,
      complianceAuthorized: map['complianceAuthorized'] == true,
      rejects: asInt(map['rejects']) ?? 0,
      lastAt: asInt(map['lastAt']),
      lastResult: map['lastResult'] as String?,
    );
  }

  final bool available;
  final bool enabled;

  /// A verified paid subscription on this device.
  final bool premium;
  final bool complianceAuthorized;
  final int rejects;
  final int? lastAt;
  final String? lastResult;

  /// Plain words for the last native result code.
  String? get lastResultText => switch (lastResult) {
    null => null,
    'no_button' => 'Left alone: no Reject button was found on the card',
    final code when code.startsWith('tapped') =>
      'Rejected the last non-eligible offer',
    final code when code.startsWith('click_refused') =>
      'The ride app did not accept the Reject tap',
    'blocked_gate' => 'Not tapped: a safety check stopped it',
    'blocked_foreground' => 'Not tapped: another ride app was in front',
    final code when code.startsWith('ambiguous_') =>
      'Left alone: more than one Reject button was on screen',
    final code => code,
  };
}

class AutoRejectResult {
  const AutoRejectResult(this.state, [this.error]);
  final AutoRejectState? state;
  final String? error;
}

class AutoRejectBridge {
  const AutoRejectBridge([
    this._channel = const MethodChannel('com.shyblack.ride/autoreject'),
  ]);

  final MethodChannel _channel;

  Future<AutoRejectState> getState() async {
    try {
      final map = await _channel.invokeMapMethod<dynamic, dynamic>('getState');
      return map == null
          ? AutoRejectState.unavailable
          : AutoRejectState.fromMap(map);
    } on MissingPluginException {
      return AutoRejectState.unavailable;
    } on PlatformException {
      return AutoRejectState.unavailable;
    }
  }

  Future<AutoRejectResult> setEnabled(bool enabled) async {
    try {
      final map = await _channel.invokeMapMethod<dynamic, dynamic>(
        'setEnabled',
        {'enabled': enabled},
      );
      return AutoRejectResult(
        map == null ? null : AutoRejectState.fromMap(map),
      );
    } on MissingPluginException {
      return const AutoRejectResult(null, 'Not available on this device');
    } on PlatformException catch (error) {
      return AutoRejectResult(null, error.message ?? error.code);
    }
  }
}

final autoRejectBridgeProvider = Provider<AutoRejectBridge>(
  (ref) => const AutoRejectBridge(),
);

final autoRejectStateProvider = FutureProvider.autoDispose<AutoRejectState>(
  (ref) => ref.watch(autoRejectBridgeProvider).getState(),
);
