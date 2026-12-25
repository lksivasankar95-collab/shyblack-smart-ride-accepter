import 'package:flutter/foundation.dart';

/// Converts platform-channel / callable maps (which may be
/// `Map<Object?, Object?>`) into `Map<String, Object?>`.
Map<String, Object?> asStringMap(Object? value) {
  if (value is Map) {
    return value.map((k, v) => MapEntry(k.toString(), v));
  }
  return const {};
}

int? _int(Object? v) => v is num ? v.toInt() : null;
String? _str(Object? v) => v is String && v.isNotEmpty ? v : null;

DateTime? _time(Object? v) {
  final ms = _int(v);
  return ms == null ? null : DateTime.fromMillisecondsSinceEpoch(ms);
}

/// Backend subscription state. Built only from the server response
/// (`getSubscriptionStatus`); the UI never decides entitlement itself.
@immutable
class SubscriptionStatus {
  const SubscriptionStatus({
    required this.entitled,
    required this.reason,
    required this.serverNow,
    this.clockOffset = Duration.zero,
    required this.subscriptionStatus,
    required this.activatedAt,
    required this.expiresAt,
    required this.lastPaymentStatus,
    required this.mandate,
    required this.renewal,
    required this.manualPaymentAllowed,
    required this.manualBlockedReason,
    required this.autopayDebitPending,
    required this.priceInr,
    this.testMode = false,
    this.autopayAvailable = false,
    this.history = const [],
    this.isAdmin = false,
    this.implementationAvailable = false,
    this.implementationPaid = false,
    this.implementationPriceInr = 100,
  });

  factory SubscriptionStatus.fromMap(Map<String, Object?> map) {
    final sub = asStringMap(map['subscription']);
    final last = asStringMap(map['lastPayment']);
    final manual = asStringMap(map['manualPayment']);
    final m = map['mandate'] == null ? null : asStringMap(map['mandate']);
    final r = map['renewal'] == null ? null : asStringMap(map['renewal']);
    final impl = asStringMap(map['implementation']);
    // Phone clock at the moment the server answered: the offset is fixed
    // here, not when a screen is later built from this (cached) status.
    final receivedAt = DateTime.now();
    final serverNow = _time(map['serverNow']) ?? receivedAt;
    return SubscriptionStatus(
      entitled: map['entitled'] == true,
      reason: _str(map['reason']),
      serverNow: serverNow,
      clockOffset: serverNow.difference(receivedAt),
      subscriptionStatus: _str(sub['status']) ?? 'none',
      activatedAt: _time(sub['activatedAt']),
      expiresAt: _time(sub['expiresAt']),
      lastPaymentStatus: _str(last['status']),
      mandate: m == null
          ? null
          : MandateInfo(
              status: _str(m['status']) ?? 'unknown',
              frequency: _str(m['frequency']) ?? 'daily',
              maxAmountPaise: _int(m['maxAmount']) ?? 0,
              statusReason: _str(m['statusReason']),
            ),
      renewal: r == null
          ? null
          : RenewalInfo(
              status: _str(r['status']) ?? 'unknown',
              cycleExpiresAt: _time(r['cycleExpiresAt']),
              earliestDebitAt: _time(r['earliestDebitAt']),
              failureReason: _str(r['failureReason']),
            ),
      manualPaymentAllowed: manual['allowed'] == true,
      manualBlockedReason: _str(manual['blockedReason']),
      autopayDebitPending: manual['autopayDebitPending'] == true,
      priceInr: _int(map['priceInr']) ?? 69,
      testMode: map['testMode'] == true,
      // Absent (older backend) or false: AutoPay set-up stays hidden.
      autopayAvailable: map['autopayAvailable'] == true,
      // Display only: every admin operation is re-checked by the server.
      isAdmin: map['role'] == 'admin_user',
      // Absent on an older backend: nothing can be paid there yet.
      implementationAvailable: impl.isNotEmpty,
      implementationPaid: impl['paid'] == true,
      implementationPriceInr: _int(impl['priceInr']) ?? 100,
      history: [
        for (final h
            in (map['history'] is List ? map['history'] as List : const []))
          PaymentHistoryItem.fromMap(asStringMap(h)),
      ],
    );
  }

  final bool entitled;

  /// Server deny reason: no_session, session_revoked, no_subscription,
  /// expired or revoked.
  final String? reason;
  final DateTime serverNow;

  /// Server clock minus phone clock, measured when the response arrived.
  final Duration clockOffset;

  /// The server says the pass is paid and its time has not run out.
  bool activeAt(DateTime now) =>
      entitled && expiresAt != null && timeLeft(now) > Duration.zero;

  /// Time left on the server clock at phone time [now]; never negative.
  Duration timeLeft(DateTime now) {
    final end = expiresAt;
    if (end == null) return Duration.zero;
    final left = end.difference(now.add(clockOffset));
    return left.isNegative ? Duration.zero : left;
  }

  /// active, expired, revoked or none.
  final String subscriptionStatus;
  final DateTime? activatedAt;
  final DateTime? expiresAt;
  final String? lastPaymentStatus;
  final MandateInfo? mandate;
  final RenewalInfo? renewal;
  final bool manualPaymentAllowed;
  final String? manualBlockedReason;
  final bool autopayDebitPending;
  final int priceInr;
  final bool testMode;

  /// Whether the server allows UPI AutoPay set-up (off in LIVE at launch).
  final bool autopayAvailable;

  /// Server-verified role is admin_user (shows the admin screen entry only;
  /// the backend enforces every admin action).
  final bool isAdmin;

  /// One-time Implementation charges (owner request 2026-12-24). Separate from
  /// the daily pass: paying them never starts or extends access.
  final bool implementationAvailable;
  final bool implementationPaid;
  final int implementationPriceInr;

  /// Recent payment attempts from the server, newest first.
  final List<PaymentHistoryItem> history;

  bool get sessionRevoked => reason == 'session_revoked';

  /// An AutoPay mandate that can still produce debits.
  bool get hasLiveMandate =>
      mandate != null &&
      (mandate!.status == 'active' ||
          mandate!.status == 'paused' ||
          mandate!.status == 'authorizing');

  bool get canSetUpAutoPay =>
      autopayAvailable &&
      !entitled &&
      (mandate == null ||
          mandate!.status == 'cancelled' ||
          mandate!.status == 'rejected' ||
          mandate!.status == 'authorizing');

  bool get canCancelAutoPay =>
      mandate != null &&
      (mandate!.status == 'active' || mandate!.status == 'paused');
}

@immutable
class MandateInfo {
  const MandateInfo({
    required this.status,
    required this.frequency,
    required this.maxAmountPaise,
    this.statusReason,
  });

  /// authorizing, active, paused, rejected, cancel_requested, cancelled.
  final String status;
  final String frequency;
  final int maxAmountPaise;
  final String? statusReason;
}

@immutable
class RenewalInfo {
  const RenewalInfo({
    required this.status,
    this.cycleExpiresAt,
    this.earliestDebitAt,
    this.failureReason,
  });

  /// creating, notification_pending, notified, debit_creating,
  /// debit_pending, captured, failed, notification_failed, error, skipped.
  final String status;
  final DateTime? cycleExpiresAt;
  final DateTime? earliestDebitAt;
  final String? failureReason;

  bool get failed =>
      status == 'failed' ||
      status == 'notification_failed' ||
      status == 'error';
}

/// Order created by the backend for Razorpay Checkout.
@immutable
class CheckoutOrder {
  const CheckoutOrder({
    required this.orderId,
    required this.amountPaise,
    required this.currency,
    required this.keyId,
    this.customerId,
  });

  factory CheckoutOrder.fromMap(Map<String, Object?> map) => CheckoutOrder(
    orderId: _str(map['orderId']) ?? '',
    amountPaise: _int(map['amount']) ?? 0,
    currency: _str(map['currency']) ?? 'INR',
    keyId: _str(map['keyId']) ?? '',
    customerId: _str(map['customerId']),
  );

  final String orderId;
  final int amountPaise;
  final String currency;

  /// Public Razorpay key id of the server's active mode. Never the key secret.
  final String keyId;

  /// Set for UPI AutoPay mandate orders.
  final String? customerId;

  bool get isMandate => customerId != null;
}

/// Server verdict on a completed checkout.
@immutable
class VerifyResult {
  const VerifyResult({required this.paymentStatus, required this.granted});

  factory VerifyResult.fromMap(Map<String, Object?> map) => VerifyResult(
    paymentStatus: _str(map['paymentStatus']) ?? 'pending',
    granted: map['granted'] == true,
  );

  /// captured, pending, failed or rejected.
  final String paymentStatus;
  final bool granted;
}

/// Server entitlement result relayed to the native gate, which verifies the
/// token signature itself before storing it.
@immutable
class EntitlementResult {
  const EntitlementResult({
    required this.entitled,
    required this.token,
    required this.reason,
  });

  factory EntitlementResult.fromMap(Map<String, Object?> map) =>
      EntitlementResult(
        entitled: map['entitled'] == true,
        token: _str(map['token']),
        reason: _str(map['reason']) ?? '',
      );

  final bool entitled;
  final String? token;
  final String reason;
}

/// A backend refusal with a message that is safe to show to the driver.
class SubscriptionFailure implements Exception {
  const SubscriptionFailure(this.code, this.message);

  final String code;
  final String message;

  @override
  String toString() => 'SubscriptionFailure($code): $message';
}

/// Driver-facing text for backend error codes.
String subscriptionErrorMessage(String code) => switch (code) {
  'role_conflict' =>
    'Your account role is being updated. Sign out and sign in again.',
  'account_disabled' => 'This account is disabled. Contact support.',
  'admin_required' => 'Only an administrator can do this.',
  'recent_sign_in_required' =>
    'For safety, sign in again before changing a role.',
  'last_admin' => 'You cannot remove the last administrator.',
  'admin_index_missing' =>
    'Admin list not initialised on the server. Contact support.',
  'user_not_found' => 'No such user.',
  'already_active' =>
    'Your 24-hour access is still active. You can pay again after it ends.',
  'autopay_debit_in_progress' =>
    'An AutoPay payment is already being processed by your bank.',
  'implementation_already_paid' =>
    'Implementation charges are already paid on this account.',
  'implementation_payment_pending' =>
    'Your bank is still confirming your Implementation charges payment. '
        'Please do not pay again.',
  'mandate_exists' => 'UPI AutoPay is already set up on this account.',
  'mandate_not_ready' =>
    'Your bank has not confirmed the AutoPay mandate yet. Try again in a minute.',
  'no_active_mandate' => 'There is no active AutoPay mandate to cancel.',
  'cancel_failed' => 'Could not reach Razorpay to cancel. Please try again.',
  'session_revoked' => 'This account was signed in on another device.',
  'no_session' => 'Your session has ended. Please sign in again.',
  'invalid_payment_signature' => 'Payment could not be verified.',
  'order_not_found' => 'Payment order not found.',
  'sign_in_required' => 'Please sign in again.',
  // Backend not reachable or not deployed (transport-level codes).
  'unavailable' ||
  'not-found' ||
  'deadline-exceeded' ||
  'network' => kVerificationUnavailableMessage,
  'internal' || 'internal_error' || 'unknown' =>
    'The subscription server could not verify your access. Automatic '
        'acceptance stays blocked. Tap Retry in a moment.',
  _ =>
    'Your subscription could not be verified. Automatic acceptance stays '
        'blocked. Tap Retry.',
};

/// Shown when the subscription server cannot be reached. Never implies a
/// paid or active state.
const kVerificationUnavailableMessage =
    'Subscription verification is unavailable right now. Automatic '
    'acceptance stays blocked until your subscription is verified. Check '
    'your connection and tap Retry.';

/// One server-reported payment attempt (no ids or payment details).
@immutable
class PaymentHistoryItem {
  const PaymentHistoryItem({
    required this.kind,
    required this.amountInr,
    required this.status,
    required this.verified,
    required this.updatedAt,
    this.periodEnd,
  });

  factory PaymentHistoryItem.fromMap(Map<String, Object?> map) =>
      PaymentHistoryItem(
        kind: _str(map['kind']) ?? 'one_time',
        amountInr: _int(map['amountInr']) ?? 0,
        status: _str(map['status']) ?? 'unknown',
        // Only the backend's own flag counts; never inferred from status text.
        verified: map['verified'] == true,
        updatedAt:
            _time(map['updatedAt']) ?? DateTime.fromMillisecondsSinceEpoch(0),
        periodEnd: _time(map['periodEnd']),
      );

  final String kind;
  final int amountInr;
  final String status;
  final bool verified;
  final DateTime updatedAt;
  final DateTime? periodEnd;

  String get kindLabel => switch (kind) {
    'mandate_auth' => 'AutoPay set-up',
    'autopay_renewal' => 'AutoPay renewal',
    'implementation' => 'Implementation charges',
    _ => 'One-time payment',
  };

  String get statusLabel => switch (status) {
    'captured' when verified && kind == 'implementation' => 'Verified · paid',
    'refunded' when kind == 'implementation' => 'Refunded',
    'disputed' when kind == 'implementation' => 'Disputed',
    'captured' when verified => 'Verified · 24 h granted',
    'captured' => 'Received · not yet verified',
    'pending' => 'Pending · not verified',
    'failed' => 'Failed',
    'refunded' => 'Refunded · access removed',
    'disputed' => 'Disputed · access removed',
    _ => status,
  };
}
