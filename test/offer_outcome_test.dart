import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/dashboard_stats.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';

/// Phase 1 (UNIT): the canonical outcome model.
void main() {
  final detected = DateTime(2026, 12, 12, 10);
  final soon = detected.add(const Duration(seconds: 20));
  final late = detected.add(const Duration(minutes: 5));

  RideOffer offer({
    AcceptanceState state = AcceptanceState.driverActionRequired,
    Eligibility eligibility = Eligibility.eligible,
    DriverConfirmation driver = DriverConfirmation.pending,
    OutcomeEvidence evidence = OutcomeEvidence.empty,
    String? method,
    double? fare = 50,
  }) => RideOffer(
    id: 'o',
    platform: RidePlatform.rapido,
    fare: fare,
    detectedAt: detected,
    eligibility: eligibility,
    acceptanceState: state,
    driverConfirmation: driver,
    evidence: evidence,
    acceptanceMethod: method,
  );

  OfferOutcome of(RideOffer o, [DateTime? now]) =>
      OfferOutcomeX.of(o, now: now ?? soon);

  group('mission states', () {
    test('eligible means fare checks passed, not a tap', () {
      final outcome = of(offer());
      expect(outcome, OfferOutcome.eligible);
      expect(outcome.tapSent, isFalse);
      expect(outcome.label, contains('no tap'));
    });

    test('ineligible, expired, detected, parsed', () {
      expect(
        of(
          offer(
            state: AcceptanceState.rejected,
            eligibility: Eligibility.ignored,
          ),
        ),
        OfferOutcome.ineligible,
      );
      expect(of(offer(), late), OfferOutcome.offerExpired);
      expect(
        of(offer(state: AcceptanceState.expired)),
        OfferOutcome.offerExpired,
      );
      expect(
        of(offer(state: AcceptanceState.offerDetected, fare: null)),
        OfferOutcome.detected,
      );
      expect(
        of(offer(state: AcceptanceState.fareExtracted)),
        OfferOutcome.parsed,
      );
    });

    test('blocked actions (required test 7)', () {
      expect(
        of(offer(state: AcceptanceState.actionBlocked)),
        OfferOutcome.actionBlocked,
      );
      final blocked = offer(
        state: AcceptanceState.acceptanceFailed,
        evidence: const OutcomeEvidence(
          outcomeStage: 'dispatch_blocked',
          outcomeReason: 'failed_phone_call_active',
        ),
      );
      expect(of(blocked), OfferOutcome.actionBlocked);
      expect(of(blocked).tapSent, isFalse);
      expect(
        OutcomeReasonText.describe('failed_phone_call_active'),
        contains('call'),
      );
      expect(
        OutcomeReasonText.describe(
          'failed_foreground_platform_conflict:com.ubercab.driver',
        ),
        contains('another ride app'),
      );
    });

    test('tap dispatched but unverified (required test 8)', () {
      final attempted = offer(state: AcceptanceState.actionAttempted);
      expect(of(attempted), OfferOutcome.actionDispatched);
      final executed = offer(state: AcceptanceState.actionExecuted);
      expect(of(executed), OfferOutcome.platformResponsePending);
      expect(of(executed, late), OfferOutcome.verificationUnknown);
      for (final o in [attempted, executed]) {
        for (final now in [soon, late]) {
          expect(of(o, now), isNot(OfferOutcome.acceptedConfirmed));
          expect(of(o, now).tapSent, isTrue);
        }
      }
      final unverified = offer(
        state: AcceptanceState.acceptanceUnverified,
        evidence: const OutcomeEvidence(
          outcomeStage: 'verification',
          verificationResult: 'UNVERIFIED',
        ),
      );
      expect(of(unverified), OfferOutcome.verificationUnknown);
    });

    test('verification success and failure (required test 9)', () {
      final confirmed = offer(state: AcceptanceState.acceptedConfirmed);
      expect(of(confirmed), OfferOutcome.acceptedConfirmed);
      expect(of(confirmed).isPlatformVerified, isTrue);
      final failed = offer(
        state: AcceptanceState.acceptanceFailed,
        evidence: const OutcomeEvidence(
          outcomeStage: 'verification',
          verificationResult: 'FAILED',
        ),
      );
      expect(of(failed), OfferOutcome.notAccepted);
      final clickRefused = offer(
        state: AcceptanceState.acceptanceFailed,
        evidence: const OutcomeEvidence(
          outcomeStage: 'dispatch',
          outcomeReason: 'failed_click_returned_false',
        ),
      );
      expect(of(clickRefused), OfferOutcome.actionFailed);
      // Legacy row, no stage: still not accepted; no reason is invented.
      expect(
        of(offer(state: AcceptanceState.acceptanceFailed)),
        OfferOutcome.notAccepted,
      );
    });
  });

  group('extras', () {
    test('authorized, simulated, duplicate', () {
      expect(
        of(offer(state: AcceptanceState.acceptanceAuthorized)),
        OfferOutcome.actionAuthorized,
      );
      expect(
        of(offer(state: AcceptanceState.acceptanceAuthorized), late),
        OfferOutcome.offerExpired,
      );
      expect(
        of(offer(state: AcceptanceState.actionSimulated)),
        OfferOutcome.actionSimulated,
      );
      expect(
        of(offer(state: AcceptanceState.actionSimulated)).tapSent,
        isFalse,
      );
      expect(
        of(offer(state: AcceptanceState.duplicate)),
        OfferOutcome.duplicate,
      );
    });

    test('driver reports stay separate from native evidence', () {
      final reported = offer(
        state: AcceptanceState.acceptanceUnverified,
        driver: DriverConfirmation.confirmed,
        method: 'driver-reported',
      );
      expect(of(reported), OfferOutcome.driverReportedAccepted);
      expect(of(reported).isPlatformVerified, isFalse);
      expect(of(reported).tapSent, isFalse);
      expect(
        of(
          offer(
            state: AcceptanceState.dismissed,
            driver: DriverConfirmation.dismissed,
          ),
        ),
        OfferOutcome.driverDismissed,
      );
      // A driver report never outranks native verification.
      final verified = offer(
        state: AcceptanceState.acceptedConfirmed,
        driver: DriverConfirmation.confirmed,
      );
      expect(of(verified), OfferOutcome.acceptedConfirmed);
    });
  });

  test('every native state maps to exactly one outcome (no crash)', () {
    for (final state in AcceptanceState.values) {
      for (final eligibility in Eligibility.values) {
        for (final now in [soon, late]) {
          of(offer(state: state, eligibility: eligibility), now);
        }
      }
    }
  });

  test('labels are distinct and truthful', () {
    final labels = OfferOutcome.values.map((o) => o.label).toList();
    expect(labels.toSet().length, labels.length);
    for (final label in labels) {
      expect(label, isNot(contains('Awaiting driver')));
      expect(label, isNot(contains('Action pending')));
      expect(label.toLowerCase(), isNot(contains('uber')));
    }
    // Only platform-verified outcomes may read as "confirmed": ShyBlack's
    // verified tap, or (2026-12-19) the driver's own platform-confirmed accept.
    for (final outcome in OfferOutcome.values) {
      if (!outcome.isPlatformVerified) {
        expect(outcome.label, isNot(contains('confirmed')));
      }
    }
    expect(OfferOutcome.values.where((o) => o.isPlatformVerified).toSet(), {
      OfferOutcome.acceptedConfirmed,
      OfferOutcome.driverAcceptedConfirmed,
    });
    expect(OfferOutcome.actionDispatched.code, 'ACTION_DISPATCHED');
    expect(
      OfferOutcome.platformResponsePending.code,
      'PLATFORM_RESPONSE_PENDING',
    );
  });

  test(
    'driver confirmation pending no longer reads "Awaiting driver" (U1)',
    () {
      expect(DriverConfirmation.pending.label, isNot('Awaiting driver'));
    },
  );

  test('unknown reason codes are shown verbatim, never guessed', () {
    expect(OutcomeReasonText.describe('brand_new_code'), 'brand_new_code');
    expect(OutcomeReasonText.describe(null), isNull);
  });

  test(
    'dashboard and history count from the same outcome (required test 4)',
    () {
      final offers = [
        offer(),
        offer(state: AcceptanceState.actionExecuted),
        offer(state: AcceptanceState.acceptedConfirmed),
        offer(state: AcceptanceState.actionBlocked),
        offer(
          state: AcceptanceState.acceptanceUnverified,
          driver: DriverConfirmation.confirmed,
          method: 'driver-reported',
        ),
        offer(
          state: AcceptanceState.rejected,
          eligibility: Eligibility.ignored,
        ),
      ];
      final stats = DashboardStats.fromOffers(offers, day: detected, now: soon);
      final history = offers.map((o) => of(o)).toList();
      expect(stats.detected, offers.length);
      expect(
        stats.byOutcome.values.fold<int>(0, (a, b) => a + b),
        offers.length,
      );
      for (final outcome in OfferOutcome.values) {
        expect(stats.count(outcome), history.where((h) => h == outcome).length);
      }
      expect(stats.accepted, 1);
      expect(stats.tapSent, history.where((h) => h.tapSent).length);
      expect(stats.tapSent, 2);
      expect(stats.eligible, 5);
    },
  );

  test('L7: no UI text claims verification by a platform', () {
    final hits = <String>[];
    for (final file in Directory('lib').listSync(recursive: true)) {
      if (file is! File || !file.path.endsWith('.dart')) continue;
      final text = file.readAsStringSync();
      if (RegExp(r'Verified by (Uber|Rapido|Ola)').hasMatch(text)) {
        hits.add(file.path);
      }
    }
    expect(hits, isEmpty);
  });
}
