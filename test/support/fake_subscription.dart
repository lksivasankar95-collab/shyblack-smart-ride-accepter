import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';

/// A server subscription status for widget tests (no network).
class FakeSubscription extends SubscriptionStatusController {
  FakeSubscription(this.value);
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

SubscriptionStatus fakeStatus({required bool active}) => SubscriptionStatus(
  entitled: active,
  reason: active ? null : 'expired',
  serverNow: DateTime.now(),
  subscriptionStatus: active ? 'active' : 'expired',
  activatedAt: null,
  expiresAt: active
      ? DateTime.now().add(const Duration(hours: 8))
      : DateTime.now().subtract(const Duration(hours: 1)),
  lastPaymentStatus: null,
  mandate: null,
  renewal: null,
  manualPaymentAllowed: !active,
  manualBlockedReason: null,
  autopayDebitPending: false,
  priceInr: 69,
);

/// The server could not be reached: Premium is unknown.
class FakeSubscriptionUnavailable extends SubscriptionStatusController {
  @override
  Future<SubscriptionStatus?> build() async => throw StateError('offline');

  @override
  Future<void> refresh() async {}
}
