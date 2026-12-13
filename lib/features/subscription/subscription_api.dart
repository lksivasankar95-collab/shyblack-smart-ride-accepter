import 'package:cloud_functions/cloud_functions.dart';
import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'subscription_models.dart';

/// The ShyBlack subscription backend (Firebase Cloud Functions). Every
/// decision — payment verification, entitlement, sessions — is made there.
abstract class SubscriptionApi {
  Future<String> startSession();
  Future<void> endSession(String sessionId);
  Future<SubscriptionStatus> getStatus(String sessionId);
  Future<EntitlementResult> getEntitlement(String sessionId);
  Future<CheckoutOrder> createOrder(
    String sessionId, {
    bool allowWhileAutopayPending = false,
  });
  Future<CheckoutOrder> createMandateOrder(String sessionId);
  Future<VerifyResult> verifyPayment(
    String sessionId, {
    required String orderId,
    required String paymentId,
    required String signature,
  });

  /// Returns whether an AutoPay debit was already submitted (and may still
  /// complete).
  Future<bool> cancelMandate(String sessionId);
}

/// Used when Firebase is unavailable (and in widget tests). Fails closed.
class UnavailableSubscriptionApi implements SubscriptionApi {
  const UnavailableSubscriptionApi();

  Never _fail() => throw const SubscriptionFailure(
    'unavailable',
    kVerificationUnavailableMessage,
  );

  @override
  Future<String> startSession() async => _fail();
  @override
  Future<void> endSession(String sessionId) async {}
  @override
  Future<SubscriptionStatus> getStatus(String sessionId) async => _fail();
  @override
  Future<EntitlementResult> getEntitlement(String sessionId) async =>
      const EntitlementResult(
        entitled: false,
        token: null,
        reason: 'unavailable',
      );
  @override
  Future<CheckoutOrder> createOrder(
    String sessionId, {
    bool allowWhileAutopayPending = false,
  }) async => _fail();
  @override
  Future<CheckoutOrder> createMandateOrder(String sessionId) async => _fail();
  @override
  Future<VerifyResult> verifyPayment(
    String sessionId, {
    required String orderId,
    required String paymentId,
    required String signature,
  }) async => _fail();
  @override
  Future<bool> cancelMandate(String sessionId) async => _fail();
}

class FirebaseSubscriptionApi implements SubscriptionApi {
  FirebaseSubscriptionApi({FirebaseFunctions? functions})
    : _functions =
          functions ?? FirebaseFunctions.instanceFor(region: 'asia-south1');

  final FirebaseFunctions _functions;

  Future<Map<String, Object?>> _call(
    String name, [
    Map<String, Object?> data = const {},
  ]) async {
    try {
      final result = await _functions
          .httpsCallable(
            name,
            options: HttpsCallableOptions(timeout: const Duration(seconds: 30)),
          )
          .call<Object?>(data);
      return asStringMap(result.data);
    } on FirebaseFunctionsException catch (e) {
      // The backend sends a short snake_case machine code as the message.
      // Anything else (e.g. functions not deployed, no network) is a
      // transport error: use the gRPC-style code instead.
      final m = e.message;
      final code = m != null && RegExp(r'^[a-z_]+$').hasMatch(m) ? m : e.code;
      debugPrint('ShyBlackSubscription: $name failed (${e.code})');
      throw SubscriptionFailure(code, subscriptionErrorMessage(code));
    }
  }

  @override
  Future<String> startSession() async {
    final r = await _call('startSession');
    final id = r['sessionId'];
    if (id is! String || id.isEmpty) {
      throw const SubscriptionFailure(
        'no_session',
        'Could not start a session.',
      );
    }
    return id;
  }

  @override
  Future<void> endSession(String sessionId) =>
      _call('endSession', {'sessionId': sessionId});

  @override
  Future<SubscriptionStatus> getStatus(String sessionId) async =>
      SubscriptionStatus.fromMap(
        await _call('getSubscriptionStatus', {'sessionId': sessionId}),
      );

  @override
  Future<EntitlementResult> getEntitlement(String sessionId) async =>
      EntitlementResult.fromMap(
        await _call('getEntitlement', {'sessionId': sessionId}),
      );

  @override
  Future<CheckoutOrder> createOrder(
    String sessionId, {
    bool allowWhileAutopayPending = false,
  }) async => CheckoutOrder.fromMap(
    await _call('createOrder', {
      'sessionId': sessionId,
      'allowWhileAutopayPending': allowWhileAutopayPending,
    }),
  );

  @override
  Future<CheckoutOrder> createMandateOrder(String sessionId) async =>
      CheckoutOrder.fromMap(
        await _call('createMandateOrder', {'sessionId': sessionId}),
      );

  @override
  Future<VerifyResult> verifyPayment(
    String sessionId, {
    required String orderId,
    required String paymentId,
    required String signature,
  }) async => VerifyResult.fromMap(
    await _call('verifyPayment', {
      'sessionId': sessionId,
      'orderId': orderId,
      'paymentId': paymentId,
      'signature': signature,
    }),
  );

  @override
  Future<bool> cancelMandate(String sessionId) async {
    final r = await _call('cancelMandate', {'sessionId': sessionId});
    return r['debitInProgress'] == true;
  }
}

/// Overridden in `main()` once Firebase starts.
final subscriptionApiProvider = Provider<SubscriptionApi>(
  (ref) => const UnavailableSubscriptionApi(),
);
