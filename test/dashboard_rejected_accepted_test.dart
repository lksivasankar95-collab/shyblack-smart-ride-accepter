import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/dashboard_stats.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';

/// 2026-12-20 driver report: rejected offers were not visible on the
/// dashboard (only a small caption under Detected, without below-minimum
/// offers), and accepted rides did not show under Accepted.
void main() {
  final day = DateTime(2026, 12, 20, 21);

  RideOffer offer(String id, Eligibility eligibility, AcceptanceState state) =>
      RideOffer(
        id: id,
        platform: RidePlatform.rapido,
        fare: 151,
        detectedAt: day,
        eligibility: eligibility,
        confidence: 0.9,
        fingerprint: 'rapido|151|$id',
        acceptanceState: state,
      );

  test('Rejected counts below-minimum and rule-failed offers together', () {
    final stats = DashboardStats.fromOffers([
      offer('low1', Eligibility.ignored, AcceptanceState.ineligible),
      offer('low2', Eligibility.ignored, AcceptanceState.ineligible),
      offer('far', Eligibility.rejected, AcceptanceState.rejected),
      offer('ok', Eligibility.eligible, AcceptanceState.acceptedConfirmed),
    ], day: day);
    expect(stats.ignored, 2);
    expect(stats.rejected, 1);
    expect(stats.declined, 3);
    expect(stats.detected, 4);
  });

  test('auto reject taps are not counted as accept taps', () {
    final stats = DashboardStats.fromOffers([
      offer('yes', Eligibility.eligible, AcceptanceState.acceptedConfirmed),
      offer('maybe', Eligibility.eligible, AcceptanceState.acceptanceUnverified),
      offer('stop', Eligibility.eligible, AcceptanceState.actionBlocked),
      offer('no1', Eligibility.ignored, AcceptanceState.acceptanceUnverified),
      offer('no2', Eligibility.ignored, AcceptanceState.acceptanceUnverified),
    ], day: day);
    expect(stats.tapSent, 2);
    expect(stats.resultUnknown, 1);
    expect(stats.actionBlocked, 1);
  });

  test(
    'a confirmed accept counts under Accepted; an unconfirmed tap under Result unknown',
    () {
      final stats = DashboardStats.fromOffers([
        offer('yes', Eligibility.eligible, AcceptanceState.acceptedConfirmed),
        offer(
          'maybe',
          Eligibility.eligible,
          AcceptanceState.acceptanceUnverified,
        ),
      ], day: day);
      expect(stats.accepted, 1);
      expect(stats.resultUnknown, 1);
      expect(stats.declined, 0);
    },
  );
}
