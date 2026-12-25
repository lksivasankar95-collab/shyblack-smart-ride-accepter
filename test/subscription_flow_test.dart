import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_riverpod/misc.dart' show Override;
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/auth_providers.dart';
import 'package:shyblack_smart_ride_accepter/features/auth/auth_repository.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/checkout.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/entitlement_bridge.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_api.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_page.dart';

/// UNIT / widget tests with fakes: no Firebase, no Razorpay, no device, no
/// real payment. They check that the app follows the backend's verdicts.

const _user = AuthUser(
  uid: 'u1',
  email: 'driver@example.com',
  displayName: 'Driver',
);

class FakeAuth implements AuthRepository {
  FakeAuth(this._current);
  AuthUser? _current;
  final _c = StreamController<AuthUser?>.broadcast();
  int signOuts = 0;

  @override
  Stream<AuthUser?> authStateChanges() async* {
    yield _current;
    yield* _c.stream;
  }

  @override
  Future<AuthUser?> signInWithGoogle() async => _current;

  @override
  Future<void> signOut() async {
    signOuts++;
    _current = null;
    _c.add(null);
  }
}

class FakeBridge implements EntitlementBridge {
  NativeEntitlementStatus status = NativeEntitlementStatus.unavailable;
  final sessions = <(String, String)>[];
  final applied = <EntitlementResult>[];
  int clears = 0;

  @override
  Future<NativeEntitlementStatus> getStatus() async => status;
  @override
  Future<void> setSession(String sessionId, String uid) async =>
      sessions.add((sessionId, uid));
  @override
  Future<NativeEntitlementStatus> applyResult(EntitlementResult r) async {
    applied.add(r);
    return status;
  }

  @override
  Future<void> clear() async => clears++;
}

SubscriptionStatus statusOf({
  bool entitled = false,
  String sub = 'none',
  DateTime? expiresAt,
  String? reason,
  Map<String, Object?>? mandate,
  Map<String, Object?>? renewal,
  bool manualAllowed = true,
  bool debitPending = false,
  List<Map<String, Object?>> history = const [],
  bool testMode = true,
  bool autopayAvailable = true,
  bool? implementationPaid,
}) => SubscriptionStatus.fromMap({
  'entitled': entitled,
  'reason': reason,
  'serverNow': DateTime.now().millisecondsSinceEpoch,
  'subscription': {
    'status': sub,
    'expiresAt': expiresAt?.millisecondsSinceEpoch,
  },
  'mandate': mandate,
  'renewal': renewal,
  'manualPayment': {
    'allowed': manualAllowed,
    'autopayDebitPending': debitPending,
  },
  'priceInr': 69,
  'testMode': testMode,
  'autopayAvailable': autopayAvailable,
  'history': history,
  if (implementationPaid != null)
    'implementation': {'paid': implementationPaid, 'priceInr': 100},
});

class FakeApi implements SubscriptionApi {
  SubscriptionStatus status = statusOf();
  VerifyResult verify = const VerifyResult(
    paymentStatus: 'captured',
    granted: true,
  );
  int started = 0;
  final ended = <String>[];
  final calls = <String>[];
  bool? lastAllowPending;
  final verified = <(String, String, String)>[];

  /// Simulates the undeployed backend (Cloud Functions "not-found").
  bool down = false;

  @override
  Future<String> startSession() async {
    if (down) {
      throw SubscriptionFailure(
        'not-found',
        subscriptionErrorMessage('not-found'),
      );
    }
    return 'sid_${++started}';
  }

  @override
  Future<void> endSession(String sessionId) async => ended.add(sessionId);
  @override
  Future<SubscriptionStatus> getStatus(String sessionId) async => status;
  @override
  Future<EntitlementResult> getEntitlement(String sessionId) async =>
      EntitlementResult(
        entitled: status.entitled,
        token: status.entitled ? 'signed.token' : null,
        reason: status.reason ?? '',
      );
  @override
  Future<CheckoutOrder> createOrder(
    String sessionId, {
    bool allowWhileAutopayPending = false,
  }) async {
    calls.add('createOrder');
    lastAllowPending = allowWhileAutopayPending;
    return const CheckoutOrder(
      orderId: 'order_1',
      amountPaise: 6900,
      currency: 'INR',
      keyId: 'rzp_test_x',
    );
  }

  @override
  Future<CheckoutOrder> createImplementationOrder(String sessionId) async {
    calls.add('createImplementationOrder');
    return const CheckoutOrder(
      orderId: 'order_i',
      amountPaise: 10000,
      currency: 'INR',
      keyId: 'rzp_test_x',
    );
  }

  @override
  Future<CheckoutOrder> createMandateOrder(String sessionId) async {
    calls.add('createMandateOrder');
    return const CheckoutOrder(
      orderId: 'order_m',
      amountPaise: 6900,
      currency: 'INR',
      keyId: 'rzp_test_x',
      customerId: 'cust_1',
    );
  }

  @override
  Future<VerifyResult> verifyPayment(
    String sessionId, {
    required String orderId,
    required String paymentId,
    required String signature,
  }) async {
    verified.add((orderId, paymentId, signature));
    return verify;
  }

  @override
  Future<bool> cancelMandate(String sessionId) async {
    calls.add('cancelMandate');
    return false;
  }
}

class FakeCheckout implements CheckoutLauncher {
  CheckoutResult result = const CheckoutSucceeded(
    orderId: 'order_1',
    paymentId: 'pay_1',
    signature: 'sig_1',
  );
  final opened = <CheckoutOrder>[];

  @override
  Future<CheckoutResult> open(
    CheckoutOrder order, {
    required String description,
    String? email,
  }) async {
    opened.add(order);
    return result;
  }
}

late FakeAuth auth;
late FakeBridge bridge;
late FakeApi api;
late FakeCheckout checkout;

List<Override> overrides() => [
  authRepositoryProvider.overrideWithValue(auth),
  entitlementBridgeProvider.overrideWithValue(bridge),
  subscriptionApiProvider.overrideWithValue(api),
  checkoutLauncherProvider.overrideWithValue(checkout),
];

Future<ProviderContainer> signedIn() async {
  final c = ProviderContainer(overrides: overrides());
  addTearDown(c.dispose);
  c.listen(authStateProvider, (_, _) {});
  await c.read(authStateProvider.future);
  c.listen(subscriptionStatusProvider, (_, _) {});
  await c.read(deviceSessionProvider.future);
  await c.read(subscriptionStatusProvider.future);
  return c;
}

void main() {
  setUp(() {
    auth = FakeAuth(_user);
    bridge = FakeBridge();
    api = FakeApi();
    checkout = FakeCheckout();
  });

  group('session', () {
    test('login registers this phone as the account device', () async {
      final c = await signedIn();
      expect(c.read(deviceSessionProvider).value, 'sid_1');
      expect(bridge.sessions, [('sid_1', 'u1')]);
    });

    test('an existing session for the same account is reused', () async {
      bridge.status = const NativeEntitlementStatus(
        valid: false,
        reason: 'NO_TOKEN',
        configured: true,
        sessionRevoked: false,
        sessionId: 'sid_old',
        sessionUid: 'u1',
      );
      final c = await signedIn();
      expect(c.read(deviceSessionProvider).value, 'sid_old');
      expect(api.started, 0);
    });

    test("another account's stored session is never reused", () async {
      bridge.status = const NativeEntitlementStatus(
        valid: false,
        reason: 'NO_TOKEN',
        configured: true,
        sessionRevoked: false,
        sessionId: 'sid_other',
        sessionUid: 'someone_else',
      );
      final c = await signedIn();
      expect(c.read(deviceSessionProvider).value, 'sid_1');
    });

    test(
      'logout ends the server session, clears the native gate, signs out',
      () async {
        final c = await signedIn();
        await c.read(signOutProvider)();
        expect(api.ended, ['sid_1']);
        expect(bridge.clears, 1);
        expect(auth.signOuts, 1);
      },
    );

    test('session revoked by a login elsewhere signs this phone out', () async {
      api.status = statusOf(reason: 'session_revoked');
      final c = await signedIn();
      expect(auth.signOuts, 1);
      expect(bridge.clears, 1);
      expect(c.read(sessionEndedMessageProvider), contains('another device'));
    });
  });

  group('payments', () {
    test(
      'pay once: backend order, checkout, then server verification',
      () async {
        final c = await signedIn();
        api.status = statusOf(
          entitled: true,
          sub: 'active',
          expiresAt: DateTime.now().add(const Duration(hours: 24)),
        );
        await c.read(paymentFlowProvider.notifier).payOnce();
        expect(api.calls, ['createOrder']);
        expect(checkout.opened.single.orderId, 'order_1');
        expect(checkout.opened.single.isMandate, isFalse);
        expect(api.verified, [('order_1', 'pay_1', 'sig_1')]);
        expect(c.read(paymentFlowProvider).phase, PaymentPhase.success);
        // The signed token is handed to the native gate (which verifies it).
        expect(bridge.applied.last.token, 'signed.token');
      },
    );

    test('checkout success alone never unlocks: server says pending', () async {
      final c = await signedIn();
      api.verify = const VerifyResult(paymentStatus: 'pending', granted: false);
      await c.read(paymentFlowProvider.notifier).payOnce();
      expect(c.read(paymentFlowProvider).phase, PaymentPhase.pending);
      expect(c.read(subscriptionStatusProvider).value!.entitled, isFalse);
    });

    test('server rejects the payment: failure shown', () async {
      final c = await signedIn();
      api.verify = const VerifyResult(
        paymentStatus: 'rejected',
        granted: false,
      );
      await c.read(paymentFlowProvider.notifier).payOnce();
      expect(c.read(paymentFlowProvider).phase, PaymentPhase.failed);
    });

    test('checkout failure: no verification call, failure shown', () async {
      final c = await signedIn();
      checkout.result = const CheckoutFailed('Bank declined');
      await c.read(paymentFlowProvider.notifier).payOnce();
      expect(api.verified, isEmpty);
      final s = c.read(paymentFlowProvider);
      expect(s.phase, PaymentPhase.failed);
      expect(s.message, 'Bank declined');
    });

    test('checkout cancelled: not charged', () async {
      final c = await signedIn();
      checkout.result = const CheckoutCancelled();
      await c.read(paymentFlowProvider.notifier).payOnce();
      expect(api.verified, isEmpty);
      expect(c.read(paymentFlowProvider).phase, PaymentPhase.cancelled);
    });

    test('AutoPay set-up uses a recurring checkout for the customer', () async {
      final c = await signedIn();
      await c.read(paymentFlowProvider.notifier).setUpAutoPay();
      expect(api.calls, ['createMandateOrder']);
      expect(checkout.opened.single.isMandate, isTrue);
      expect(checkout.opened.single.customerId, 'cust_1');
    });
  });

  group('subscription screen', () {
    Future<void> pumpPage(WidgetTester tester) async {
      await tester.pumpWidget(
        ProviderScope(
          overrides: overrides(),
          child: const MaterialApp(home: SubscriptionPage()),
        ),
      );
      for (var i = 0; i < 10; i++) {
        await tester.pump(const Duration(milliseconds: 50));
      }
    }

    testWidgets(
      'backend unavailable: unverified, no success, no payment buttons',
      (tester) async {
        api.down = true;
        await pumpPage(tester);
        expect(find.byKey(const Key('subscription_error')), findsOneWidget);
        expect(find.text(kVerificationUnavailableMessage), findsOneWidget);
        expect(find.textContaining('Something went wrong'), findsNothing);
        expect(find.text('Account'), findsOneWidget); // no duplicate header
        expect(find.text('Active'), findsNothing);
        expect(find.byKey(const Key('pay_once')), findsNothing);
        expect(find.byKey(const Key('setup_autopay')), findsNothing);
        // No success wording anywhere.
        for (final claim in [
          'Payment verified',
          'Subscription active',
          'Access active',
        ]) {
          expect(find.textContaining(claim), findsNothing);
        }
        expect(bridge.sessions, isEmpty);
        expect(checkout.opened, isEmpty);
      },
    );

    testWidgets('payment history: verified, failed and unverified are distinct', (
      tester,
    ) async {
      final t = DateTime.now().millisecondsSinceEpoch;
      api.status = statusOf(
        entitled: true,
        sub: 'active',
        manualAllowed: false,
        expiresAt: DateTime.now().add(const Duration(hours: 20)),
        history: [
          {
            'kind': 'one_time',
            'amountInr': 69,
            'status': 'captured',
            'verified': true,
            'updatedAt': t,
          },
          {
            'kind': 'mandate_auth',
            'amountInr': 69,
            'status': 'failed',
            'verified': false,
            'updatedAt': t - 1000,
          },
          {
            'kind': 'one_time',
            'amountInr': 69,
            'status': 'captured',
            'verified': false,
            'updatedAt': t - 2000,
          },
        ],
      );
      await pumpPage(tester);
      final history = find.byKey(const Key('payment_history'));
      await tester.scrollUntilVisible(history, 200);
      expect(
        find.descendant(
          of: history,
          matching: find.textContaining('Verified · 24 h granted'),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(of: history, matching: find.textContaining('Failed')),
        findsOneWidget,
      );
      // A captured status without the server's verified flag is never shown as verified.
      expect(
        find.descendant(
          of: history,
          matching: find.textContaining('not yet verified'),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: history,
          matching: find.textContaining('AutoPay set-up · ₹69'),
        ),
        findsOneWidget,
      );
    });

    testWidgets('no payments: empty history, nothing claimed', (tester) async {
      await pumpPage(tester);
      final empty = find.byKey(const Key('payment_history_empty'));
      await tester.scrollUntilVisible(empty, 200);
      expect(empty, findsOneWidget);
    });

    testWidgets('active: countdown, expiry, manual payment blocked', (
      tester,
    ) async {
      api.status = statusOf(
        entitled: true,
        sub: 'active',
        manualAllowed: false,
        expiresAt: DateTime.now().add(const Duration(hours: 5)),
      );
      await pumpPage(tester);
      expect(find.text('Active'), findsOneWidget);
      expect(find.byKey(const Key('subscription_countdown')), findsOneWidget);
      expect(find.byKey(const Key('test_mode_banner')), findsOneWidget);
      final pay = tester.widget<FilledButton>(
        find.byKey(const Key('pay_once')),
      );
      expect(pay.onPressed, isNull);
    });

    testWidgets(
      'expired: shown as expired, manual payment and AutoPay offered',
      (tester) async {
        api.status = statusOf(
          sub: 'expired',
          reason: 'expired',
          expiresAt: DateTime.now().subtract(const Duration(minutes: 3)),
        );
        await pumpPage(tester);
        expect(find.text('Expired'), findsOneWidget);
        expect(find.byKey(const Key('subscription_countdown')), findsNothing);
        final pay = tester.widget<FilledButton>(
          find.byKey(const Key('pay_once')),
        );
        expect(pay.onPressed, isNotNull);
        expect(find.byKey(const Key('setup_autopay')), findsOneWidget);
      },
    );

    testWidgets(
      'LIVE launch: AutoPay hidden, no test banner, pay once still offered',
      (tester) async {
        api.status = statusOf(
          sub: 'expired',
          reason: 'expired',
          expiresAt: DateTime.now().subtract(const Duration(minutes: 3)),
          testMode: false,
          autopayAvailable: false,
        );
        await pumpPage(tester);
        expect(find.byKey(const Key('autopay_card')), findsNothing);
        expect(find.byKey(const Key('setup_autopay')), findsNothing);
        expect(find.text('UPI AutoPay'), findsNothing);
        expect(find.byKey(const Key('test_mode_banner')), findsNothing);
        final pay = tester.widget<FilledButton>(
          find.byKey(const Key('pay_once')),
        );
        expect(pay.onPressed, isNotNull);
      },
    );

    testWidgets(
      'AutoPay off but a mandate exists: card shown so it can be cancelled',
      (tester) async {
        api.status = statusOf(
          sub: 'expired',
          reason: 'expired',
          autopayAvailable: false,
          mandate: {
            'status': 'active',
            'frequency': 'daily',
            'maxAmount': 6900,
          },
        );
        await pumpPage(tester);
        expect(find.byKey(const Key('cancel_autopay')), findsOneWidget);
        expect(find.byKey(const Key('setup_autopay')), findsNothing);
      },
    );

    test(
      'missing autopayAvailable (older backend) keeps AutoPay set-up off',
      () {
        final s = SubscriptionStatus.fromMap({
          'entitled': false,
          'serverNow': DateTime.now().millisecondsSinceEpoch,
          'subscription': {'status': 'none'},
          'manualPayment': {'allowed': true},
        });
        expect(s.autopayAvailable, isFalse);
        expect(s.canSetUpAutoPay, isFalse);
      },
    );

    testWidgets('failed renewal explains it and offers manual payment', (
      tester,
    ) async {
      api.status = statusOf(
        sub: 'expired',
        reason: 'expired',
        mandate: {'status': 'active', 'frequency': 'daily', 'maxAmount': 6900},
        renewal: {'status': 'failed', 'failureReason': 'Insufficient balance'},
      );
      await pumpPage(tester);
      expect(
        find.textContaining('Renewal failed: Insufficient balance'),
        findsOneWidget,
      );
      expect(find.byKey(const Key('cancel_autopay')), findsOneWidget);
    });

    testWidgets('next expected renewal is shown', (tester) async {
      api.status = statusOf(
        entitled: true,
        sub: 'active',
        manualAllowed: false,
        expiresAt: DateTime.now().add(const Duration(hours: 20)),
        mandate: {'status': 'active', 'frequency': 'daily', 'maxAmount': 6900},
        renewal: {
          'status': 'notified',
          'earliestDebitAt': DateTime.now()
              .add(const Duration(hours: 20))
              .millisecondsSinceEpoch,
        },
      );
      await pumpPage(tester);
      expect(
        find.textContaining('Next renewal: debit not before'),
        findsOneWidget,
      );
    });

    testWidgets(
      'cancel AutoPay asks for confirmation and explains the effect',
      (tester) async {
        api.status = statusOf(
          entitled: true,
          sub: 'active',
          manualAllowed: false,
          expiresAt: DateTime.now().add(const Duration(hours: 20)),
          mandate: {
            'status': 'active',
            'frequency': 'daily',
            'maxAmount': 6900,
          },
        );
        await pumpPage(tester);
        await tester.ensureVisible(find.byKey(const Key('cancel_autopay')));
        await tester.tap(find.byKey(const Key('cancel_autopay')));
        await tester.pump(const Duration(milliseconds: 300));
        expect(
          find.textContaining('stops all future AutoPay debits'),
          findsOneWidget,
        );
        await tester.tap(find.byKey(const Key('confirm_cancel_autopay')));
        for (var i = 0; i < 5; i++) {
          await tester.pump(const Duration(milliseconds: 50));
        }
        expect(api.calls, contains('cancelMandate'));
      },
    );

    testWidgets('manual payment during a pending AutoPay debit needs consent', (
      tester,
    ) async {
      api.status = statusOf(
        sub: 'expired',
        reason: 'expired',
        debitPending: true,
      );
      await pumpPage(tester);
      // Invoke the button directly (it sits below the 800x600 test viewport).
      tester
          .widget<FilledButton>(find.byKey(const Key('pay_once')))
          .onPressed!();
      await tester.pump(const Duration(milliseconds: 300));
      expect(find.text('AutoPay payment in progress'), findsOneWidget);
      await tester.tap(find.byKey(const Key('confirm_pay_anyway')));
      for (var i = 0; i < 5; i++) {
        await tester.pump(const Duration(milliseconds: 50));
      }
      expect(api.lastAllowPending, isTrue);
    });
  });

  group('implementation charges', () {
    Future<void> pump(WidgetTester tester) async {
      tester.view.physicalSize = const Size(1080, 5000);
      tester.view.devicePixelRatio = 2;
      addTearDown(tester.view.reset);
      await tester.pumpWidget(
        ProviderScope(
          overrides: overrides(),
          child: const MaterialApp(home: SubscriptionPage()),
        ),
      );
      await tester.pumpAndSettle();
    }

    testWidgets('unpaid: own ₹100 item beside the daily payment; paying it '
        'shows the Telegram contact', (tester) async {
      api.status = statusOf(implementationPaid: false);
      await pump(tester);
      expect(find.text('Implementation charges'), findsOneWidget);
      expect(find.text('Pay ₹69 once'), findsOneWidget);
      expect(find.text('Pay ₹100 once'), findsOneWidget);
      expect(find.byKey(const Key('implementation_telegram')), findsNothing);

      api.status = statusOf(implementationPaid: true);
      await tester.tap(find.byKey(const Key('pay_implementation')));
      await tester.pumpAndSettle();
      expect(api.calls, ['createImplementationOrder']);
      expect(checkout.opened.single.amountPaise, 10000);
      expect(find.byKey(const Key('pay_implementation')), findsNothing);
      expect(find.byKey(const Key('implementation_paid')), findsOneWidget);
      expect(find.byKey(const Key('implementation_telegram')), findsOneWidget);
      expect(find.textContaining('Contact this'), findsOneWidget);
      expect(find.textContaining('Access is active'), findsNothing);
      // The daily payment is untouched.
      expect(find.text('Pay ₹69 once'), findsOneWidget);
    });

    testWidgets('a server without it shows nothing to pay', (tester) async {
      api.status = statusOf();
      await pump(tester);
      expect(find.text('Implementation charges'), findsNothing);
    });

    test('history names it and never says 24 hours were granted', () {
      final h = PaymentHistoryItem.fromMap(const {
        'kind': 'implementation',
        'amountInr': 100,
        'status': 'captured',
        'verified': true,
      });
      expect(h.kindLabel, 'Implementation charges');
      expect(h.statusLabel, 'Verified · paid');
    });
  });
}
