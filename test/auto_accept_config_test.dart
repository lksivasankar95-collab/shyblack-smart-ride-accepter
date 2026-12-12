import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/auto_accept_status.dart';
import 'package:shyblack_smart_ride_accepter/core/compliance.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/dependencies.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_settings/settings_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/settings_page.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Auto-accept master configuration (2026-12-12). UNIT / widget tests.
/// A preference can be ON while execution is BLOCKED; nothing here performs
/// or proves a real platform action.
void main() {
  setUpAll(sqfliteFfiInit);

  late Directory dir;
  late String path;

  setUp(() async {
    dir = await Directory.systemTemp.createTemp('shyblack-autoaccept');
    path = '${dir.path}/settings.db';
  });
  tearDown(() => dir.delete(recursive: true));

  Future<Database> open() =>
      AppDatabase.open(databasePath: path, factory: databaseFactoryFfi);

  group('configuration persistence', () {
    test('defaults: master and every platform preference OFF', () async {
      final db = await open();
      final s = await SqliteSettingsRepository(db).load();
      expect(s.automaticAcceptanceEnabled, isFalse);
      expect(s.autoAcceptPlatforms, isEmpty);
      await db.close();
    });

    for (final platform in RidePlatform.values) {
      test(
        '${platform.label} ON/OFF survives a restart and is isolated',
        () async {
          var db = await open();
          await SqliteSettingsRepository(
            db,
          ).save(AppSettings(autoAcceptPlatforms: {platform}));
          await db.close();

          db = await open(); // restart
          var s = await SqliteSettingsRepository(db).load();
          expect(s.autoAcceptPlatforms, {platform});
          for (final other in RidePlatform.values.where((p) => p != platform)) {
            expect(s.isAutoAcceptPreferred(other), isFalse);
          }

          await SqliteSettingsRepository(
            db,
          ).save(s.copyWith(autoAcceptPlatforms: const {}));
          await db.close();
          db = await open();
          s = await SqliteSettingsRepository(db).load();
          expect(s.isAutoAcceptPreferred(platform), isFalse);
          await db.close();
        },
      );
    }

    test(
      'master preference persists; legacy execution key stays gated',
      () async {
        var db = await open();
        await SqliteSettingsRepository(
          db,
        ).save(const AppSettings(automaticAcceptanceEnabled: true));
        await db.close();
        db = await open();
        expect(
          (await SqliteSettingsRepository(
            db,
          ).load()).automaticAcceptanceEnabled,
          isTrue,
        );
        final legacy = await db.query(
          'settings',
          where: 'key = ?',
          whereArgs: ['automatic_acceptance_enabled'],
        );
        expect(
          legacy.single['value'],
          kPlatformAcceptanceAuthorized.toString(),
        );
        await db.close();
      },
    );

    test(
      'a legacy opt-in from an older build is not read as a preference',
      () async {
        final db = await open();
        await db.insert('settings', {
          'key': 'automatic_acceptance_enabled',
          'value': 'true',
        });
        final s = await SqliteSettingsRepository(db).load();
        expect(s.automaticAcceptanceEnabled, isFalse);
        expect(s.autoAcceptPlatforms, isEmpty);
        await db.close();
      },
    );
  });

  group('controller (UI state source)', () {
    late ProviderContainer container;
    late Database db;

    setUp(() async {
      db = await open();
      container = ProviderContainer(
        overrides: [databaseProvider.overrideWith((ref) async => db)],
      );
      await container.read(settingsProvider.future);
    });
    tearDown(() async {
      container.dispose();
      await db.close();
    });

    test('switching one platform changes only that platform', () async {
      final c = container.read(settingsProvider.notifier);
      await c.setPlatformAutoAccept(RidePlatform.rapido, true);
      await c.setPlatformAutoAccept(RidePlatform.ola, true);
      await c.setPlatformAutoAccept(RidePlatform.rapido, false);
      final s = container.read(settingsProvider).value!;
      expect(s.autoAcceptPlatforms, {RidePlatform.ola});
      // The state shown equals what storage returns.
      final stored = await SqliteSettingsRepository(db).load();
      expect(stored.autoAcceptPlatforms, s.autoAcceptPlatforms);
    });

    test(
      'master switch is editable both ways (read-only regression)',
      () async {
        final c = container.read(settingsProvider.notifier);
        await c.setAutomaticAcceptanceEnabled(true);
        expect(
          container.read(settingsProvider).value!.automaticAcceptanceEnabled,
          isTrue,
        );
        await c.setAutomaticAcceptanceEnabled(false);
        expect(
          container.read(settingsProvider).value!.automaticAcceptanceEnabled,
          isFalse,
        );
      },
    );

    test(
      'auto-accept changes never touch platform selection or limits',
      () async {
        final c = container.read(settingsProvider.notifier);
        final before = container.read(settingsProvider).value!;
        await c.setPlatformAutoAccept(RidePlatform.uber, true);
        await c.setAutomaticAcceptanceEnabled(true);
        final after = container.read(settingsProvider).value!;
        expect(after.enabledPlatforms, before.enabledPlatforms);
        expect(after.minimumFare, before.minimumFare);
        expect(after.maxPickupDistanceKm, before.maxPickupDistanceKm);
      },
    );
  });

  group('preference versus execution', () {
    const all = {RidePlatform.rapido, RidePlatform.uber, RidePlatform.ola};
    const allOn = AppSettings(
      automaticAcceptanceEnabled: true,
      autoAcceptPlatforms: all,
    );

    test('this build: preference ON is reported as execution BLOCKED', () {
      for (final p in RidePlatform.values) {
        final status = AutoAcceptStatus.of(allOn, p);
        expect(status.preferenceOn, isTrue);
        expect(status.executionAllowed, isFalse);
        expect(status.block, AutoAcceptBlock.notAuthorized);
        expect(status.summary, contains('Execution BLOCKED'));
        expect(status.summary, contains('authorization required'));
      }
      expect(AutoAcceptStatus.anyExecutionAllowed(allOn), isFalse);
    });

    test('preference OFF is reported as OFF', () {
      final s = AutoAcceptStatus.of(const AppSettings(), RidePlatform.rapido);
      expect(s.block, AutoAcceptBlock.preferenceOff);
      expect(s.summary, startsWith('Preference OFF'));
    });

    test('each block is reported in order (hypothetical authorization)', () {
      AutoAcceptBlock block(
        AppSettings s,
        RidePlatform p, {
        bool test = false,
      }) => AutoAcceptStatus.of(s, p, authorized: true, testMode: test).block;
      expect(
        block(
          allOn.copyWith(enabledPlatforms: {RidePlatform.uber}),
          RidePlatform.rapido,
        ),
        AutoAcceptBlock.platformDisabled,
      );
      expect(
        block(
          allOn.copyWith(automaticAcceptanceEnabled: false),
          RidePlatform.rapido,
        ),
        AutoAcceptBlock.masterOff,
      );
      expect(
        block(allOn, RidePlatform.rapido, test: true),
        AutoAcceptBlock.testMode,
      );
      expect(
        block(allOn, RidePlatform.uber),
        AutoAcceptBlock.manualOnlyPlatform,
      );
      expect(block(allOn, RidePlatform.rapido), AutoAcceptBlock.none);
      expect(block(allOn, RidePlatform.ola), AutoAcceptBlock.none);
    });
  });

  testWidgets('Settings: switches are editable and show BLOCKED honestly', (
    tester,
  ) async {
    debugDefaultTargetPlatformOverride = TargetPlatform.linux;
    final db = (await tester.runAsync(open))!;
    await tester.pumpWidget(
      ProviderScope(
        overrides: [databaseProvider.overrideWith((ref) async => db)],
        child: const MaterialApp(home: SettingsPage()),
      ),
    );
    for (var i = 0; i < 20; i++) {
      await tester.runAsync(
        () => Future<void>.delayed(const Duration(milliseconds: 20)),
      );
      await tester.pump();
    }

    final rapido = find.byKey(const Key('auto-accept-rapido'));
    await tester.scrollUntilVisible(rapido, 200);
    final rapidoSwitch = find.descendant(
      of: rapido,
      matching: find.byType(Switch),
    );
    expect(tester.widget<Switch>(rapidoSwitch).onChanged, isNotNull);
    final master = find.descendant(
      of: find.byKey(const Key('auto-accept-master')),
      matching: find.byType(Switch),
    );
    expect(tester.widget<Switch>(master).onChanged, isNotNull);

    // Invoke the switch's own callback (the path a tap takes).
    tester.widget<Switch>(rapidoSwitch).onChanged!(true);
    for (var i = 0; i < 30; i++) {
      await tester.runAsync(
        () => Future<void>.delayed(const Duration(milliseconds: 20)),
      );
      await tester.pump();
    }
    expect(tester.widget<Switch>(rapidoSwitch).value, isTrue);
    expect(
      find.descendant(
        of: rapido,
        matching: find.textContaining('Preference ON'),
      ),
      findsOneWidget,
    );
    expect(
      find.descendant(
        of: rapido,
        matching: find.textContaining('Execution BLOCKED'),
      ),
      findsOneWidget,
    );
    final uberSwitch = find.descendant(
      of: find.byKey(const Key('auto-accept-uber')),
      matching: find.byType(Switch),
    );
    expect(tester.widget<Switch>(uberSwitch).value, isFalse);

    await tester.pumpWidget(const SizedBox());
    await tester.runAsync(db.close);
    debugDefaultTargetPlatformOverride = null;
  });
}
