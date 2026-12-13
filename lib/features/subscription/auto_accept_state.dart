import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'entitlement_bridge.dart';

/// Live view of the native (Kotlin) entitlement gate, the same check that
/// runs before every acceptance tap. Re-read every 15 seconds; unknown until
/// the first read (treated as not entitled).
final nativeEntitlementProvider = StreamProvider<NativeEntitlementStatus>((
  ref,
) {
  final bridge = ref.watch(entitlementBridgeProvider);
  final controller = StreamController<NativeEntitlementStatus>();
  Future<void> poll() async {
    final s = await bridge.getStatus();
    if (!controller.isClosed) controller.add(s);
  }

  unawaited(poll());
  final timer = Timer.periodic(const Duration(seconds: 15), (_) => poll());
  ref.onDispose(() {
    timer.cancel();
    controller.close();
  });
  return controller.stream;
});

/// What automatic acceptance will really do, for the dashboard and Settings.
enum AutoAcceptState { active, blockedByPlatform, blockedBySubscription }

AutoAcceptState autoAcceptState({
  required bool platformAuthorized,
  required bool entitled,
}) {
  if (!platformAuthorized) return AutoAcceptState.blockedByPlatform;
  if (!entitled) return AutoAcceptState.blockedBySubscription;
  return AutoAcceptState.active;
}

/// Dashboard banner text while the switch is ON. Never claims acceptance
/// unless every gate allows it.
String autoAcceptBannerMessage(AutoAcceptState state) => switch (state) {
  AutoAcceptState.active =>
    'Production auto accept is ON. Eligible offers will be accepted automatically.',
  AutoAcceptState.blockedByPlatform =>
    'Automatic acceptance is switched ON, but execution is BLOCKED: platform '
        'authorization required. No offer is accepted automatically.',
  AutoAcceptState.blockedBySubscription =>
    'Blocked — subscription verification required. Automatic acceptance is '
        'switched ON, but no offer is accepted automatically until an active '
        'subscription is verified on this phone.',
};
