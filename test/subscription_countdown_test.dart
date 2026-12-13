import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';

/// UNIT: the 24-hour countdown is measured on the server clock with the
/// offset taken when the status arrived, so a screen opened minutes later
/// (from a cached status) does not add that delay back.
void main() {
  Map<String, Object?> payload(DateTime serverNow, DateTime expiresAt) => {
    'entitled': true,
    'serverNow': serverNow.millisecondsSinceEpoch,
    'subscription': {
      'status': 'active',
      'activatedAt': expiresAt
          .subtract(const Duration(hours: 24))
          .millisecondsSinceEpoch,
      'expiresAt': expiresAt.millisecondsSinceEpoch,
    },
  };

  test('opened 3 minutes after the fetch: shows 3 minutes less', () {
    final now = DateTime.now();
    final s = SubscriptionStatus.fromMap(
      payload(now, now.add(const Duration(hours: 24))),
    );
    final later = DateTime.now().add(const Duration(minutes: 3));
    final left = s.timeLeft(later);
    expect(left, lessThanOrEqualTo(const Duration(hours: 23, minutes: 57)));
    expect(
      left,
      greaterThan(const Duration(hours: 23, minutes: 56, seconds: 50)),
    );
  });

  test('phone clock 10 minutes fast: server clock still wins', () {
    final phoneNow = DateTime.now();
    final serverNow = phoneNow.subtract(const Duration(minutes: 10));
    final s = SubscriptionStatus.fromMap(
      payload(serverNow, serverNow.add(const Duration(hours: 2))),
    );
    final left = s.timeLeft(DateTime.now());
    expect(
      left,
      greaterThan(const Duration(hours: 1, minutes: 59, seconds: 50)),
    );
    expect(left, lessThanOrEqualTo(const Duration(hours: 2)));
  });

  test('never negative after expiry', () {
    final now = DateTime.now();
    final s = SubscriptionStatus.fromMap(
      payload(now, now.add(const Duration(seconds: 1))),
    );
    expect(s.timeLeft(now.add(const Duration(minutes: 5))), Duration.zero);
  });
}
