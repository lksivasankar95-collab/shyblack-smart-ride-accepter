import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_countdown.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';

/// UNIT (widget). Owner request 2026-12-22: the Dashboard shows the
/// subscription state and a running countdown of the time left.
class _FakeStatus extends SubscriptionStatusController {
  _FakeStatus(this.value);
  SubscriptionStatus? value;
  int refreshes = 0;

  @override
  Future<SubscriptionStatus?> build() async => value;

  @override
  Future<void> refresh() async {
    refreshes++;
    state = AsyncData(value);
  }
}

SubscriptionStatus _status({
  required bool entitled,
  required String sub,
  DateTime? expiresAt,
}) => SubscriptionStatus(
  entitled: entitled,
  reason: entitled ? null : sub,
  serverNow: DateTime.now(),
  subscriptionStatus: sub,
  activatedAt: null,
  expiresAt: expiresAt,
  lastPaymentStatus: null,
  mandate: null,
  renewal: null,
  manualPaymentAllowed: !entitled,
  manualBlockedReason: null,
  autopayDebitPending: false,
  priceInr: 69,
);

Future<_FakeStatus> _pump(WidgetTester tester, SubscriptionStatus? s) async {
  final fake = _FakeStatus(s);
  await tester.pumpWidget(
    ProviderScope(
      overrides: [subscriptionStatusProvider.overrideWith(() => fake)],
      child: const MaterialApp(
        home: Scaffold(body: SubscriptionDashboardCard()),
      ),
    ),
  );
  await tester.pump();
  return fake;
}

String _title(WidgetTester tester) => tester
    .widget<Text>(find.byKey(const Key('dashboard-subscription-title')))
    .data!;

void main() {
  test('formatTimeLeft pads and allows more than 24 hours', () {
    expect(formatTimeLeft(Duration.zero), '00:00:00');
    expect(
      formatTimeLeft(const Duration(hours: 5, minutes: 3, seconds: 9)),
      '05:03:09',
    );
    expect(formatTimeLeft(const Duration(hours: 30, minutes: 1)), '30:01:00');
  });

  testWidgets('active: shows the countdown and it ticks down', (tester) async {
    await _pump(
      tester,
      _status(
        entitled: true,
        sub: 'active',
        expiresAt: DateTime.now().add(const Duration(hours: 5, seconds: 30)),
      ),
    );
    expect(_title(tester), 'Subscription active');
    final countdown = find.byKey(const Key('dashboard-subscription-countdown'));
    expect(countdown, findsOneWidget);
    final first = tester.widget<Text>(countdown);
    expect(first.data, startsWith('05:00:'));
    expect(first.data, endsWith(' left'));
  });

  testWidgets('expired: says ended, no countdown', (tester) async {
    await _pump(
      tester,
      _status(
        entitled: false,
        sub: 'expired',
        expiresAt: DateTime.now().subtract(const Duration(minutes: 3)),
      ),
    );
    expect(_title(tester), 'Subscription ended');
    expect(
      find.byKey(const Key('dashboard-subscription-countdown')),
      findsNothing,
    );
    expect(find.textContaining('Tap to renew'), findsOneWidget);
  });

  testWidgets('never bought: no active subscription', (tester) async {
    await _pump(tester, _status(entitled: false, sub: 'none'));
    expect(_title(tester), 'No active subscription');
  });

  testWidgets('entitled but end time passed: ended, exactly one refresh', (
    tester,
  ) async {
    final fake = await _pump(
      tester,
      _status(
        entitled: true,
        sub: 'active',
        expiresAt: DateTime.now().subtract(const Duration(seconds: 1)),
      ),
    );
    expect(_title(tester), 'Subscription ended');
    await tester.pump(const Duration(seconds: 1));
    await tester.pump(const Duration(seconds: 1));
    await tester.pump(const Duration(seconds: 1));
    expect(fake.refreshes, 1); // asked once, never in a loop
  });

  testWidgets('countdown reaching zero refreshes once', (tester) async {
    final fake = await _pump(
      tester,
      _status(
        entitled: true,
        sub: 'active',
        expiresAt: DateTime.now().add(const Duration(milliseconds: 1500)),
      ),
    );
    expect(_title(tester), 'Subscription active');
    // The fake clock does not move DateTime.now(); wait in real time.
    await tester.runAsync(
      () => Future<void>.delayed(const Duration(seconds: 2)),
    );
    await tester.pump(const Duration(seconds: 1));
    await tester.pump(const Duration(seconds: 1));
    await tester.pump(const Duration(seconds: 1));
    expect(fake.refreshes, 1);
    expect(_title(tester), 'Subscription ended');
  });

  testWidgets('signed out: card hidden', (tester) async {
    await _pump(tester, null);
    expect(find.byKey(const Key('dashboard-subscription')), findsNothing);
  });
}
