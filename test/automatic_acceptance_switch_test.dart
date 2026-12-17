import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/dependencies.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/settings_page.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/entitlement_bridge.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Owner correction 2026-12-12: exactly one auto-accept setting (the
/// original automatic_acceptance_enabled flag), manually switchable, and
/// honest that execution is BLOCKED. Widget test; no platform action.
/// Native entitlement gate stand-in: [valid] is what the Kotlin gate would
/// report for a server-signed subscription token.
class _Gate implements EntitlementBridge {
  _Gate({required this.valid});
  final bool valid;

  NativeEntitlementStatus get _s => NativeEntitlementStatus(
    valid: valid,
    reason: valid ? 'VALID' : 'NO_TOKEN',
    configured: true,
    sessionRevoked: false,
  );

  @override
  Future<NativeEntitlementStatus> getStatus() async => _s;
  @override
  Future<void> setSession(String sessionId, String uid) async {}
  @override
  Future<NativeEntitlementStatus> applyResult(EntitlementResult r) async => _s;
  @override
  Future<void> clear() async {}
}

void main() {
  setUpAll(sqfliteFfiInit);

  testWidgets('one editable Automatic acceptance switch on the original flag', (
    tester,
  ) async {
    debugDefaultTargetPlatformOverride = TargetPlatform.linux;
    final dir = (await tester.runAsync(
      () => Directory.systemTemp.createTemp('shyblack-switch'),
    ))!;
    final db = (await tester.runAsync(
      () => AppDatabase.open(
        databasePath: '${dir.path}/s.db',
        factory: databaseFactoryFfi,
      ),
    ))!;
    Future<void> settle() async {
      for (var i = 0; i < 30; i++) {
        await tester.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 20)),
        );
        await tester.pump();
      }
    }

    Future<String?> stored() async {
      final rows = (await tester.runAsync(
        () => db.query(
          'settings',
          where: 'key = ?',
          whereArgs: ['automatic_acceptance_enabled'],
        ),
      ))!;
      return rows.isEmpty ? null : rows.single['value'] as String;
    }

    try {
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            databaseProvider.overrideWith((ref) async => db),
            // Subscribed: the server-verified entitlement is valid.
            entitlementBridgeProvider.overrideWithValue(_Gate(valid: true)),
          ],
          child: const MaterialApp(home: SettingsPage()),
        ),
      );
      await settle();

      final tile = find.byKey(const Key('automatic-acceptance'));
      await tester.scrollUntilVisible(
        tile,
        200,
        scrollable: find.byType(Scrollable).first,
      );
      // Exactly one auto-accept setting in the UI.
      expect(find.textContaining('acceptance'), findsWidgets);
      expect(find.textContaining('auto-accept'), findsNothing);
      expect(find.text('Automatic acceptance'), findsOneWidget);
      final toggle = find.descendant(of: tile, matching: find.byType(Switch));
      expect(tester.widget<Switch>(toggle).onChanged, isNotNull);
      expect(tester.widget<Switch>(toggle).value, isFalse);

      // ON goes through the confirmation dialog.
      tester.widget<Switch>(toggle).onChanged!(true);
      await settle();
      expect(find.text('Enable automatic acceptance?'), findsOneWidget);
      await tester.tap(find.text('ENABLE'));
      await settle();
      expect(tester.widget<Switch>(toggle).value, isTrue);
      expect(await stored(), 'true');
      expect(
        find.descendant(
          of: tile,
          matching: find.textContaining('Execution BLOCKED'),
        ),
        // Gate re-enabled 2026-12-13: the BLOCKED note is gone.
        findsNothing,
      );
      expect(
        find.descendant(
          of: tile,
          matching: find.text('Accept eligible offers automatically'),
        ),
        findsOneWidget,
      );
      final reloaded = (await tester.runAsync(
        () => SqliteSettingsRepository(db).load(),
      ))!;
      expect(reloaded.automaticAcceptanceEnabled, isTrue);

      // OFF applies immediately.
      tester.widget<Switch>(toggle).onChanged!(false);
      await settle();
      expect(tester.widget<Switch>(toggle).value, isFalse);
      expect(await stored(), 'false');
    } finally {
      await tester.pumpWidget(const SizedBox());
      await tester.runAsync(db.close);
      await tester.runAsync(() => dir.delete(recursive: true));
      debugDefaultTargetPlatformOverride = null;
    }
  });

  testWidgets('without an active subscription the switch cannot be turned ON', (
    tester,
  ) async {
    debugDefaultTargetPlatformOverride = TargetPlatform.linux;
    final dir = (await tester.runAsync(
      () => Directory.systemTemp.createTemp('shyblack-switch-gate'),
    ))!;
    final db = (await tester.runAsync(
      () => AppDatabase.open(
        databasePath: '${dir.path}/s.db',
        factory: databaseFactoryFfi,
      ),
    ))!;
    Future<void> settle() async {
      for (var i = 0; i < 30; i++) {
        await tester.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 20)),
        );
        await tester.pump();
      }
    }

    try {
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            databaseProvider.overrideWith((ref) async => db),
            entitlementBridgeProvider.overrideWithValue(_Gate(valid: false)),
          ],
          child: const MaterialApp(home: SettingsPage()),
        ),
      );
      await settle();
      final tile = find.byKey(const Key('automatic-acceptance'));
      await tester.scrollUntilVisible(
        tile,
        200,
        scrollable: find.byType(Scrollable).first,
      );
      final toggle = find.descendant(of: tile, matching: find.byType(Switch));

      tester.widget<Switch>(toggle).onChanged!(true);
      await settle();
      expect(find.text('Subscription required'), findsOneWidget);
      expect(find.text('Enable automatic acceptance?'), findsNothing);
      await tester.tap(find.text('NOT NOW'));
      await settle();
      expect(tester.widget<Switch>(toggle).value, isFalse);
      final reloaded = (await tester.runAsync(
        () => SqliteSettingsRepository(db).load(),
      ))!;
      expect(reloaded.automaticAcceptanceEnabled, isFalse);
    } finally {
      await tester.pumpWidget(const SizedBox());
      await tester.runAsync(db.close);
      await tester.runAsync(() => dir.delete(recursive: true));
      debugDefaultTargetPlatformOverride = null;
    }
  });

  testWidgets('switch saved ON without a verified subscription says Blocked', (
    tester,
  ) async {
    debugDefaultTargetPlatformOverride = TargetPlatform.linux;
    final dir = (await tester.runAsync(
      () => Directory.systemTemp.createTemp('shyblack-switch-blocked'),
    ))!;
    final db = (await tester.runAsync(
      () => AppDatabase.open(
        databasePath: '${dir.path}/s.db',
        factory: databaseFactoryFfi,
      ),
    ))!;
    Future<void> settle() async {
      for (var i = 0; i < 30; i++) {
        await tester.runAsync(
          () => Future<void>.delayed(const Duration(milliseconds: 20)),
        );
        await tester.pump();
      }
    }

    try {
      // As on the phone after the update: the old build saved the switch ON.
      final repo = SqliteSettingsRepository(db);
      await tester.runAsync(() async {
        final current = await repo.load();
        await repo.save(current.copyWith(automaticAcceptanceEnabled: true));
      });
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            databaseProvider.overrideWith((ref) async => db),
            entitlementBridgeProvider.overrideWithValue(_Gate(valid: false)),
          ],
          child: const MaterialApp(home: SettingsPage()),
        ),
      );
      await settle();
      final tile = find.byKey(const Key('automatic-acceptance'));
      await tester.scrollUntilVisible(
        tile,
        200,
        scrollable: find.byType(Scrollable).first,
      );
      expect(
        find.descendant(
          of: tile,
          matching: find.text(
            'Switch ON · Blocked — subscription verification required',
          ),
        ),
        findsOneWidget,
      );
      expect(
        find.descendant(
          of: tile,
          matching: find.text('Accept eligible offers automatically'),
        ),
        findsNothing,
      );
    } finally {
      await tester.pumpWidget(const SizedBox());
      await tester.runAsync(db.close);
      await tester.runAsync(() => dir.delete(recursive: true));
      debugDefaultTargetPlatformOverride = null;
    }
  });
}
