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

/// SB1 (2026-12-14): what the dashboard may say about the switch.
///
/// The stored setting is the driver's choice; native
/// `productionAutoAcceptEnabled` is what actually executes (an update or
/// reboot forces it OFF, M6). ON is shown only when both say ON and native
/// has been read at least once; never from stale cached data.
enum AutoAcceptDisplay { off, checking, on }

AutoAcceptDisplay autoAcceptDisplay({
  /// Stored switch; null while settings are still loading.
  required bool? storedOn,

  /// True once a native snapshot has been read in this app session.
  required bool nativeSynced,
  required bool nativeOn,
}) {
  if (storedOn != true) return AutoAcceptDisplay.off;
  if (!nativeSynced) return AutoAcceptDisplay.checking;
  return nativeOn ? AutoAcceptDisplay.on : AutoAcceptDisplay.off;
}

const autoAcceptCheckingMessage =
    'Checking automatic acceptance status with Android… Nothing is accepted '
    'automatically until this finishes.';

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
