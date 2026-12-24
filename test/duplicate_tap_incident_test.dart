import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/dashboard_stats.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/detection_event.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/repositories/ride_offer_repository.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Duplicate-tap incident 2026-12-12 (UNIT, sqflite ffi; synthetic data
/// shaped like the device records). Tests named `defect …` assert today's
/// the behaviour with the LEGACY native key "" so the incident stays
/// reproducible. Native no longer sends "" for Rapido offers with an action
/// label (engineering recovery 2026-12-12); the `fixed …` tests cover that.
void main() {
  late Database database;
  late SqliteRideOfferRepository repository;
  final at = DateTime(2026, 12, 12, 8, 50, 32, 616);

  setUpAll(sqfliteFfiInit);
  setUp(() async {
    database = await AppDatabase.open(
      databasePath: inMemoryDatabasePath,
      factory: databaseFactoryFfi,
    );
    repository = SqliteRideOfferRepository(database);
  });
  tearDown(() => database.close());

  // What DetectionRecord.toMap() sent for the two 08:50 records: native
  // dedupeKey is "" for Rapido, fingerprints differ, actionLabel CONFIRM.
  NativeDetection native(String id, DateTime detectedAt, String fp) =>
      NativeDetection.fromMap({
        'id': id,
        'platform': 'rapido',
        'fare': 94.0,
        'farePaise': 9400,
        'detectedAt': detectedAt.millisecondsSinceEpoch,
        'eligibility': 'eligible',
        'confidence': 0.7,
        'fingerprint': fp,
        'acceptanceState': 'actionExecuted',
        'actionLabel': 'CONFIRM',
        'dedupeKey': '',
        'dispatchResult': 'real_action_dispatched',
      });

  final recordA = native('rec-A', at, 'rapido|9400|aaaa');
  final recordB = native(
    'rec-B',
    at.add(const Duration(milliseconds: 1260)),
    'rapido|9400|bbbb',
  );

  test('t4 duplicate MethodChannel delivery is idempotent', () async {
    expect(await repository.insertIfNew(recordA.toRideOffer()), isTrue);
    expect(await repository.insertIfNew(recordA.toRideOffer()), isFalse);
    expect(
      await repository.applyNativeState(
        id: 'rec-A',
        state: AcceptanceState.acceptedConfirmed,
      ),
      NativeStateApplyResult.applied,
    );
    expect(
      await repository.applyNativeState(
        id: 'rec-A',
        state: AcceptanceState.acceptedConfirmed,
      ),
      NativeStateApplyResult.ignored,
    );
    expect(await repository.query(), hasLength(1));
  });

  test(
    't5 state events that arrive before the row are retried, not lost',
    () async {
      expect(
        await repository.applyNativeState(
          id: 'rec-A',
          state: AcceptanceState.acceptedConfirmed,
        ),
        NativeStateApplyResult.missing,
      );
      await repository.insertIfNew(recordA.toRideOffer());
      expect(
        await repository.applyNativeState(
          id: 'rec-A',
          state: AcceptanceState.acceptedConfirmed,
        ),
        NativeStateApplyResult.applied,
      );
    },
  );

  test('defect t8: history dedupe hides a second physical action', () async {
    // Dart derives a non-empty key from the actionLabel, native did not.
    expect(recordA.toRideOffer().dedupeKey, isNotEmpty);
    expect(recordA.toRideOffer().dedupeKey, recordB.toRideOffer().dedupeKey);
    expect(await repository.insertIfNew(recordA.toRideOffer()), isTrue);
    // Record B carried its own tap; it is dropped as a duplicate…
    expect(await repository.insertIfNew(recordB.toRideOffer()), isFalse);
    // …and its click_executed / acceptedConfirmed events can never attach.
    expect(
      await repository.applyNativeState(
        id: 'rec-B',
        state: AcceptanceState.acceptedConfirmed,
      ),
      NativeStateApplyResult.missing,
    );
    expect(await repository.query(), hasLength(1));
  });

  test(
    'defect t9: dashboard tap count does not reconcile with native taps',
    () async {
      await repository.insertIfNew(recordA.toRideOffer());
      await repository.insertIfNew(recordB.toRideOffer());
      const nativeClickExecutedRecords = 2; // rec-A and rec-B on the device
      final stats = DashboardStats.fromOffers(
        await repository.query(),
        day: at,
        now: at.add(const Duration(seconds: 10)),
      );
      expect(stats.tapSent, 1);
      expect(stats.tapSent, isNot(nativeClickExecutedRecords));
    },
  );

  // ---- Engineering recovery 2026-12-12 ----

  NativeDetection keyed(
    String id,
    DateTime detectedAt,
    double? pickupKm, {
    String state = 'eligible',
    String? stage,
    String? reason,
  }) => NativeDetection.fromMap({
    'id': id,
    'platform': 'rapido',
    'fare': 33.0,
    'farePaise': 3300,
    'detectedAt': detectedAt.millisecondsSinceEpoch,
    'eligibility': 'eligible',
    'confidence': 0.7,
    'fingerprint': 'fp-$id',
    'acceptanceState': state,
    'actionLabel': 'CONFIRM',
    // Native now sends a non-empty key for Rapido (same inputs as Dart).
    'dedupeKey': 'k1:rapido-3300-confirm',
    'pickupDistanceKm': pickupKm,
    'outcomeStage': ?stage,
    'outcomeReason': ?reason,
  });

  test(
    'fixed: same fare, different pickup are separate offers (device 09:46)',
    () async {
      final t0 = DateTime(2026, 12, 12, 9, 46, 39);
      expect(
        await repository.insertIfNew(keyed('a', t0, 0.5).toRideOffer()),
        isTrue,
      );
      // Same card 1.7 s later: duplicate.
      expect(
        await repository.insertIfNew(
          keyed(
            'a2',
            t0.add(const Duration(milliseconds: 1700)),
            0.5,
          ).toRideOffer(),
        ),
        isFalse,
      );
      // Different offer 13 s later, same fare, pickup 1.1 km: kept.
      expect(
        await repository.insertIfNew(
          keyed('b', t0.add(const Duration(seconds: 13)), 1.1).toRideOffer(),
        ),
        isTrue,
      );
      // Unknown pickup never splits an offer.
      expect(
        await repository.insertIfNew(
          keyed('c', t0.add(const Duration(seconds: 14)), null).toRideOffer(),
        ),
        isFalse,
      );
      expect(await repository.query(), hasLength(2));
    },
  );

  test(
    'fixed: a refused duplicate action is recorded and never counted as a tap',
    () async {
      final t0 = DateTime(2026, 12, 12, 9, 46, 39);
      await repository.insertIfNew(
        keyed('tap', t0, 0.5, state: 'actionExecuted').toRideOffer(),
      );
      // A second record whose dispatch the single-flight guard refused (only
      // possible when its pickup differs, so history keeps it).
      expect(
        await repository.insertIfNew(
          keyed(
            'refused',
            t0.add(const Duration(seconds: 5)),
            1.2,
            state: 'acceptanceFailed',
            stage: 'dispatch_blocked',
            reason: 'blocked_duplicate_action',
          ).toRideOffer(),
        ),
        isTrue,
      );
      final stats = DashboardStats.fromOffers(
        await repository.query(),
        day: t0,
        now: t0.add(const Duration(seconds: 10)),
      );
      expect(stats.tapSent, 1);
      expect(stats.accepted, 0);
    },
  );

  test('pickupCompatible mirrors native tolerance', () {
    expect(SqliteRideOfferRepository.pickupCompatible(0.5, 0.8), isTrue);
    expect(SqliteRideOfferRepository.pickupCompatible(0.5, 0.81), isFalse);
    expect(SqliteRideOfferRepository.pickupCompatible(null, 9.0), isTrue);
  });
}
