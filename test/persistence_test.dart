import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/dashboard_stats.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

void main() {
  late Database database;
  late SqliteSettingsRepository settingsRepository;
  late SqliteRideOfferRepository offerRepository;

  setUpAll(() {
    sqfliteFfiInit();
  });

  setUp(() async {
    database = await AppDatabase.open(
      databasePath: inMemoryDatabasePath,
      factory: databaseFactoryFfi,
    );
    settingsRepository = SqliteSettingsRepository(database);
    offerRepository = SqliteRideOfferRepository(database);
  });

  tearDown(() async {
    await database.close();
  });

  RideOffer offer({
    String id = 'offer-1',
    RidePlatform platform = RidePlatform.uber,
    double? fare = 75,
    Eligibility eligibility = Eligibility.eligible,
    String fingerprint = 'uber|75.00|abc',
    String dedupeKey = '',
    String? pickupAddress,
    String? dropAddress,
    DateTime? at,
  }) {
    return RideOffer(
      id: id,
      platform: platform,
      fare: fare,
      detectedAt: at ?? DateTime(2026, 11, 30, 10),
      eligibility: eligibility,
      confidence: 0.9,
      fingerprint: fingerprint,
      dedupeKey: dedupeKey,
      pickupAddress: pickupAddress,
      dropAddress: dropAddress,
    );
  }

  group('Configuration persistence', () {
    test('defaults to ₹50 with all ride platforms enabled', () async {
      final settings = await settingsRepository.load();
      expect(settings.minimumFare, 50);
      // Prototype platforms (Porter, Namma Yatri, inDrive) stay off until
      // the driver turns them on.
      expect(
        settings.enabledPlatforms,
        RidePlatform.values.where((p) => !p.isPrototype).toSet(),
      );
      expect(settings.enabledPlatforms, isNot(contains(RidePlatform.porter)));
      expect(settings.notificationsEnabled, isTrue);
      expect(settings.overlayEnabled, isTrue);
      expect(settings.upiProtectionEnabled, isTrue);
      expect(settings.securePackages, AppSettings.defaultSecurePackages);
    });

    test('defaults pickup distance to 2 km on first installation', () async {
      final settings = await settingsRepository.load();
      expect(settings.maxPickupDistanceKm, 2);
    });

    test('defaults production auto accept off', () async {
      final settings = await settingsRepository.load();
      expect(settings.automaticAcceptanceEnabled, isFalse);
    });

    // Behaviour change 2026-12-12 (owner correction): the original flag is
    // editable again and persists ON and OFF. Execution is still blocked by
    // the native ComplianceGate (ComplianceHardBlockTest).
    test('production auto accept original flag persists ON and OFF', () async {
      await settingsRepository.save(
        const AppSettings(automaticAcceptanceEnabled: true),
      );
      expect(
        (await settingsRepository.load()).automaticAcceptanceEnabled,
        isTrue,
      );
      await settingsRepository.save(
        const AppSettings(automaticAcceptanceEnabled: false),
      );
      expect(
        (await settingsRepository.load()).automaticAcceptanceEnabled,
        isFalse,
      );
    });

    test('a stored choice in the original key is read back as-is', () async {
      await database.insert('settings', {
        'key': 'automatic_acceptance_enabled',
        'value': 'true',
      }, conflictAlgorithm: ConflictAlgorithm.replace);
      expect(
        (await settingsRepository.load()).automaticAcceptanceEnabled,
        isTrue,
      );
    });

    test('saves and reloads pickup distance changes', () async {
      await settingsRepository.save(const AppSettings(maxPickupDistanceKm: 5));
      expect(
        (await SqliteSettingsRepository(database).load()).maxPickupDistanceKm,
        5,
      );

      await settingsRepository.save(const AppSettings(maxPickupDistanceKm: 1));
      expect((await settingsRepository.load()).maxPickupDistanceKm, 1);
    });

    test('retains pickup distance across database reopen', () async {
      final directory = await Directory.systemTemp.createTemp(
        'shyblack-pickup',
      );
      final path = '${directory.path}/restart.db';

      var db = await AppDatabase.open(
        databasePath: path,
        factory: databaseFactoryFfi,
      );
      await SqliteSettingsRepository(
        db,
      ).save(const AppSettings(maxPickupDistanceKm: 5));
      await db.close();

      db = await AppDatabase.open(
        databasePath: path,
        factory: databaseFactoryFfi,
      );
      final reloaded = await SqliteSettingsRepository(db).load();
      expect(reloaded.maxPickupDistanceKm, 5);
      await db.close();
      await directory.delete(recursive: true);
    });

    test('falls back to 2 km for an invalid stored value', () async {
      await database.insert('settings', {
        'key': 'max_pickup_distance_km',
        'value': '-1',
      });
      final settings = await settingsRepository.load();
      expect(settings.maxPickupDistanceKm, 2);
    });

    // 1.0.51 (owner: pickup 0–10 km): 0 km is a real saved limit.
    test('keeps a stored 0 km pickup limit', () async {
      await database.insert('settings', {
        'key': 'max_pickup_distance_km',
        'value': '0',
      });
      final settings = await settingsRepository.load();
      expect(settings.maxPickupDistanceKm, 0);
    });

    test('saves and reloads fare and platform selection', () async {
      const next = AppSettings(
        minimumFare: 75.5,
        enabledPlatforms: {RidePlatform.rapido, RidePlatform.ola},
        notificationsEnabled: false,
        overlayEnabled: false,
      );
      await settingsRepository.save(next);

      final reloaded = await SqliteSettingsRepository(database).load();
      expect(reloaded.minimumFare, 75.5);
      expect(reloaded.enabledPlatforms, {
        RidePlatform.rapido,
        RidePlatform.ola,
      });
      expect(reloaded.notificationsEnabled, isFalse);
      expect(reloaded.overlayEnabled, isFalse);
    });

    test('saves and reloads exact decimal paise', () async {
      await settingsRepository.save(const AppSettings(minimumFare: 79.99));
      final reloaded = await settingsRepository.load();
      expect(reloaded.minimumFare, 79.99);
      expect(reloaded.minimumFarePaise, 7999);

      await settingsRepository.save(const AppSettings(minimumFare: 80.01));
      final updated = await settingsRepository.load();
      expect(updated.minimumFare, 80.01);
      expect(updated.minimumFarePaise, 8001);
    });

    test('saves and reloads UPI protection packages', () async {
      const next = AppSettings(
        securePackages: {
          'com.google.android.apps.nbu.paisa.user',
          'com.hdfcbank.android.now',
        },
        upiProtectionEnabled: false,
      );
      await settingsRepository.save(next);

      final reloaded = await SqliteSettingsRepository(database).load();
      expect(reloaded.securePackages, {
        'com.google.android.apps.nbu.paisa.user',
        'com.hdfcbank.android.now',
      });
      expect(reloaded.upiProtectionEnabled, isFalse);
    });

    test('retains an empty platform selection', () async {
      await settingsRepository.save(
        const AppSettings(enabledPlatforms: <RidePlatform>{}),
      );
      final reloaded = await settingsRepository.load();
      expect(reloaded.enabledPlatforms, isEmpty);
    });
  });

  test('migrates a version 1 database to acceptance states', () async {
    final directory = await Directory.systemTemp.createTemp('shyblack-db');
    final path = '${directory.path}/legacy.db';
    final legacy = await databaseFactoryFfi.openDatabase(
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
            'fingerprint TEXT NOT NULL DEFAULT \'\', '
            'source TEXT NOT NULL DEFAULT \'accessibility\', '
            'driver_confirmation TEXT NOT NULL DEFAULT \'pending\', '
            'acceptance_result TEXT NOT NULL DEFAULT \'notAttempted\')',
          );
          await db.insert('offers', {
            'id': 'legacy-1',
            'platform': 'uber',
            'fare': 75.0,
            'detected_at': DateTime(2026, 11, 30).millisecondsSinceEpoch,
            'eligibility': 'eligible',
            'ocr_confidence': 0.9,
            'fingerprint': 'legacy',
            'driver_confirmation': 'pending',
            'acceptance_result': 'notAttempted',
          });
        },
      ),
    );
    await legacy.close();

    final upgraded = await AppDatabase.open(
      databasePath: path,
      factory: databaseFactoryFfi,
    );
    final repository = SqliteRideOfferRepository(upgraded);
    // Pre-fix rows are preserved and backed up but hidden from live history.
    expect(await repository.query(), isEmpty);
    final legacyRows = await repository.query(includeLegacy: true);
    expect(
      legacyRows.single.acceptanceState,
      AcceptanceState.driverActionRequired,
    );
    final backup = await upgraded.rawQuery(
      'SELECT COUNT(*) AS count FROM offers_backup_v3',
    );
    expect(backup.first['count'], 1);
    await upgraded.close();
    await directory.delete(recursive: true);
  });

  group('Ride history persistence', () {
    test('stores and queries offers', () async {
      await offerRepository.insert(offer());
      await offerRepository.insert(
        offer(
          id: 'offer-2',
          platform: RidePlatform.rapido,
          fare: 35,
          eligibility: Eligibility.ignored,
          fingerprint: 'rapido|35.00|xyz',
          at: DateTime(2026, 11, 30, 11),
        ),
      );

      final all = await offerRepository.query();
      expect(all.length, 2);
      expect(all.first.platform, RidePlatform.rapido);

      final filtered = await offerRepository.query(platform: RidePlatform.uber);
      expect(filtered.length, 1);
      expect(filtered.first.fare, 75);
    });

    test('detects a recent duplicate', () async {
      final existing = offer();
      await offerRepository.insert(existing);

      final duplicate = await offerRepository.existsRecent(
        fingerprint: existing.fingerprint,
        platform: existing.platform.name,
        fare: existing.fare,
        since: existing.detectedAt.subtract(const Duration(seconds: 30)),
      );
      expect(duplicate, isTrue);

      final notDuplicate = await offerRepository.existsRecent(
        fingerprint: 'other',
        platform: existing.platform.name,
        fare: 100,
        since: existing.detectedAt.subtract(const Duration(seconds: 30)),
      );
      expect(notDuplicate, isFalse);
    });

    test('updates driver confirmation and acceptance result', () async {
      await offerRepository.insert(offer());
      await offerRepository.updateDriverConfirmation(
        id: 'offer-1',
        confirmation: DriverConfirmation.confirmed,
        acceptanceResult: AcceptanceResult.driverConfirmed,
      );
      final offers = await offerRepository.query();
      expect(offers.first.driverConfirmation, DriverConfirmation.confirmed);
      expect(offers.first.acceptanceResult, AcceptanceResult.driverConfirmed);
    });

    test(
      'driver report cannot elevate an offer to verified acceptance',
      () async {
        await offerRepository.insert(offer());
        var offers = await offerRepository.query();
        expect(
          offers.first.acceptanceState,
          AcceptanceState.driverActionRequired,
        );

        await offerRepository.updateDriverConfirmation(
          id: 'offer-1',
          confirmation: DriverConfirmation.confirmed,
          acceptanceResult: AcceptanceResult.driverConfirmed,
          acceptanceState: AcceptanceState.acceptedConfirmed,
        );
        offers = await offerRepository.query();
        expect(
          offers.first.acceptanceState,
          AcceptanceState.acceptanceUnverified,
        );
      },
    );

    test('keeps same-fare offers with different fingerprints', () async {
      await offerRepository.insert(
        offer(id: 'offer-a', fingerprint: 'uber|75.00|route-a'),
      );
      await offerRepository.insert(
        offer(id: 'offer-b', fingerprint: 'uber|75.00|route-b'),
      );
      final offers = await offerRepository.query();
      expect(offers.length, 2);
    });

    test('suppresses the same stable identity inside the window', () async {
      final first = offer(
        id: 'offer-a',
        fingerprint: 'uber|75.00|first-read',
        dedupeKey: 'uber|7500|bike|cash|12-main-st|5-park-ave',
      );
      final second = offer(
        id: 'offer-b',
        fingerprint: 'uber|75.00|second-read',
        dedupeKey: 'uber|7500|bike|cash|12-main-st|5-park-ave',
        at: first.detectedAt.add(const Duration(seconds: 6)),
      );

      expect(await offerRepository.insertIfNew(first), isTrue);
      expect(await offerRepository.insertIfNew(second), isFalse);
      expect((await offerRepository.query()).length, 1);
    });

    test('keeps same fare with a different route', () async {
      final first = offer(
        id: 'offer-a',
        fare: 75,
        fingerprint: 'uber|75.00|route-a',
        dedupeKey: 'uber|7500|bike|cash|12-main-st|5-park-ave',
      );
      final second = offer(
        id: 'offer-b',
        fare: 75,
        fingerprint: 'uber|75.00|route-b',
        dedupeKey: 'uber|7500|bike|cash|14-main-st|5-park-ave',
        at: first.detectedAt.add(const Duration(seconds: 6)),
      );

      expect(await offerRepository.insertIfNew(first), isTrue);
      expect(await offerRepository.insertIfNew(second), isTrue);
      expect((await offerRepository.query()).length, 2);
    });

    test('allows the same identity after the window', () async {
      final first = offer(
        id: 'offer-a',
        dedupeKey: 'uber|7500|bike|cash|12-main-st|5-park-ave',
      );
      final second = offer(
        id: 'offer-b',
        dedupeKey: 'uber|7500|bike|cash|12-main-st|5-park-ave',
        at: first.detectedAt.add(const Duration(minutes: 5)),
      );

      expect(await offerRepository.insertIfNew(first), isTrue);
      expect(await offerRepository.insertIfNew(second), isTrue);
      expect((await offerRepository.query()).length, 2);
    });

    test('clears history', () async {
      await offerRepository.insert(offer());
      await offerRepository.clear();
      expect(await offerRepository.query(), isEmpty);
    });

    test('clears legacy migration backup data', () async {
      await database.execute(
        'CREATE TABLE offers_backup_v3 AS SELECT * FROM offers',
      );
      await offerRepository.insert(offer());
      await database.execute(
        'INSERT INTO offers_backup_v3 SELECT * FROM offers',
      );

      await offerRepository.clear();

      final backup = await database.rawQuery(
        'SELECT COUNT(*) AS count FROM offers_backup_v3',
      );
      expect(backup.single['count'], 0);
    });
  });

  group('Fare fidelity and acceptance verification', () {
    RideOffer realUberOffer() {
      return RideOffer(
        id: 'real-8266',
        platform: RidePlatform.uber,
        fare: 82.66,
        detectedAt: DateTime(2026, 12, 2, 9, 5),
        eligibility: Eligibility.eligible,
        confidence: 0.92,
        fingerprint: 'uber|82.66|indiranagar-koramangala',
        farePaise: 8266,
        minimumFarePaise: 3000,
        category: 'Bike',
        paymentType: 'Cash',
        riderRating: 4.89,
        earningPerKm: '₹14.76/km',
        premiumAmount: '₹10',
        actionLabel: 'MATCH',
        dedupeKey: 'uber|8266|bike|cash|indiranagar|koramangala',
        pickupAddress: 'Indiranagar',
        dropAddress: 'Koramangala',
      );
    }

    test('preserves the exact ₹82.66 fare and detail fields', () async {
      await offerRepository.insert(realUberOffer());

      final stored = (await offerRepository.query()).single;
      expect(stored.fare, closeTo(82.66, 0.001));
      expect(stored.resolvedFarePaise, 8266);
      expect(stored.fare, isNot(30.0));
      expect(stored.minimumFarePaise, 3000);
      expect(stored.category, 'Bike');
      expect(stored.paymentType, 'Cash');
      expect(stored.riderRating, closeTo(4.89, 0.001));
      expect(stored.earningPerKm, '₹14.76/km');
      expect(stored.premiumAmount, '₹10');
      expect(stored.actionLabel, 'MATCH');
      expect(stored.dedupeKey, 'uber|8266|bike|cash|indiranagar|koramangala');
      expect(stored.pickupAddress, 'Indiranagar');
      expect(stored.dropAddress, 'Koramangala');
    });

    test('driver-reported confirmation stays unverified', () async {
      await offerRepository.insert(offer());
      await offerRepository.updateDriverConfirmation(
        id: 'offer-1',
        confirmation: DriverConfirmation.confirmed,
        acceptanceResult: AcceptanceResult.driverConfirmed,
      );
      final stored = (await offerRepository.query()).single;
      expect(
        stored.resolvedAcceptanceState(),
        AcceptanceState.acceptanceUnverified,
      );
      expect(
        stored.resolvedAcceptanceState(),
        isNot(AcceptanceState.acceptedConfirmed),
      );
    });

    test('same fingerprint is deduplicated across a 120s window', () async {
      final existing = offer();
      await offerRepository.insert(existing);
      final at = existing.detectedAt;

      expect(
        await offerRepository.existsRecent(
          fingerprint: existing.fingerprint,
          platform: existing.platform.name,
          fare: existing.fare,
          since: at.subtract(const Duration(seconds: 120)),
        ),
        isTrue,
      );
      expect(
        await offerRepository.existsRecent(
          fingerprint: existing.fingerprint,
          platform: existing.platform.name,
          fare: existing.fare,
          since: at.add(const Duration(seconds: 1)),
        ),
        isFalse,
      );
    });

    test('dashboard counts only verified accepts', () async {
      await offerRepository.insert(
        offer(
          id: 'verified',
          fingerprint: 'verified',
        ).copyWith(acceptanceState: AcceptanceState.acceptedConfirmed),
      );
      await offerRepository.insert(
        offer(
          id: 'reported',
          fingerprint: 'reported',
          at: DateTime(2026, 11, 30, 10, 1),
        ),
      );
      await offerRepository.updateDriverConfirmation(
        id: 'reported',
        confirmation: DriverConfirmation.confirmed,
        acceptanceResult: AcceptanceResult.driverConfirmed,
      );

      final stats = DashboardStats.fromOffers(
        await offerRepository.query(),
        day: DateTime(2026, 11, 30),
      );
      expect(stats.accepted, 1);
    });
  });
}
