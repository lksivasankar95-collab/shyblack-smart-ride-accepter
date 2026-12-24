import 'package:flutter_riverpod/flutter_riverpod.dart';

import 'subscription_models.dart';

/// Whether Premium is on, from the server's subscription status (the one the
/// Dashboard card shows). The native entitlement token lives only 1 minute and
/// is renewed only while automatic acceptance is on, so it cannot tell "ended"
/// from "not renewed yet"; this can.
enum PremiumState { unknown, active, inactive }

PremiumState premiumStateOf(
  AsyncValue<SubscriptionStatus?> async,
  DateTime now,
) {
  final status = async.value;
  if (status != null) {
    return status.activeAt(now) ? PremiumState.active : PremiumState.inactive;
  }
  // Still loading or the server could not be reached: unknown.
  if (async.isLoading || async.hasError) return PremiumState.unknown;
  // Loaded and empty: signed out, so no Premium.
  return PremiumState.inactive;
}
