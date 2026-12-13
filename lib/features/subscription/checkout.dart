import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:razorpay_flutter/razorpay_flutter.dart';

import 'subscription_models.dart';

sealed class CheckoutResult {
  const CheckoutResult();
}

/// Razorpay Checkout reported success. This is NOT proof of payment: the
/// backend verifies the signature and fetches the payment from Razorpay.
class CheckoutSucceeded extends CheckoutResult {
  const CheckoutSucceeded({
    required this.orderId,
    required this.paymentId,
    required this.signature,
  });

  final String orderId;
  final String paymentId;
  final String signature;
}

class CheckoutCancelled extends CheckoutResult {
  const CheckoutCancelled();
}

class CheckoutFailed extends CheckoutResult {
  const CheckoutFailed(this.message);
  final String message;
}

abstract class CheckoutLauncher {
  Future<CheckoutResult> open(
    CheckoutOrder order, {
    required String description,
    String? email,
  });
}

/// Razorpay Standard Checkout (Android SDK via razorpay_flutter).
class RazorpayCheckoutLauncher implements CheckoutLauncher {
  @override
  Future<CheckoutResult> open(
    CheckoutOrder order, {
    required String description,
    String? email,
  }) {
    final razorpay = Razorpay();
    final done = Completer<CheckoutResult>();
    void finish(CheckoutResult r) {
      if (!done.isCompleted) done.complete(r);
      razorpay.clear();
    }

    razorpay.on(Razorpay.EVENT_PAYMENT_SUCCESS, (PaymentSuccessResponse r) {
      final paymentId = r.paymentId;
      final signature = r.signature;
      if (paymentId == null || signature == null) {
        finish(const CheckoutFailed('Payment response was incomplete.'));
        return;
      }
      finish(
        CheckoutSucceeded(
          orderId: r.orderId ?? order.orderId,
          paymentId: paymentId,
          signature: signature,
        ),
      );
    });
    razorpay.on(Razorpay.EVENT_PAYMENT_ERROR, (PaymentFailureResponse r) {
      if (r.code == Razorpay.PAYMENT_CANCELLED) {
        finish(const CheckoutCancelled());
      } else {
        debugPrint('ShyBlackCheckout: payment error code ${r.code}');
        finish(CheckoutFailed(r.message ?? 'Payment failed.'));
      }
    });
    razorpay.on(Razorpay.EVENT_EXTERNAL_WALLET, (ExternalWalletResponse r) {
      finish(const CheckoutFailed('External wallets are not supported.'));
    });

    razorpay.open({
      'key': order.keyId,
      'order_id': order.orderId,
      'amount': order.amountPaise,
      'currency': order.currency,
      'name': 'ShyBlack',
      'description': description,
      if (email != null) 'prefill': {'email': email},
      // UPI AutoPay mandate: recurring checkout for this customer.
      if (order.isMandate) 'customer_id': order.customerId,
      if (order.isMandate) 'recurring': '1',
      'theme': {'color': '#3BFF8F'},
    });
    return done.future;
  }
}

final checkoutLauncherProvider = Provider<CheckoutLauncher>(
  (ref) => RazorpayCheckoutLauncher(),
);
