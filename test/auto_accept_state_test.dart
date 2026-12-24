import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/auto_accept_state.dart';

/// UNIT: the dashboard never claims automatic acceptance unless every gate
/// (platform authorization AND a verified subscription) allows it.
void main() {
  test('ON with platform authorization and a verified subscription', () {
    final s = autoAcceptState(platformAuthorized: true, entitled: true);
    expect(s, AutoAcceptState.active);
    expect(
      autoAcceptBannerMessage(s),
      contains('will be accepted automatically'),
    );
  });

  test('no verified subscription: BLOCKED, never claims acceptance', () {
    final s = autoAcceptState(platformAuthorized: true, entitled: false);
    expect(s, AutoAcceptState.blockedBySubscription);
    final m = autoAcceptBannerMessage(s);
    expect(m, startsWith('Blocked — subscription verification required'));
    expect(m, isNot(contains('will be accepted automatically')));
  });

  test('platform authorization missing wins over subscription', () {
    for (final entitled in [true, false]) {
      final s = autoAcceptState(platformAuthorized: false, entitled: entitled);
      expect(s, AutoAcceptState.blockedByPlatform);
      expect(
        autoAcceptBannerMessage(s),
        contains('platform authorization required'),
      );
    }
  });
}
