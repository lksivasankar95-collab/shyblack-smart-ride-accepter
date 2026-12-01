import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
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
    );
  }

  group('Configuration persistence', () {
    test('defaults to ₹50 with all platforms enabled', () async {
      final settings = await settingsRepository.load();
      expect(settings.minimumFare, 50);
      expect(settings.enabledPlatforms, RidePlatform.values.toSet());
      expect(settings.notificationsEnabled, isTrue);
      expect(settings.overlayEnabled, isTrue);
      expect(settings.upiProtectionEnabled, isTrue);
      expect(settings.securePackages, AppSettings.defaultSecurePackages);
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
    final offers = await SqliteRideOfferRepository(upgraded).query();
    expect(offers.single.acceptanceState, AcceptanceState.driverActionRequired);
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

    test('persists the explicit acceptance state', () async {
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
      expect(offers.first.acceptanceState, AcceptanceState.acceptedConfirmed);
    });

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

    test('clears history', () async {
      await offerRepository.insert(offer());
      await offerRepository.clear();
      expect(await offerRepository.query(), isEmpty);
    });
  });
}
