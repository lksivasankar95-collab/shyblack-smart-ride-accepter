import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/compliance.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/domain/repositories/ride_offer_repository.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// H3/H4/M7 regression tests for the Flutter side (UNIT).
void main() {
  late Database database;
  late SqliteRideOfferRepository repository;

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
    String id = 'offer-1',
    String dedupeKey = 'k1:abc',
    DateTime? at,
    AcceptanceState state = AcceptanceState.driverActionRequired,
  }) => RideOffer(
    id: id,
    platform: RidePlatform.uber,
    fare: 120,
    detectedAt: at ?? DateTime(2026, 12, 10, 10),
    eligibility: Eligibility.eligible,
    confidence: 0.9,
    fingerprint: 'uber|120.00|x',
    dedupeKey: dedupeKey,
    acceptanceState: state,
  );

  // Behaviour change 2026-12-12 (owner decision): no ride platform has
  // authorized automated acceptance; the build-level gate is OFF. It was
  // enabled 2026-12-11.
  test(
    'this build permits automatic acceptance (owner re-enable 2026-12-13)',
    () {
      expect(kPlatformAcceptanceAuthorized, isTrue);
    },
  );

  group('lifecycle transitions mirror native AcceptanceLifecycle', () {
    test('forward moves are allowed', () {
      expect(
        AcceptanceState.acceptanceAuthorized.canAdvanceTo(
          AcceptanceState.actionSimulated,
        ),
        isTrue,
      );
      expect(
        AcceptanceState.actionExecuted.canAdvanceTo(
          AcceptanceState.acceptedConfirmed,
        ),
        isTrue,
      );
    });

    test('replays, terminal states and unproven confirmation are refused', () {
      expect(
        AcceptanceState.actionExecuted.canAdvanceTo(
          AcceptanceState.actionAttempted,
        ),
        isFalse,
      );
      expect(
        AcceptanceState.actionSimulated.canAdvanceTo(
          AcceptanceState.acceptedConfirmed,
        ),
        isFalse,
      );
      expect(
        AcceptanceState.dismissed.canAdvanceTo(AcceptanceState.actionExecuted),
        isFalse,
      );
      expect(
        AcceptanceState.driverActionRequired.canAdvanceTo(
          AcceptanceState.acceptedConfirmed,
        ),
        isFalse,
      );
      expect(
        AcceptanceState.actionAttempted.canAdvanceTo(
          AcceptanceState.acceptedConfirmed,
        ),
        isFalse,
      );
    });

    test('new native states round trip through storage', () {
      for (final state in [
        AcceptanceState.acceptanceAuthorized,
        AcceptanceState.actionBlocked,
        AcceptanceState.actionSimulated,
        AcceptanceState.actionExecuted,
      ]) {
        expect(AcceptanceStateX.fromStorage(state.storageValue), state);
        expect(state.label, isNotEmpty);
      }
    });
  });

  group('durable native state events', () {
    test('event for an unknown record is reported missing', () async {
      expect(
        await repository.applyNativeState(
          id: 'nope',
          state: AcceptanceState.actionSimulated,
        ),
        NativeStateApplyResult.missing,
      );
    });

    test('state is applied once and replays are ignored', () async {
      await repository.insert(
        offer(state: AcceptanceState.acceptanceAuthorized),
      );
      expect(
        await repository.applyNativeState(
          id: 'offer-1',
          state: AcceptanceState.actionSimulated,
        ),
        NativeStateApplyResult.applied,
      );
      expect(
        await repository.applyNativeState(
          id: 'offer-1',
          state: AcceptanceState.actionSimulated,
        ),
        NativeStateApplyResult.ignored,
      );
      expect(
        await repository.applyNativeState(
          id: 'offer-1',
          state: AcceptanceState.acceptedConfirmed,
        ),
        NativeStateApplyResult.ignored,
      );
      final stored = (await repository.query()).single;
      expect(stored.acceptanceState, AcceptanceState.actionSimulated);
    });

    test('a driver dismissal is never overwritten by a late event', () async {
      await repository.insert(offer(state: AcceptanceState.dismissed));
      expect(
        await repository.applyNativeState(
          id: 'offer-1',
          state: AcceptanceState.actionExecuted,
        ),
        NativeStateApplyResult.ignored,
      );
    });
  });

  group('legitimate repeated offers (M7)', () {
    test('redelivery inside 30 s is suppressed', () async {
      expect(await repository.insertIfNew(offer()), isTrue);
      expect(
        await repository.insertIfNew(
          offer(
            id: 'offer-2',
            at: DateTime(2026, 12, 10, 10).add(const Duration(seconds: 10)),
          ),
        ),
        isFalse,
      );
    });

    test('same identity shown again after 45 s is a new offer', () async {
      expect(await repository.insertIfNew(offer()), isTrue);
      expect(
        await repository.insertIfNew(
          offer(
            id: 'offer-2',
            at: DateTime(2026, 12, 10, 10).add(const Duration(seconds: 45)),
          ),
        ),
        isTrue,
      );
    });

    test('the same native id is idempotent', () async {
      expect(await repository.insertIfNew(offer()), isTrue);
      expect(
        await repository.insertIfNew(
          offer(at: DateTime(2026, 12, 10, 10).add(const Duration(minutes: 5))),
        ),
        isFalse,
      );
      expect((await repository.query()).length, 1);
    });
  });

  group('privacy retention', () {
    test('old offers are deleted and addresses are redacted', () async {
      final now = DateTime(2026, 12, 10, 12);
      await repository.insert(
        RideOffer(
          id: 'old',
          platform: RidePlatform.uber,
          fare: 90,
          detectedAt: now.subtract(const Duration(days: 40)),
          eligibility: Eligibility.eligible,
          confidence: 0.9,
          fingerprint: 'f-old',
          pickupAddress: '12 MG Road',
        ),
      );
      await repository.insert(
        RideOffer(
          id: 'week',
          platform: RidePlatform.uber,
          fare: 90,
          detectedAt: now.subtract(const Duration(days: 10)),
          eligibility: Eligibility.eligible,
          confidence: 0.9,
          fingerprint: 'f-week',
          dedupeKey: 'uber|9000|12-mg-road',
          pickupAddress: '12 MG Road',
          dropAddress: 'Airport',
        ),
      );
      await repository.insert(
        RideOffer(
          id: 'fresh',
          platform: RidePlatform.uber,
          fare: 90,
          detectedAt: now.subtract(const Duration(hours: 1)),
          eligibility: Eligibility.eligible,
          confidence: 0.9,
          fingerprint: 'f-fresh',
          pickupAddress: 'Indiranagar',
        ),
      );
      final deleted = await repository.applyRetention(
        deleteBefore: now.subtract(const Duration(days: 30)),
        redactBefore: now.subtract(const Duration(days: 7)),
      );
      expect(deleted, 1);
      final rows = {for (final o in await repository.query()) o.id: o};
      expect(rows.keys.toSet(), {'week', 'fresh'});
      expect(rows['week']!.pickupAddress, isNull);
      expect(rows['week']!.dropAddress, isNull);
      expect(rows['week']!.dedupeKey, isEmpty);
      expect(rows['fresh']!.pickupAddress, 'Indiranagar');
    });
  });
}
