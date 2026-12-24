import 'dart:io';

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
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Phase 1/2 (UNIT, sqflite ffi): evidence persistence, the S1 regression
/// and schema v6.
void main() {
  late Database database;
  late SqliteRideOfferRepository repository;
  final detected = DateTime(2026, 12, 12, 10);

  setUpAll(sqfliteFfiInit);

  setUp(() async {
    database = await AppDatabase.open(
      databasePath: inMemoryDatabasePath,
      factory: databaseFactoryFfi,
    );
    repository = SqliteRideOfferRepository(database);
  });

  tearDown(() => database.close());

  RideOffer offer({
    String id = 'o1',
    AcceptanceState state = AcceptanceState.driverActionRequired,
    OutcomeEvidence evidence = OutcomeEvidence.empty,
  }) => RideOffer(
    id: id,
    platform: RidePlatform.rapido,
    fare: 50,
    detectedAt: detected,
    eligibility: Eligibility.eligible,
    confidence: 0.8,
    dedupeKey: 'k:$id',
    acceptanceState: state,
    evidence: evidence,
  );

  Future<RideOffer> load(String id) async =>
      (await repository.query()).singleWhere((o) => o.id == id);

  Future<void> advance(
    String id,
    List<(AcceptanceState, OutcomeEvidence?)> steps,
  ) async {
    for (final (state, detail) in steps) {
      expect(
        await repository.applyNativeState(id: id, state: state, detail: detail),
        NativeStateApplyResult.applied,
      );
    }
  }

  test('detection evidence is stored and read back', () async {
    await repository.insert(
      offer(
        evidence: const OutcomeEvidence(
          pickupStatus: 'DISTANCE_NOT_VISIBLE',
          decisionCode: 'pickup_unreadable',
          autoDecision: false,
          safetyResult: 'not_reached',
          dispatchResult: 'not_reached',
          interactionMode: 'auto',
        ),
      ),
    );
    final stored = await load('o1');
    expect(stored.evidence.decisionCode, 'pickup_unreadable');
    expect(stored.evidence.autoDecision, isFalse);
    expect(stored.evidence.pickupDistanceKm, isNull);
  });

  test(
    'state event detail is persisted; later events keep the method',
    () async {
      await repository.insert(
        offer(state: AcceptanceState.acceptanceAuthorized),
      );
      await advance('o1', [
        (
          AcceptanceState.actionAttempted,
          const OutcomeEvidence(
            outcomeStage: 'dispatch',
            outcomeReason: 'click_started',
            actionMethod: 'node',
          ),
        ),
        (
          AcceptanceState.actionExecuted,
          const OutcomeEvidence(
            outcomeStage: 'dispatch',
            outcomeReason: 'click_executed',
            actionMethod: 'node',
          ),
        ),
        (
          AcceptanceState.acceptedConfirmed,
          const OutcomeEvidence(
            outcomeStage: 'verification',
            outcomeReason: 'verify_confirmed',
            verificationSource: 'ocr',
            verificationResult: 'CONFIRMED',
            verificationEvidence:
                'attempt=1 executedToObservedMs=900 windows=3',
          ),
        ),
      ]);
      final stored = await load('o1');
      expect(stored.acceptanceState, AcceptanceState.acceptedConfirmed);
      expect(stored.evidence.actionMethod, 'node');
      expect(stored.evidence.outcomeStage, 'verification');
      expect(stored.evidence.verificationSource, 'ocr');
      expect(stored.acceptanceMethod, 'native-verified');
      expect(OfferOutcomeX.of(stored), OfferOutcome.acceptedConfirmed);
    },
  );

  test('blocked dispatch reason is persisted (required test 7)', () async {
    await repository.insert(offer(state: AcceptanceState.acceptanceAuthorized));
    await advance('o1', [
      (
        AcceptanceState.acceptanceFailed,
        const OutcomeEvidence(
          outcomeStage: 'dispatch_blocked',
          outcomeReason: 'failed_stale_action_node',
        ),
      ),
    ]);
    final stored = await load('o1');
    expect(stored.failureReason, 'failed_stale_action_node');
    expect(OfferOutcomeX.of(stored), OfferOutcome.actionBlocked);
  });

  test('invalid native transitions are ignored with their detail', () async {
    await repository.insert(offer(state: AcceptanceState.acceptanceAuthorized));
    expect(
      await repository.applyNativeState(
        id: 'o1',
        state: AcceptanceState.acceptedConfirmed,
        detail: const OutcomeEvidence(outcomeStage: 'verification'),
      ),
      NativeStateApplyResult.ignored,
    );
    final stored = await load('o1');
    expect(stored.acceptanceState, AcceptanceState.acceptanceAuthorized);
    expect(stored.evidence.outcomeStage, isNull);
  });

  group('S1: manual confirmation never downgrades native evidence', () {
    test('after verified acceptance (required test 3)', () async {
      await repository.insert(offer(state: AcceptanceState.actionExecuted));
      await advance('o1', [(AcceptanceState.acceptedConfirmed, null)]);
      final verifiedAt = (await load('o1')).confirmationAt;
      for (final confirmation in [
        DriverConfirmation.confirmed,
        DriverConfirmation.dismissed,
      ]) {
        await repository.updateDriverConfirmation(
          id: 'o1',
          confirmation: confirmation,
          acceptanceResult: AcceptanceResult.driverConfirmed,
          acceptanceState: AcceptanceState.acceptanceUnverified,
        );
        final stored = await load('o1');
        expect(stored.acceptanceState, AcceptanceState.acceptedConfirmed);
        expect(stored.acceptanceMethod, 'native-verified');
        expect(stored.confirmationAt, verifiedAt);
        expect(stored.driverConfirmation, confirmation);
        expect(OfferOutcomeX.of(stored), OfferOutcome.acceptedConfirmed);
      }
    });

    test('after a delivered tap, the report is stored beside it', () async {
      await repository.insert(offer(state: AcceptanceState.actionExecuted));
      await repository.updateDriverConfirmation(
        id: 'o1',
        confirmation: DriverConfirmation.confirmed,
        acceptanceResult: AcceptanceResult.driverConfirmed,
      );
      final stored = await load('o1');
      expect(stored.acceptanceState, AcceptanceState.actionExecuted);
      expect(stored.driverConfirmation, DriverConfirmation.confirmed);
      // Native verification can still confirm afterwards.
      await advance('o1', [(AcceptanceState.acceptedConfirmed, null)]);
      expect(
        (await load('o1')).acceptanceState,
        AcceptanceState.acceptedConfirmed,
      );
    });

    test('before any native action the old behaviour is kept', () async {
      await repository.insert(offer());
      await repository.updateDriverConfirmation(
        id: 'o1',
        confirmation: DriverConfirmation.confirmed,
        acceptanceResult: AcceptanceResult.driverConfirmed,
        acceptanceState: AcceptanceState.acceptedConfirmed,
      );
      final stored = await load('o1');
      expect(stored.acceptanceState, AcceptanceState.acceptanceUnverified);
      expect(stored.acceptanceMethod, 'driver-reported');
      expect(OfferOutcomeX.of(stored), OfferOutcome.driverReportedAccepted);
    });
  });

  test(
    'dashboard and history agree on stored rows (required test 4)',
    () async {
      await repository.insert(offer(id: 'a'));
      await repository.insert(
        offer(id: 'b', state: AcceptanceState.actionExecuted),
      );
      await repository.insert(
        offer(id: 'c', state: AcceptanceState.actionExecuted),
      );
      await advance('c', [(AcceptanceState.acceptedConfirmed, null)]);
      await repository.insert(offer(id: 'd'));
      await repository.updateDriverConfirmation(
        id: 'd',
        confirmation: DriverConfirmation.confirmed,
        acceptanceResult: AcceptanceResult.driverConfirmed,
      );
      final rows = await repository.query();
      final now = detected.add(const Duration(seconds: 30));
      final stats = DashboardStats.fromOffers(rows, day: detected, now: now);
      for (final outcome in OfferOutcome.values) {
        expect(
          stats.count(outcome),
          rows.where((o) => OfferOutcomeX.of(o, now: now) == outcome).length,
          reason: outcome.name,
        );
      }
      expect(stats.accepted, 1);
      expect(stats.tapSent, 2);
    },
  );

  test('schema v6 adds nullable evidence columns to old databases', () async {
    // 2026-12-12: current schema is v7 (adds notification_status); the
    // v1 -> current upgrade must still add every v6 evidence column.
    // 2026-12-19: v9 adds history tables only (offers columns unchanged).
    expect(AppDatabase.version, 9);
    final directory = await Directory.systemTemp.createTemp('shyblack-v6');
    final path = '${directory.path}/old.db';
    final old = await databaseFactoryFfi.openDatabase(
      path,
      options: OpenDatabaseOptions(
        version: 1,
        onCreate: (db, version) async {
          await db.execute(
            'CREATE TABLE settings ('
            'key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)',
          );
          await db.execute(
            'CREATE TABLE offers ('
            'id TEXT PRIMARY KEY NOT NULL, platform TEXT NOT NULL, fare REAL, '
            'detected_at INTEGER NOT NULL, eligibility TEXT NOT NULL, '
            'ocr_confidence REAL NOT NULL DEFAULT 0, '
            "fingerprint TEXT NOT NULL DEFAULT '', "
            "source TEXT NOT NULL DEFAULT 'accessibility', "
            "driver_confirmation TEXT NOT NULL DEFAULT 'pending', "
            "acceptance_result TEXT NOT NULL DEFAULT 'notAttempted')",
          );
        },
      ),
    );
    await old.close();
    final upgraded = await AppDatabase.open(
      databasePath: path,
      factory: databaseFactoryFfi,
    );
    final columns = (await upgraded.rawQuery(
      'PRAGMA table_info(offers)',
    )).map((row) => row['name'] as String).toSet();
    expect(columns, containsAll(OutcomeEvidence.columns.keys));
    expect(columns, containsAll(OutcomeEvidence.v7Columns.keys));
    expect(columns, containsAll(OutcomeEvidence.v8Columns.keys));
    final fresh = (await database.rawQuery(
      'PRAGMA table_info(offers)',
    )).map((row) => row['name'] as String).toSet();
    expect(fresh, columns);
    await upgraded.close();
    await directory.delete(recursive: true);
  });
}
