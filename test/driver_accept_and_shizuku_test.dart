import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/dashboard_stats.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/domain/repositories/ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/history_action.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// 2026-12-19 (UNIT): driver-accept confirmation (Uber/Ola manual
/// acceptance), actor attribution.
void main() {
  setUpAll(sqfliteFfiInit);

  RideOffer offer(
    String id,
    AcceptanceState state, {
    RidePlatform platform = RidePlatform.ola,
    OutcomeEvidence evidence = OutcomeEvidence.empty,
  }) => RideOffer(
    id: id,
    platform: platform,
    fare: 120,
    detectedAt: DateTime(2026, 12, 19, 9),
    eligibility: Eligibility.eligible,
    confidence: 0.9,
    fingerprint: '${platform.name}|120|$id',
    acceptanceState: state,
    evidence: evidence,
  );

  group('lifecycle mirror', () {
    test(
      'driver-accepted may follow manual, blocked, simulated, unverified',
      () {
        for (final from in [
          AcceptanceState.driverActionRequired,
          AcceptanceState.actionBlocked,
          AcceptanceState.actionSimulated,
          AcceptanceState.actionExecuted,
          AcceptanceState.acceptanceUnverified,
        ]) {
          expect(
            from.canAdvanceTo(AcceptanceState.driverAcceptedConfirmed),
            isTrue,
            reason: '$from',
          );
        }
      },
    );

    test('never over a final ShyBlack result, and is itself final', () {
      expect(
        AcceptanceState.acceptedConfirmed.canAdvanceTo(
          AcceptanceState.driverAcceptedConfirmed,
        ),
        isFalse,
      );
      expect(
        AcceptanceState.acceptanceFailed.canAdvanceTo(
          AcceptanceState.driverAcceptedConfirmed,
        ),
        isFalse,
      );
      expect(
        AcceptanceState.driverAcceptedConfirmed.canAdvanceTo(
          AcceptanceState.acceptedConfirmed,
        ),
        isFalse,
      );
      // ShyBlack's own confirmation rule is unchanged.
      expect(
        AcceptanceState.driverActionRequired.canAdvanceTo(
          AcceptanceState.acceptedConfirmed,
        ),
        isFalse,
      );
    });

    test('wire name matches native AcceptanceLifecycle', () {
      expect(
        AcceptanceStateX.fromStorage('driverAcceptedConfirmed'),
        AcceptanceState.driverAcceptedConfirmed,
      );
    });
  });

  group('outcome and wording', () {
    test('driver-accepted is accepted, not a ShyBlack tap', () {
      final o = offer('d', AcceptanceState.driverAcceptedConfirmed);
      final outcome = OfferOutcomeX.of(o);
      expect(outcome, OfferOutcome.driverAcceptedConfirmed);
      expect(outcome.isPlatformVerified, isTrue);
      expect(outcome.tapSent, isFalse);
      expect(AcceptanceMethodText.of(o), AcceptanceMethodText.driverVerified);
      // Pin the day: the offer is dated 2026-12-19, stats count one day.
      expect(
        DashboardStats.fromOffers([
          o,
        ], day: DateTime(2026, 12, 19, 12)).accepted,
        1,
      );
    });

    test('confirmation after a ShyBlack tap on Uber/Ola is actor-ambiguous', () {
      final ambiguous = offer(
        'a',
        AcceptanceState.acceptedConfirmed,
        evidence: const OutcomeEvidence(
          verificationEvidence:
              'attempt=1 verdict=CONFIRMED actor=ambiguous_platform_ignores_a11y_input',
        ),
      );
      expect(
        AcceptanceMethodText.of(ambiguous),
        AcceptanceMethodText.verifiedActorAmbiguous,
      );
      final rapido = offer(
        'r',
        AcceptanceState.acceptedConfirmed,
        platform: RidePlatform.rapido,
        evidence: const OutcomeEvidence(
          verificationEvidence: 'verdict=CONFIRMED',
        ),
      );
      expect(
        AcceptanceMethodText.of(rapido),
        AcceptanceMethodText.automaticVerified,
      );
    });
  });

  group('after an ignored ShyBlack tap', () {
    test('a confirmation is not credited to the driver alone', () {
      final o = offer(
        'i',
        AcceptanceState.driverAcceptedConfirmed,
        evidence: const OutcomeEvidence(
          actionMethod: 'node_click',
          verificationEvidence:
              'actor=ambiguous_after_ignored_tap origin=after_ignored_tap',
        ),
      );
      expect(OfferOutcomeX.of(o), OfferOutcome.acceptedConfirmed);
      expect(
        AcceptanceMethodText.of(o),
        AcceptanceMethodText.verifiedActorAmbiguous,
      );
      expect(historyActionOf(o), HistoryAction.autoAccepted);
      final manual = offer('n', AcceptanceState.driverAcceptedConfirmed);
      expect(historyActionOf(manual), HistoryAction.none);
    });
  });

  group('local history', () {
    late Database db;
    late SqliteRideOfferRepository repo;
    setUp(() async {
      db = await AppDatabase.open(
        databasePath: inMemoryDatabasePath,
        factory: databaseFactoryFfi,
      );
      repo = SqliteRideOfferRepository(db);
    });
    tearDown(() => db.close());

    test(
      'driver acceptance after a simulated action is stored with provider driver',
      () async {
        await repo.insert(offer('m', AcceptanceState.actionSimulated));
        final result = await repo.applyNativeState(
          id: 'm',
          state: AcceptanceState.driverAcceptedConfirmed,
          detail: const OutcomeEvidence(
            outcomeStage: 'verification',
            outcomeReason: 'driver_accept_confirmed',
            verificationResult: 'CONFIRMED',
            verificationEvidence: 'actor=driver origin=manual_offer',
          ),
        );
        expect(result, NativeStateApplyResult.applied);
        final row = (await db.query(
          'offers',
          where: 'id = ?',
          whereArgs: ['m'],
        )).single;
        expect(row['acceptance_state'], 'driverAcceptedConfirmed');
        expect(row['acceptance_method'], 'driver-verified');
        expect(row['confirmation_at'], isNotNull);
        final attempt = (await db.query('action_attempts')).single;
        expect(attempt['provider'], 'driver');
        final event = (await db.query('acceptance_events')).single;
        expect(event['from_state'], 'actionSimulated');
        expect(event['to_state'], 'driverAcceptedConfirmed');
      },
    );

    test(
      'a ShyBlack-confirmed offer is never relabelled as driver-accepted',
      () async {
        await repo.insert(offer('c', AcceptanceState.acceptedConfirmed));
        expect(
          await repo.applyNativeState(
            id: 'c',
            state: AcceptanceState.driverAcceptedConfirmed,
          ),
          isNot(NativeStateApplyResult.applied),
        );
        final row = (await db.query(
          'offers',
          where: 'id = ?',
          whereArgs: ['c'],
        )).single;
        expect(row['acceptance_state'], 'acceptedConfirmed');
      },
    );
  });
}
