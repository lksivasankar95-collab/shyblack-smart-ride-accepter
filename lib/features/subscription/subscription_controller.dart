import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../auth/auth_providers.dart';
import '../user_guide/guide_access.dart';
import 'checkout.dart';
import 'auto_accept_state.dart';
import 'entitlement_bridge.dart';
import 'subscription_api.dart';
import 'subscription_models.dart';

/// Message shown on the login screen after a forced sign-out.
final sessionEndedMessageProvider = NotifierProvider<_Message, String?>(
  _Message.new,
);

class _Message extends Notifier<String?> {
  @override
  String? build() => null;
  void set(String? value) => state = value;
}

/// This device's server session for the signed-in account. One Google
/// account has one active device: signing in here revokes the previous
/// device's session on the server.
final deviceSessionProvider = AsyncNotifierProvider<DeviceSession, String?>(
  DeviceSession.new,
  retry: _noAutomaticRetry,
);

/// Subscription calls are not retried automatically: a failure is shown
/// at once (fail closed) and the driver retries explicitly.
Duration? _noAutomaticRetry(int retryCount, Object error) => null;

class DeviceSession extends AsyncNotifier<String?> {
  Timer? _watch;

  @override
  Future<String?> build() async {
    ref.onDispose(() => _watch?.cancel());
    final user = ref.watch(authStateProvider).value;
    if (user == null) return null;
    final bridge = ref.read(entitlementBridgeProvider);
    final api = ref.read(subscriptionApiProvider);

    final native = await bridge.getStatus();
    if (native.sessionRevoked && native.sessionUid == user.uid) {
      await _forceSignOut();
      return null;
    }
    var sessionId = native.sessionUid == user.uid ? native.sessionId : null;
    if (sessionId == null) {
      sessionId = await api.startSession();
      await bridge.setSession(sessionId, user.uid);
    }
    // Watch the native gate: its background refresher learns of a
    // revocation (login on another device) within ~30 seconds.
    _watch?.cancel();
    _watch = Timer.periodic(const Duration(seconds: 30), (_) async {
      final s = await bridge.getStatus();
      if (s.sessionRevoked) await _forceSignOut();
    });
    return sessionId;
  }

  /// Called when the server reports this session as revoked.
  Future<void> _forceSignOut() async {
    _watch?.cancel();
    ref
        .read(sessionEndedMessageProvider.notifier)
        .set(
          'You were signed out because this account was signed in on '
          'another device. One account works on one phone at a time.',
        );
    try {
      await ref.read(entitlementBridgeProvider).clear();
    } catch (e) {
      debugPrint(
        'ShyBlackSubscription: clearEntitlement failed (${e.runtimeType})',
      );
    }
    await ref.read(authRepositoryProvider).signOut();
  }

  Future<void> handleRevoked() => _forceSignOut();
}

/// Logout: end the server session (best effort), clear the native gate,
/// then sign out of Firebase/Google.
Future<void> signOutEverywhere(Ref ref) async {
  final sessionId = ref.read(deviceSessionProvider).value;
  if (sessionId != null) {
    try {
      await ref
          .read(subscriptionApiProvider)
          .endSession(sessionId)
          .timeout(const Duration(seconds: 8));
    } catch (e) {
      debugPrint('ShyBlackSubscription: endSession failed (${e.runtimeType})');
    }
  }
  try {
    await ref.read(entitlementBridgeProvider).clear();
  } catch (e) {
    // Never block logout; the native gate also rejects a token whose uid
    // no longer matches the signed-in Firebase user.
    debugPrint(
      'ShyBlackSubscription: clearEntitlement failed (${e.runtimeType})',
    );
  }
  await ref.read(authRepositoryProvider).signOut();
}

final signOutProvider = Provider<Future<void> Function()>(
  (ref) =>
      () => signOutEverywhere(ref),
);

/// Server subscription status for this device's session.
final subscriptionStatusProvider =
    AsyncNotifierProvider<SubscriptionStatusController, SubscriptionStatus?>(
      SubscriptionStatusController.new,
      retry: _noAutomaticRetry,
    );

class SubscriptionStatusController extends AsyncNotifier<SubscriptionStatus?> {
  @override
  Future<SubscriptionStatus?> build() async {
    final sessionId = await ref.watch(deviceSessionProvider.future);
    if (sessionId == null) return null;
    return _load(sessionId);
  }

  Future<SubscriptionStatus> _load(String sessionId) async {
    final api = ref.read(subscriptionApiProvider);
    final status = await api.getStatus(sessionId);
    if (status.sessionRevoked) {
      await ref.read(deviceSessionProvider.notifier).handleRevoked();
      return status;
    }
    if (status.implementationAvailable) {
      final uid = ref.read(authStateProvider).value?.uid;
      if (uid != null) {
        unawaited(
          ref
              .read(guideAccessStoreProvider)
              .remember(uid, paid: status.implementationPaid),
        );
      }
    }
    // Hand the signed token to the native gate now (it verifies it), so
    // access follows a payment without waiting for the background refresh.
    try {
      final ent = await api.getEntitlement(sessionId);
      await ref.read(entitlementBridgeProvider).applyResult(ent);
      ref.invalidate(nativeEntitlementProvider); // dashboard/settings now
    } catch (e) {
      debugPrint(
        'ShyBlackSubscription: token refresh failed (${e.runtimeType})',
      );
    }
    return status;
  }

  Future<void> refresh() async {
    final sessionId = ref.read(deviceSessionProvider).value;
    if (sessionId == null) return;
    // Keep showing the previous status while reloading.
    final next = await AsyncValue.guard(() => _load(sessionId));
    state = next;
  }
}

enum PaymentPhase {
  idle,
  creatingOrder,
  checkout,
  verifying,
  success,
  pending,
  failed,
  cancelled,
}

@immutable
class PaymentFlowState {
  const PaymentFlowState(this.phase, [this.message]);
  static const idle = PaymentFlowState(PaymentPhase.idle);

  final PaymentPhase phase;
  final String? message;

  bool get busy =>
      phase == PaymentPhase.creatingOrder ||
      phase == PaymentPhase.checkout ||
      phase == PaymentPhase.verifying;
}

final paymentFlowProvider =
    NotifierProvider<PaymentFlowController, PaymentFlowState>(
      PaymentFlowController.new,
    );

class PaymentFlowController extends Notifier<PaymentFlowState> {
  @override
  PaymentFlowState build() => PaymentFlowState.idle;

  /// One-time ₹69 payment for 24 hours.
  Future<void> payOnce({bool allowWhileAutopayPending = false}) => _run(
    (api, sid) => api.createOrder(
      sid,
      allowWhileAutopayPending: allowWhileAutopayPending,
    ),
    description: '24 hours of automatic acceptance',
  );

  /// Sets up the ₹69 daily UPI AutoPay mandate (first payment included).
  Future<void> setUpAutoPay() => _run(
    (api, sid) => api.createMandateOrder(sid),
    description: 'UPI AutoPay: ₹69 per 24-hour period',
  );

  /// One-time Implementation charges. Never changes the daily pass.
  Future<void> payImplementation() => _run(
    (api, sid) => api.createImplementationOrder(sid),
    description: 'Implementation charges (one time)',
    successMessage:
        'Implementation charges paid. Contact us on Telegram below and we '
        'will guide you.',
    pendingMessage:
        'Payment received and waiting for bank confirmation. Please do not '
        'pay again.',
  );

  Future<void> _run(
    Future<CheckoutOrder> Function(SubscriptionApi api, String sessionId)
    createOrder, {
    required String description,
    String successMessage = 'Payment verified. Access is active for 24 hours.',
    String pendingMessage =
        'Payment received and waiting for bank confirmation. Access '
        'starts automatically once Razorpay confirms it.',
  }) async {
    if (state.busy) return;
    final sessionId = ref.read(deviceSessionProvider).value;
    if (sessionId == null) {
      state = const PaymentFlowState(
        PaymentPhase.failed,
        'Your session is not ready. Please try again.',
      );
      return;
    }
    final api = ref.read(subscriptionApiProvider);
    try {
      state = const PaymentFlowState(PaymentPhase.creatingOrder);
      final order = await createOrder(api, sessionId);

      state = const PaymentFlowState(PaymentPhase.checkout);
      final email = ref.read(authStateProvider).value?.email;
      final result = await ref
          .read(checkoutLauncherProvider)
          .open(order, description: description, email: email);

      switch (result) {
        case CheckoutCancelled():
          state = const PaymentFlowState(
            PaymentPhase.cancelled,
            'Payment cancelled. You were not charged.',
          );
        case CheckoutFailed(:final message):
          state = PaymentFlowState(PaymentPhase.failed, message);
        case CheckoutSucceeded():
          state = const PaymentFlowState(PaymentPhase.verifying);
          final v = await api.verifyPayment(
            sessionId,
            orderId: result.orderId,
            paymentId: result.paymentId,
            signature: result.signature,
          );
          state = switch (v.paymentStatus) {
            'captured' when v.granted => PaymentFlowState(
              PaymentPhase.success,
              successMessage,
            ),
            'pending' => PaymentFlowState(PaymentPhase.pending, pendingMessage),
            'failed' => const PaymentFlowState(
              PaymentPhase.failed,
              'The payment failed. You were not charged.',
            ),
            _ => const PaymentFlowState(
              PaymentPhase.failed,
              'The payment could not be verified. If money was deducted, '
              'contact support with your payment details.',
            ),
          };
      }
    } on SubscriptionFailure catch (e) {
      state = PaymentFlowState(PaymentPhase.failed, e.message);
    } catch (e) {
      debugPrint('ShyBlackSubscription: payment flow error (${e.runtimeType})');
      state = const PaymentFlowState(
        PaymentPhase.failed,
        'Something went wrong. Please try again.',
      );
    }
    await ref.read(subscriptionStatusProvider.notifier).refresh();
  }

  /// Returns null on success, or a driver-facing error message.
  Future<String?> cancelAutoPay() async {
    final sessionId = ref.read(deviceSessionProvider).value;
    if (sessionId == null) return 'Your session is not ready.';
    try {
      final debitInProgress = await ref
          .read(subscriptionApiProvider)
          .cancelMandate(sessionId);
      await ref.read(subscriptionStatusProvider.notifier).refresh();
      state = PaymentFlowState(
        PaymentPhase.idle,
        debitInProgress
            ? 'AutoPay cancellation requested. A payment your bank was '
                  'already processing may still complete; it would buy '
                  'one more 24-hour period.'
            : 'AutoPay cancellation requested. No future debits will be made.',
      );
      return null;
    } on SubscriptionFailure catch (e) {
      return e.message;
    }
  }

  void reset() => state = PaymentFlowState.idle;
}
