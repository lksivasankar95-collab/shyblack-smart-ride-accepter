import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/compliance.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Build-level gate. Owner decisions: OFF 2026-12-12, back ON 2026-12-13
/// (automatic acceptance follows the confirmed Settings switch). UNIT.
void main() {
  setUpAll(sqfliteFfiInit);

  test('Dart gate is on', () {
    expect(kPlatformAcceptanceAuthorized, isTrue);
  });

  test('Dart gate matches the native ComplianceGate source', () {
    final kotlin = File(
      'android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/'
      'platform/ComplianceGate.kt',
    ).readAsStringSync();
    final match = RegExp(
      r'PLATFORM_ACCEPTANCE_AUTHORIZED:\s*Boolean\s*=\s*(true|false)',
    ).firstMatch(kotlin);
    expect(match, isNotNull);
    expect(match!.group(1), kPlatformAcceptanceAuthorized.toString());
  });

  test('user-facing disclosures match the gate', () {
    // Gate on: the disclosures must say ShyBlack taps, and only when the
    // Automatic acceptance switch is ON. Gate off: they must never promise taps.
    for (final text in [
      Disclosures.manualAcceptance,
      Disclosures.platformPolicy,
      Disclosures.about,
    ]) {
      final lower = text.toLowerCase();
      if (kPlatformAcceptanceAuthorized) {
        expect(lower, contains('automatic acceptance on'));
      } else {
        expect(lower, isNot(contains('shyblack taps')));
        expect(lower, isNot(contains('also taps')));
      }
    }
    expect(Disclosures.platformPolicy.toLowerCase(), contains('taps'));
  });

  group('settings and history survive the gate change', () {
    late Directory dir;
    late String path;

    setUp(() async {
      dir = await Directory.systemTemp.createTemp('shyblack-gate');
      path = '${dir.path}/gate.db';
    });
    tearDown(() => dir.delete(recursive: true));

    test(
      // Changed 2026-12-12 (owner correction): the original flag is the
      // driver's editable choice again; execution stays blocked natively
      // (ComplianceHardBlockTest). Previously the choice was discarded.
      'the original flag keeps the stored choice; history and fare floor are kept',
      () async {
        // A database written by the 2026-12-11 build: opt-in stored as true.
        var db = await AppDatabase.open(
          databasePath: path,
          factory: databaseFactoryFfi,
        );
        await db.insert('settings', {
          'key': 'automatic_acceptance_enabled',
          'value': 'true',
        }, conflictAlgorithm: ConflictAlgorithm.replace);
        await SqliteSettingsRepository(
          db,
        ).save(const AppSettings(minimumFare: 50, maxPickupDistanceKm: 2));
        await db.insert('settings', {
          'key': 'automatic_acceptance_enabled',
          'value': 'true',
        }, conflictAlgorithm: ConflictAlgorithm.replace);
        final offers = SqliteRideOfferRepository(db);
        for (var i = 0; i < 3; i++) {
          await offers.insert(
            RideOffer(
              id: 'kept-$i',
              platform: RidePlatform.rapido,
              fare: 94,
              detectedAt: DateTime(2026, 12, 12, 8, 50 + i),
              eligibility: Eligibility.eligible,
              confidence: 0.7,
              fingerprint: 'fp-$i',
            ),
          );
        }
        await db.close();

        // Reopen with the current build.
        db = await AppDatabase.open(
          databasePath: path,
          factory: databaseFactoryFfi,
        );
        final settings = await SqliteSettingsRepository(db).load();
        expect(settings.automaticAcceptanceEnabled, isTrue);
        expect(settings.minimumFare, 50);
        expect(settings.maxPickupDistanceKm, 2);
        expect(await SqliteRideOfferRepository(db).query(), hasLength(3));

        // Switching OFF and ON is written to the original key only.
        for (final value in [false, true]) {
          await SqliteSettingsRepository(
            db,
          ).save(settings.copyWith(automaticAcceptanceEnabled: value));
          final stored = await db.query(
            'settings',
            where: 'key = ?',
            whereArgs: ['automatic_acceptance_enabled'],
          );
          expect(stored.single['value'], value.toString());
        }
        // Exactly one auto-accept setting exists.
        final keys = (await db.query('settings'))
            .map((row) => row['key'] as String)
            .where((key) => key.contains('accept'));
        expect(keys, ['automatic_acceptance_enabled']);
        await db.close();
      },
    );
  });
}
