import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/services/native_bridge.dart';
import 'subscription_models.dart';

/// What the native (Kotlin) entitlement gate currently allows. This is the
/// same check that runs before every acceptance tap.
@immutable
class NativeEntitlementStatus {
  const NativeEntitlementStatus({
    required this.valid,
    required this.reason,
    required this.configured,
    required this.sessionRevoked,
    this.sessionId,
    this.sessionUid,
  });

  factory NativeEntitlementStatus.fromMap(Map<String, Object?> map) =>
      NativeEntitlementStatus(
        valid: map['valid'] == true,
        reason: map['reason']?.toString() ?? 'UNKNOWN',
        configured: map['configured'] == true,
        sessionRevoked: map['sessionRevoked'] == true,
        sessionId: map['sessionId'] as String?,
        sessionUid: map['sessionUid'] as String?,
      );

  static const unavailable = NativeEntitlementStatus(
    valid: false,
    reason: 'UNAVAILABLE',
    configured: false,
    sessionRevoked: false,
  );

  final bool valid;
  final String reason;

  /// False when this build has no entitlement public key (always fails
  /// closed).
  final bool configured;
  final bool sessionRevoked;
  final String? sessionId;
  final String? sessionUid;
}

abstract class EntitlementBridge {
  Future<NativeEntitlementStatus> getStatus();
  Future<void> setSession(String sessionId, String uid);
  Future<NativeEntitlementStatus> applyResult(EntitlementResult result);
  Future<void> clear();
}

class MethodChannelEntitlementBridge implements EntitlementBridge {
  MethodChannelEntitlementBridge({MethodChannel? channel})
    : _channel = channel ?? const MethodChannel(NativeBridge.channelName);

  final MethodChannel _channel;

  bool get _isAndroid =>
      !kIsWeb && defaultTargetPlatform == TargetPlatform.android;

  @override
  Future<NativeEntitlementStatus> getStatus() async {
    if (!_isAndroid) return NativeEntitlementStatus.unavailable;
    try {
      final map = await _channel.invokeMapMethod<String, Object?>(
        'getEntitlementStatus',
      );
      return map == null
          ? NativeEntitlementStatus.unavailable
          : NativeEntitlementStatus.fromMap(map);
    } catch (_) {
      // PlatformException or MissingPluginException: fail closed.
      return NativeEntitlementStatus.unavailable;
    }
  }

  @override
  Future<void> setSession(String sessionId, String uid) async {
    if (!_isAndroid) return;
    await _channel.invokeMethod<bool>('setEntitlementSession', {
      'sessionId': sessionId,
      'uid': uid,
    });
  }

  @override
  Future<NativeEntitlementStatus> applyResult(EntitlementResult result) async {
    if (!_isAndroid) return NativeEntitlementStatus.unavailable;
    final map = await _channel.invokeMapMethod<String, Object?>(
      'applyEntitlementResult',
      {
        'entitled': result.entitled,
        'token': result.token,
        'reason': result.reason,
      },
    );
    return map == null
        ? NativeEntitlementStatus.unavailable
        : NativeEntitlementStatus.fromMap(map);
  }

  @override
  Future<void> clear() async {
    if (!_isAndroid) return;
    await _channel.invokeMethod<bool>('clearEntitlement');
  }
}

final entitlementBridgeProvider = Provider<EntitlementBridge>(
  (ref) => MethodChannelEntitlementBridge(),
);
