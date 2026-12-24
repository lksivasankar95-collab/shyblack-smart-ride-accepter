import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';

/// AR1 (2026-12-13), UNIT: History "Acceptance method" comes from native
/// evidence, never from eligibility alone. Reproduces the Rapido ₹108 row
/// (approved, refused with blocked_duplicate_action, accepted by the driver).
void main() {
  final detected = DateTime(2026, 12, 13, 18);
  final soon = detected.add(const Duration(seconds: 20));

  RideOffer offer({
    AcceptanceState state = AcceptanceState.driverActionRequired,
    Eligibility eligibility = Eligibility.eligible,
    DriverConfirmation driver = DriverConfirmation.pending,
    AcceptanceResult result = AcceptanceResult.notAttempted,
    OutcomeEvidence evidence = OutcomeEvidence.empty,
    String? method,
  }) => RideOffer(
    id: 'o',
    platform: RidePlatform.rapido,
    fare: 108,
    farePaise: 10800,
    confidence: 0.7,
    minimumFarePaise: 7500,
    detectedAt: detected,
    eligibility: eligibility,
    acceptanceState: state,
    driverConfirmation: driver,
    acceptanceResult: result,
    evidence: evidence,
    acceptanceMethod: method,
  );

  String methodOf(RideOffer o) => AcceptanceMethodText.of(o, now: soon);

  group('11. manual acceptance', () {
    test('the reported ₹108 row: refused tap + driver accepted = manual', () {
      final row = offer(
        state: AcceptanceState.acceptanceFailed,
        driver: DriverConfirmation.confirmed,
        result: AcceptanceResult.driverConfirmed,
        evidence: const OutcomeEvidence(
          pickupDistanceKm: 1.8,
          decisionCode: 'approved',
          autoDecision: true,
          outcomeStage: 'dispatch_blocked',
          outcomeReason: 'blocked_duplicate_action',
        ),
      );
      expect(methodOf(row), AcceptanceMethodText.manualReported);
      expect(OfferOutcomeX.of(row, now: soon), OfferOutcome.actionBlocked);
      expect(OfferOutcomeX.of(row, now: soon).tapSent, isFalse);
      // The reason is explained, not shown as a raw code.
      expect(
        OutcomeReasonText.describe('blocked_duplicate_action'),
        isNot('blocked_duplicate_action'),
      );
      expect(
        OutcomeReasonText.describe('blocked_duplicate_action'),
        contains('already had a tap attempt'),
      );
    });

    test(
      'the new native state for a refusal (actionBlocked) reads the same',
      () {
        final row = offer(
          state: AcceptanceState.actionBlocked,
          driver: DriverConfirmation.confirmed,
          evidence: const OutcomeEvidence(
            outcomeStage: 'dispatch_blocked',
            outcomeReason: 'blocked_duplicate_action',
          ),
        );
        expect(row.acceptanceState.label, 'Action blocked');
        expect(methodOf(row), AcceptanceMethodText.manualReported);
      },
    );

    test('driver report on a plain eligible offer is manual', () {
      expect(
        methodOf(
          offer(
            state: AcceptanceState.acceptanceUnverified,
            driver: DriverConfirmation.confirmed,
            method: 'driver-reported',
          ),
        ),
        AcceptanceMethodText.manualReported,
      );
    });

    test('eligible, nothing tapped, no report: notification only', () {
      expect(methodOf(offer()), AcceptanceMethodText.noTap);
      expect(
        methodOf(
          offer(
            eligibility: Eligibility.ignored,
            state: AcceptanceState.rejected,
          ),
        ),
        AcceptanceMethodText.none,
      );
    });
  });

  group('12. automatic acceptance', () {
    test('verified automatic tap is automatic, never manual', () {
      final row = offer(
        state: AcceptanceState.acceptedConfirmed,
        method: 'native-verified',
        evidence: const OutcomeEvidence(
          actionMethod: 'node',
          outcomeStage: 'verification',
          verificationResult: 'CONFIRMED',
        ),
      );
      expect(methodOf(row), AcceptanceMethodText.automaticVerified);
    });

    test('delivered but unverified tap is not counted as accepted', () {
      final row = offer(
        state: AcceptanceState.actionExecuted,
        evidence: const OutcomeEvidence(actionMethod: 'gesture'),
      );
      expect(methodOf(row), AcceptanceMethodText.automaticUnverified);
      expect(OfferOutcomeX.of(row, now: soon).isPlatformVerified, isFalse);
    });

    test('an approved decision alone is not a tap', () {
      final row = offer(
        state: AcceptanceState.acceptanceAuthorized,
        evidence: const OutcomeEvidence(
          decisionCode: 'approved',
          autoDecision: true,
        ),
      );
      expect(methodOf(row), AcceptanceMethodText.noTap);
    });

    test('tap sent then platform failure is "did not accept"', () {
      final row = offer(
        state: AcceptanceState.acceptanceFailed,
        evidence: const OutcomeEvidence(
          actionMethod: 'node',
          outcomeStage: 'verification',
          verificationResult: 'FAILED',
        ),
      );
      expect(methodOf(row), AcceptanceMethodText.automaticNotAccepted);
    });

    test('tap sent, unconfirmed, then driver report: both stated', () {
      final row = offer(
        state: AcceptanceState.acceptanceUnverified,
        driver: DriverConfirmation.confirmed,
        evidence: const OutcomeEvidence(
          actionMethod: 'gesture',
          outcomeStage: 'verification',
          verificationResult: 'UNVERIFIED',
        ),
      );
      expect(methodOf(row), AcceptanceMethodText.manualAfterTap);
    });
  });
}
