import 'dart:async';

import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

/// The two optional Premium tap methods. Wire names match `ActionProvider` in
/// Kotlin. Accessibility is always the default and the fallback.
enum FastTapMethod {
  helper(
    'builtInHelper',
    'Fast tap helper',
    'Works like Shizuku, built into ShyBlack. Fastest. No other app needed.',
  ),
  wirelessAdb(
    'wirelessAdb',
    'Wireless ADB tap',
    'Sends each tap over Wireless debugging. Slower. After one Wi-Fi connection it works without Wi-Fi until a restart.',
  );

  const FastTapMethod(this.wire, this.title, this.subtitle);
  final String wire;
  final String title;
  final String subtitle;
}

class FastTapState {
  const FastTapState({
    this.enabled = const {},
    this.statuses = const {},
    this.active,
    this.paired = false,
    this.fixedPort = false,
    this.automatic = true,
    this.developerOptions,
    this.wirelessDebugging,
    this.usbDebugging,
    this.premium = false,
    this.supported = false,
    this.complianceAuthorized = false,
    this.available = true,
  });

  static const unavailable = FastTapState(available: false);

  factory FastTapState.fromMap(Map<dynamic, dynamic> map) {
    final methods = map['methods'] is Map ? map['methods'] as Map : const {};
    Map<dynamic, dynamic> of(FastTapMethod m) =>
        methods[m.wire] is Map ? methods[m.wire] as Map : const {};
    return FastTapState(
      enabled: {
        for (final m in FastTapMethod.values)
          if (of(m)['enabled'] == true) m,
      },
      statuses: {
        for (final m in FastTapMethod.values) m: '${of(m)['status'] ?? 'off'}',
      },
      active: FastTapMethod.values
          .where((m) => m.wire == map['active'])
          .firstOrNull,
      paired: map['paired'] == true,
      fixedPort: map['fixedPort'] == true,
      automatic: map['automatic'] != false,
      developerOptions: map['developerOptions'] as bool?,
      wirelessDebugging: map['wirelessDebugging'] as bool?,
      usbDebugging: map['usbDebugging'] as bool?,
      premium: map['premium'] == true,
      supported: map['supported'] == true,
      complianceAuthorized: map['complianceAuthorized'] == true,
    );
  }

  /// Switches that are on. Both may be on; none means accessibility only.
  final Set<FastTapMethod> enabled;
  final Map<FastTapMethod, String> statuses;

  /// The connected method the next tap would use; null means accessibility.
  final FastTapMethod? active;

  /// True once Wireless debugging has accepted ShyBlack on this phone.
  final bool paired;

  /// True when ShyBlack switched this phone's debugging to its fixed port:
  /// Fast tap then works with Wi-Fi off, until the phone restarts.
  final bool fixedPort;

  /// False when Action providers is set to manual only or accessibility only.
  final bool automatic;

  /// Null when the phone does not tell.
  final bool? developerOptions;
  final bool? wirelessDebugging;

  /// With USB debugging off, Android may stop debugging (and the fixed port)
  /// when Wi-Fi goes off.
  final bool? usbDebugging;

  /// True when the link is known to outlive Wi-Fi.
  bool get worksWithoutWifi => fixedPort && usbDebugging != false;
  final bool premium;
  final bool supported;
  final bool complianceAuthorized;
  final bool available;

  bool get canTurnOn => premium && supported && complianceAuthorized;

  bool get allReady => enabled.every((m) => statuses[m] == 'ready');

  String statusOf(FastTapMethod method) => !enabled.contains(method)
      ? 'Off'
      : switch (statuses[method]) {
          'ready' when worksWithoutWifi => 'Connected · works without Wi-Fi',
          'ready' => 'Connected',
          'connecting' => 'Connecting…',
          'pairing_failed' => 'Pairing failed',
          _ when wirelessDebugging == false =>
            'Not connected: join Wi-Fi or a hotspot once and turn on '
                'Wireless debugging',
          _ when paired =>
            'Paired, not connected: join Wi-Fi or a hotspot once with '
                'Wireless debugging on. It connects by itself',
          _ => 'Not connected',
        };

  String get activeText => automatic
      ? 'Taps now use: ${active?.title ?? 'Accessibility'}'
      : 'Fast tap is not used: choose Automatic under "How ShyBlack taps" below.';

  /// One line for the Fast tap switch on the main Settings screen.
  String get summary {
    if (!available) return 'Not available on this device';
    if (enabled.isEmpty) {
      if (!premium) return 'Premium members only';
      if (!supported) return 'Needs Android 11 or newer';
      if (!complianceAuthorized) return 'Real taps are disabled in this build';
      return 'Faster accept taps over Wireless debugging';
    }
    if (!automatic) return 'On · not used: choose Automatic in Tap method';
    if (active != null) {
      return worksWithoutWifi
          ? 'On · connected: ${active!.title} · works without Wi-Fi'
          : 'On · connected: ${active!.title}';
    }
    if (wirelessDebugging == false) {
      return 'On · Wireless debugging is off (it needs Wi-Fi). '
          'Taps use accessibility';
    }
    return 'On · not connected. Taps use accessibility. Tap to set up';
  }
}

class FastTapResult {
  const FastTapResult([this.error]);
  final String? error;
}

class FastTapBridge {
  const FastTapBridge([
    this._channel = const MethodChannel('com.shyblack.ride/fasttap'),
  ]);
  final MethodChannel _channel;

  Future<FastTapState> getState() async {
    try {
      final map = await _channel.invokeMapMethod<dynamic, dynamic>('getState');
      return map == null ? FastTapState.unavailable : FastTapState.fromMap(map);
    } on MissingPluginException {
      return FastTapState.unavailable;
    } on PlatformException {
      return FastTapState.unavailable;
    }
  }

  Future<FastTapResult> setEnabled(FastTapMethod method, bool enabled) =>
      _call('setEnabled', {'method': method.wire, 'enabled': enabled});

  Future<FastTapResult> startPairing() => _call('startPairing');

  Future<FastTapResult> openAboutPhone() => _call('openAboutPhone');

  Future<FastTapResult> openWirelessDebugging() =>
      _call('openWirelessDebugging');

  Future<FastTapResult> reconnect() => _call('reconnect');

  Future<FastTapResult> _call(String method, [Object? arguments]) async {
    try {
      await _channel.invokeMethod<Object?>(method, arguments);
      return const FastTapResult();
    } on MissingPluginException {
      return const FastTapResult('Not available on this device');
    } on PlatformException catch (error) {
      return FastTapResult(error.message ?? error.code);
    }
  }
}

final fastTapBridgeProvider = Provider<FastTapBridge>(
  (ref) => const FastTapBridge(),
);

/// Live link state for the dashboard, re-read every 15 seconds.
final fastTapLinkProvider = StreamProvider.autoDispose<FastTapState>((ref) {
  final bridge = ref.watch(fastTapBridgeProvider);
  final controller = StreamController<FastTapState>();
  Future<void> poll() async {
    final state = await bridge.getState();
    if (!controller.isClosed) controller.add(state);
  }

  unawaited(poll());
  final timer = Timer.periodic(const Duration(seconds: 15), (_) => poll());
  ref.onDispose(() {
    timer.cancel();
    controller.close();
  });
  return controller.stream;
});

/// Dashboard warning while automatic acceptance is on, or null when there is
/// nothing to say. REAL DEVICE 2026-12-25: 7 of 7 Ola taps sent by
/// accessibility were never confirmed, and nothing said Fast tap was off.
String? fastTapWarning(FastTapState? state, {required bool usesOlaOrUber}) {
  if (state == null || !state.available || !state.supported) return null;
  if (!usesOlaOrUber || !state.premium || state.active != null) return null;
  return state.enabled.isEmpty
      ? 'Fast tap is off. Ola and Uber often ignore taps without it.'
      : 'Fast tap is not connected. Ola and Uber often ignore taps without '
            'it. Join Wi-Fi once and turn on Wireless debugging.';
}

final fastTapStateProvider = FutureProvider.autoDispose<FastTapState>(
  (ref) => ref.watch(fastTapBridgeProvider).getState(),
);
