import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/domain/repositories/ride_offer_repository.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Fix 1 (UNIT, sqflite ffi, 2026-12-14): an offer row that reaches Flutter
/// after its native state changed keeps the detail of the events it missed.
///
/// Reproduces the 14 Dec History rows: ₹83 (no reason at all) and the
/// FAILED rows shown as "No automatic tap".
void main() {
  late Database database;
  late SqliteRideOfferRepository repository;
  final detected = DateTime(2026, 12, 14, 7, 5);
  final tapAt = detected.add(const Duration(milliseconds: 170));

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
    String id = 'r1',
    AcceptanceState state = AcceptanceState.driverActionRequired,
  }) => RideOffer(
    id: id,
    platform: RidePlatform.rapido,
    fare: 83,
    detectedAt: detected,
    eligibility: Eligibility.eligible,
    confidence: 0.9,
    dedupeKey: 'k:$id',
    acceptanceState: state,
  );

  Future<NativeStateApplyResult> apply(
    AcceptanceState state, [
    OutcomeEvidence? detail,
    String id = 'r1',
  ]) => repository.applyNativeState(
    id: id,
    state: state,
    detail: detail,
    eventAt: tapAt.millisecondsSinceEpoch,
  );

  Future<RideOffer> load([String id = 'r1']) async =>
      (await repository.query()).singleWhere((o) => o.id == id);

  const executed = OutcomeEvidence(
    actionMethod: 'node',
    outcomeStage: 'dispatch',
    outcomeReason: 'click_executed',
  );
  const verifyFailed = OutcomeEvidence(
    outcomeStage: 'verification',
    outcomeReason: 'verify_failed',
    verificationSource: 'a11y',
    verificationResult: 'FAILED',
  );

  test(
    'tap method and time survive when the row arrives already executed',
    () async {
      await repository.insert(offer(state: AcceptanceState.actionExecuted));
      expect(
        await apply(AcceptanceState.actionExecuted, executed),
        NativeStateApplyResult.detailMerged,
      );
      final stored = await load();
      expect(stored.acceptanceState, AcceptanceState.actionExecuted);
      expect(stored.evidence.actionMethod, 'node');
      expect(stored.acceptanceAttemptedAt, tapAt);
    },
  );

  test('tap method survives a later verification failure', () async {
    // Row first seen after the tap (the common case), then FAILED.
    await repository.insert(offer(state: AcceptanceState.actionExecuted));
    await apply(AcceptanceState.actionExecuted, executed);
    expect(
      await apply(AcceptanceState.acceptanceFailed, verifyFailed),
      NativeStateApplyResult.applied,
    );
    final stored = await load();
    expect(stored.evidence.actionMethod, 'node');
    expect(stored.failureReason, 'verify_failed');
    // A tap that was sent and then failed is never shown as "no tap".
    expect(
      AcceptanceMethodText.of(stored),
      AcceptanceMethodText.automaticNotAccepted,
    );
  });

  test(
    'row that arrives terminal keeps every earlier step (₹83 case)',
    () async {
      await repository.insert(offer(state: AcceptanceState.acceptanceFailed));
      expect(
        await apply(AcceptanceState.actionExecuted, executed),
        NativeStateApplyResult.detailMerged,
      );
      expect(
        await apply(AcceptanceState.acceptanceFailed, verifyFailed),
        NativeStateApplyResult.detailMerged,
      );
      final stored = await load();
      expect(stored.acceptanceState, AcceptanceState.acceptanceFailed);
      expect(stored.evidence.actionMethod, 'node');
      expect(stored.acceptanceAttemptedAt, tapAt);
      expect(stored.evidence.outcomeStage, 'verification');
      expect(stored.evidence.verificationResult, 'FAILED');
      expect(stored.failureReason, 'verify_failed');
      expect(
        OutcomeReasonText.describe(stored.evidence.outcomeReason),
        isNotNull,
      );
      // Dispatched, then verification failed: represented as a failed tap,
      // never as accepted.
      expect(OfferOutcomeX.of(stored).isPlatformVerified, isFalse);
    },
  );

  test(
    'blocked offer that arrives terminal keeps the exact block reason',
    () async {
      await repository.insert(offer(state: AcceptanceState.acceptanceFailed));
      expect(
        await apply(
          AcceptanceState.acceptanceFailed,
          const OutcomeEvidence(
            outcomeStage: 'dispatch_blocked',
            outcomeReason: 'failed_stale_action_node',
          ),
        ),
        NativeStateApplyResult.detailMerged,
      );
      final stored = await load();
      expect(stored.failureReason, 'failed_stale_action_node');
      expect(stored.evidence.outcomeStage, 'dispatch_blocked');
      expect(OfferOutcomeX.of(stored), OfferOutcome.actionBlocked);
      expect(stored.evidence.actionMethod, isNull);
    },
  );

  test(
    'an earlier event never overwrites detail the row already has',
    () async {
      await repository.insert(
        offer(state: AcceptanceState.acceptanceAuthorized),
      );
      await apply(AcceptanceState.actionExecuted, executed);
      await apply(AcceptanceState.acceptanceFailed, verifyFailed);
      // Redelivered dispatch event with a different method and stage.
      expect(
        await apply(
          AcceptanceState.actionExecuted,
          const OutcomeEvidence(
            actionMethod: 'gesture',
            outcomeStage: 'dispatch',
            outcomeReason: 'click_executed',
          ),
        ),
        NativeStateApplyResult.ignored,
      );
      final stored = await load();
      expect(stored.evidence.actionMethod, 'node');
      expect(stored.evidence.outcomeStage, 'verification');
      expect(stored.failureReason, 'verify_failed');
    },
  );

  test('replays are idempotent and create no duplicate rows', () async {
    await repository.insert(offer(state: AcceptanceState.acceptanceFailed));
    expect(
      await repository.insertIfNew(
        offer(state: AcceptanceState.acceptanceFailed),
      ),
      isFalse,
    );
    expect(
      await apply(AcceptanceState.acceptanceFailed, verifyFailed),
      NativeStateApplyResult.detailMerged,
    );
    expect(
      await apply(AcceptanceState.acceptanceFailed, verifyFailed),
      NativeStateApplyResult.ignored,
    );
    expect(await repository.query(), hasLength(1));
  });

  test(
    'events ahead of the row and dismissed rows are still refused',
    () async {
      await repository.insert(
        offer(state: AcceptanceState.acceptanceAuthorized),
      );
      expect(
        await apply(
          AcceptanceState.acceptedConfirmed,
          const OutcomeEvidence(
            outcomeStage: 'verification',
            verificationResult: 'CONFIRMED',
          ),
        ),
        NativeStateApplyResult.ignored,
      );
      expect((await load()).evidence.outcomeStage, isNull);

      await repository.insert(
        offer(id: 'd1', state: AcceptanceState.dismissed),
      );
      expect(
        await apply(AcceptanceState.actionExecuted, executed, 'd1'),
        NativeStateApplyResult.ignored,
      );
      expect((await load('d1')).evidence.actionMethod, isNull);
    },
  );

  test('a merge never marks an offer accepted', () async {
    await repository.insert(offer(state: AcceptanceState.acceptanceFailed));
    await apply(
      AcceptanceState.acceptanceUnverified,
      const OutcomeEvidence(
        outcomeStage: 'verification',
        verificationResult: 'UNVERIFIED',
      ),
    );
    final stored = await load();
    expect(stored.acceptanceState, AcceptanceState.acceptanceFailed);
    expect(stored.acceptanceMethod, isNot('native-verified'));
    expect(OfferOutcomeX.of(stored).isPlatformVerified, isFalse);
  });

  test(
    'failed row with no evidence says "not recorded", never "no tap"',
    () async {
      // Rows written before Fix 1 (e.g. the real ₹83 row) stay readable.
      await repository.insert(offer(state: AcceptanceState.acceptanceFailed));
      final stored = await load();
      expect(AcceptanceMethodText.evidenceMissingFor(stored), isTrue);
      expect(AcceptanceMethodText.of(stored), AcceptanceMethodText.notRecorded);
      // An eligible offer that simply was not tapped keeps the old wording.
      await repository.insert(offer(id: 'n1'));
      expect(
        AcceptanceMethodText.of(await load('n1')),
        AcceptanceMethodText.noTap,
      );
    },
  );

  test(
    'result-check timeout and superseded are explicit and never accepted',
    () async {
      for (final reason in ['verify_timeout', 'verify_superseded']) {
        final id = 'v-$reason';
        await repository.insert(
          offer(id: id, state: AcceptanceState.actionExecuted),
        );
        expect(
          await apply(
            AcceptanceState.acceptanceUnverified,
            OutcomeEvidence(
              outcomeStage: 'verification',
              outcomeReason: reason,
              verificationResult: 'UNVERIFIED',
            ),
            id,
          ),
          NativeStateApplyResult.applied,
        );
        final stored = await load(id);
        expect(
          OutcomeReasonText.describe(stored.evidence.outcomeReason),
          isNotNull,
        );
        expect(OfferOutcomeX.of(stored).isPlatformVerified, isFalse);
        expect(
          AcceptanceMethodText.of(stored),
          isNot(AcceptanceMethodText.automaticVerified),
        );
      }
    },
  );

  test('existing schema-v7 database file remains readable', () async {
    final directory = await Directory.systemTemp.createTemp('fix1_');
    final path = '${directory.path}/old.db';
    final old = await AppDatabase.open(
      databasePath: path,
      factory: databaseFactoryFfi,
    );
    await SqliteRideOfferRepository(
      old,
    ).insert(offer(state: AcceptanceState.acceptanceFailed));
    await old.close();
    final reopened = await AppDatabase.open(
      databasePath: path,
      factory: databaseFactoryFfi,
    );
    final repo = SqliteRideOfferRepository(reopened);
    expect(
      await repo.applyNativeState(
        id: 'r1',
        state: AcceptanceState.acceptanceFailed,
        detail: verifyFailed,
      ),
      NativeStateApplyResult.detailMerged,
    );
    expect((await repo.query()).single.failureReason, 'verify_failed');
    await reopened.close();
    await directory.delete(recursive: true);
  });
}
