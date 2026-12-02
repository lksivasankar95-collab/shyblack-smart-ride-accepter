import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';

void main() {
  final now = DateTime(2026, 12, 1, 12);

  RideOffer offer({
    Eligibility eligibility = Eligibility.eligible,
    DateTime? detectedAt,
    DriverConfirmation confirmation = DriverConfirmation.pending,
    AcceptanceState state = AcceptanceState.driverActionRequired,
  }) {
    return RideOffer(
      id: 'offer-1',
      platform: RidePlatform.rapido,
      fare: 80,
      detectedAt: detectedAt ?? now,
      eligibility: eligibility,
      confidence: 0.93,
      driverConfirmation: confirmation,
      acceptanceState: state,
    );
  }

  group('Acceptance state machine', () {
    test('eligible offer waits for driver action', () {
      expect(
        offer().resolvedAcceptanceState(now: now),
        AcceptanceState.acceptancePending,
      );
    });

    test('eligible offer expires after the driver action window', () {
      expect(
        offer(
          detectedAt: now.subtract(const Duration(minutes: 3)),
        ).resolvedAcceptanceState(now: now),
        AcceptanceState.expired,
      );
    });

    test('ignored or rejected offers never wait for driver action', () {
      expect(
        offer(
          eligibility: Eligibility.ignored,
        ).resolvedAcceptanceState(now: now),
        AcceptanceState.rejected,
      );
      expect(
        offer(
          eligibility: Eligibility.rejected,
        ).resolvedAcceptanceState(now: now),
        AcceptanceState.rejected,
      );
    });

    test('driver confirmation is unverified, never accepted', () {
      expect(
        offer(
          confirmation: DriverConfirmation.confirmed,
          detectedAt: now.subtract(const Duration(minutes: 10)),
        ).resolvedAcceptanceState(now: now),
        AcceptanceState.acceptanceUnverified,
      );
    });

    test('driver dismissal transitions to dismissed', () {
      expect(
        offer(
          confirmation: DriverConfirmation.dismissed,
        ).resolvedAcceptanceState(now: now),
        AcceptanceState.dismissed,
      );
    });

    test('persisted expired state is preserved', () {
      expect(
        offer(state: AcceptanceState.expired).resolvedAcceptanceState(now: now),
        AcceptanceState.expired,
      );
    });
  });
}
