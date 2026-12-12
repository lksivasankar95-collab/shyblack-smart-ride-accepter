import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Minimum fare consistency (2026-12-12). The configured minimum is stored
/// once (SQLite `minimum_fare_paise`) and sent to Android unchanged; Android
/// then uses it for every platform (MinimumFareConsistencyTest.kt). UNIT.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  setUpAll(sqfliteFfiInit);

  late Directory dir;
  late String path;
  setUp(() async {
    dir = await Directory.systemTemp.createTemp('shyblack-minfare');
    path = '${dir.path}/s.db';
  });
  tearDown(() => dir.delete(recursive: true));

  Future<Database> open() =>
      AppDatabase.open(databasePath: path, factory: databaseFactoryFfi);

  Future<Map<String, Object?>> pushed(AppSettings s) async {
    const channel = MethodChannel(NativeBridge.channelName);
    Map<String, Object?>? args;
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, (call) async {
          if (call.method == 'syncSettings') {
            args = Map<String, Object?>.from(call.arguments as Map);
          }
          return null;
        });
    await NativeBridge().syncSettings(
      minimumFare: s.minimumFare,
      maxPickupDistanceKm: s.maxPickupDistanceKm,
      platforms: s.enabledPlatforms,
      notificationsEnabled: s.notificationsEnabled,
      overlayEnabled: s.overlayEnabled,
      securePackages: s.securePackages,
      upiProtectionEnabled: s.upiProtectionEnabled,
      automaticAcceptanceEnabled: s.automaticAcceptanceEnabled,
    );
    TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger
        .setMockMethodCallHandler(channel, null);
    return args!;
  }

  test(
    '₹42 → ₹50 → ₹42 persists across restarts and reaches Android',
    () async {
      for (final rupees in [42.0, 50.0, 42.0]) {
        var db = await open();
        final repo = SqliteSettingsRepository(db);
        await repo.save((await repo.load()).copyWith(minimumFare: rupees));
        await db.close();

        db = await open(); // app restart
        final loaded = await SqliteSettingsRepository(db).load();
        expect(loaded.minimumFare, rupees);
        expect(loaded.minimumFareLabel, '₹${rupees.toStringAsFixed(0)}');
        final args = await pushed(loaded);
        expect(args['minimumFarePaise'], (rupees * 100).round());
        expect(args['minimumFare'], rupees);
        await db.close();
      }
    },
  );

  test('paise precision: ₹41.99 is stored and sent as 4199', () async {
    final db = await open();
    final repo = SqliteSettingsRepository(db);
    await repo.save(const AppSettings(minimumFare: 41.99));
    final loaded = await repo.load();
    expect(loaded.minimumFarePaise, 4199);
    expect((await pushed(loaded))['minimumFarePaise'], 4199);
    await db.close();
  });

  test('missing configuration uses the single documented default', () async {
    final db = await open();
    final loaded = await SqliteSettingsRepository(db).load();
    expect(loaded.minimumFare, AppSettings.defaultMinimumFare);
    await db.close();
  });

  test('invalid stored values fall back instead of becoming 0', () async {
    final db = await open();
    for (final bad in ['0', '-5', 'abc', '']) {
      await db.insert('settings', {
        'key': 'minimum_fare_paise',
        'value': bad,
      }, conflictAlgorithm: ConflictAlgorithm.replace);
      await db.insert('settings', {
        'key': 'minimum_fare',
        'value': bad,
      }, conflictAlgorithm: ConflictAlgorithm.replace);
      final loaded = await SqliteSettingsRepository(db).load();
      expect(loaded.minimumFare, AppSettings.defaultMinimumFare, reason: bad);
    }
    await db.close();
  });

  test('a saved minimum survives the v7 database reopen unchanged', () async {
    var db = await open();
    await SqliteSettingsRepository(db).save(const AppSettings(minimumFare: 42));
    final version = await db.getVersion();
    await db.close();
    db = await open();
    expect(await db.getVersion(), version);
    expect((await SqliteSettingsRepository(db).load()).minimumFare, 42);
    await db.close();
  });
}
