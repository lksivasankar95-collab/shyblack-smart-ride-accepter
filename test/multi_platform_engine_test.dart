import 'dart:io';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/domain/repositories/ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/features/action_capabilities/action_capabilities.dart';
import 'package:shyblack_smart_ride_accepter/features/action_capabilities/action_capabilities_page.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Multi-platform engine (2026-12-19). UNIT: in-memory / temp-file SQLite
/// and a mocked MethodChannel; no device, no ride app.
void main() {
  setUpAll(sqfliteFfiInit);

  RideOffer offer(String id, AcceptanceState state, {DateTime? at}) =>
      RideOffer(
        id: id,
        platform: RidePlatform.rapido,
        fare: 80,
        detectedAt: at ?? DateTime(2026, 12, 19, 8),
        eligibility: Eligibility.eligible,
        confidence: 0.9,
        fingerprint: 'rapido|80|$id',
        acceptanceState: state,
      );

  group('v9 migration', () {
    test(
      'v8 database gains the three history tables; rows untouched',
      () async {
        final dir = await Directory.systemTemp.createTemp('shyblack-v9');
        final path = '${dir.path}/v8.db';
        final v8 = await databaseFactoryFfi.openDatabase(
          path,
          options: OpenDatabaseOptions(
            version: 8,
            onCreate: (db, v) async {
              await AppDatabase.createSchema(db, v);
              for (final t in [
                'acceptance_events',
                'action_attempts',
                'action_provider_diagnostics',
              ]) {
                await db.execute('DROP TABLE $t');
              }
            },
          ),
        );
        await SqliteRideOfferRepository(
          v8,
        ).insert(offer('keep', AcceptanceState.acceptedConfirmed));
        await v8.close();

        final db = await AppDatabase.open(
          databasePath: path,
          factory: databaseFactoryFfi,
        );
        final tables = (await db.rawQuery(
          "SELECT name FROM sqlite_master WHERE type IN ('table','index')",
        )).map((r) => r['name']).toSet();
        expect(
          tables,
          containsAll([
            'acceptance_events',
            'action_attempts',
            'action_provider_diagnostics',
            'idx_acceptance_events_offer',
            'idx_action_attempts_offer',
            'idx_provider_diag_checked',
          ]),
        );
        final kept = await SqliteRideOfferRepository(db).query();
        expect(kept.single.acceptanceState, AcceptanceState.acceptedConfirmed);
        expect(await db.getVersion(), 9);
        await db.close();
        await dir.delete(recursive: true);
      },
    );
  });

  group('history and restart safety', () {
    late Database db;
    late SqliteRideOfferRepository repo;

    setUp(() async {
      db = await AppDatabase.open(
        databasePath: inMemoryDatabasePath,
        factory: databaseFactoryFfi,
      );
      repo = SqliteRideOfferRepository(db);
    });
    tearDown(() => db.close());

    test('native transitions append acceptance events and attempts', () async {
      await repo.insert(offer('a', AcceptanceState.acceptanceAuthorized));
      for (final s in [
        AcceptanceState.acceptancePending,
        AcceptanceState.actionAttempted,
        AcceptanceState.actionExecuted,
        AcceptanceState.acceptedConfirmed,
      ]) {
        expect(
          await repo.applyNativeState(
            id: 'a',
            state: s,
            detail: const OutcomeEvidence(actionMethod: 'node_click'),
          ),
          NativeStateApplyResult.applied,
        );
      }
      final events = await db.query(
        'acceptance_events',
        where: 'offer_id = ?',
        whereArgs: ['a'],
        orderBy: 'id',
      );
      expect(events.map((e) => e['to_state']), [
        'acceptancePending',
        'actionAttempted',
        'actionExecuted',
        'acceptedConfirmed',
      ]);
      final attempts = await db.query('action_attempts', orderBy: 'id');
      expect(attempts.length, 2);
      expect(attempts.every((a) => a['provider'] == 'accessibility'), isTrue);
      expect(attempts.first['method'], 'node_click');
    });

    test('ignored (backward) transition writes no history', () async {
      await repo.insert(offer('b', AcceptanceState.acceptanceFailed));
      expect(
        await repo.applyNativeState(
          id: 'b',
          state: AcceptanceState.actionExecuted,
        ),
        isNot(NativeStateApplyResult.applied),
      );
      expect(await db.query('acceptance_events'), isEmpty);
    });

    test(
      'reopening never rewrites pending rows and never yields accepted',
      () async {
        final dir = await Directory.systemTemp.createTemp('shyblack-reopen');
        final path = '${dir.path}/r.db';
        var file = await AppDatabase.open(
          databasePath: path,
          factory: databaseFactoryFfi,
        );
        const pending = [
          AcceptanceState.acceptanceAuthorized,
          AcceptanceState.acceptancePending,
          AcceptanceState.actionAttempted,
          AcceptanceState.actionExecuted,
        ];
        final old = DateTime(2026, 12, 1, 8);
        for (final s in pending) {
          await SqliteRideOfferRepository(
            file,
          ).insert(offer(s.name, s, at: old));
        }
        await file.close();
        file = await AppDatabase.open(
          databasePath: path,
          factory: databaseFactoryFfi,
        );
        final r = SqliteRideOfferRepository(file);
        final byId = {for (final o in await r.query()) o.id: o.acceptanceState};
        for (final s in pending) {
          expect(byId[s.name], s, reason: 'history must be preserved');
        }
        expect(byId.values, isNot(contains(AcceptanceState.acceptedConfirmed)));
        // A native outcome queued while the UI was closed still applies.
        expect(
          await r.applyNativeState(
            id: 'acceptanceAuthorized',
            state: AcceptanceState.actionBlocked,
          ),
          NativeStateApplyResult.applied,
        );
        // Confirmation can never jump straight from a pending request.
        expect(
          await r.applyNativeState(
            id: 'acceptancePending',
            state: AcceptanceState.acceptedConfirmed,
          ),
          isNot(NativeStateApplyResult.applied),
        );
        await file.close();
        await dir.delete(recursive: true);
      },
    );
  });

  group('local retention covers v9 history', () {
    late Database db;
    late SqliteRideOfferRepository repo;
    final t0 = DateTime(2026, 12, 1);

    setUp(() async {
      db = await AppDatabase.open(
        databasePath: inMemoryDatabasePath,
        factory: databaseFactoryFfi,
      );
      repo = SqliteRideOfferRepository(db);
      for (final (id, at) in [
        ('old', t0),
        ('new', t0.add(const Duration(days: 40))),
      ]) {
        final ms = at.millisecondsSinceEpoch;
        await db.insert('acceptance_events', {
          'offer_id': id,
          'to_state': 'actionExecuted',
          'source': 'native',
          'at': ms,
        });
        await db.insert('action_attempts', {
          'offer_id': id,
          'provider': 'accessibility',
          'result': 'actionExecuted',
          'at': ms,
        });
        await db.insert('action_provider_diagnostics', {
          'checked_at': ms,
          'provider': 'shizuku',
          'status': 'NOT_INSTALLED',
        });
      }
    });
    tearDown(() => db.close());

    Future<List<int>> counts() async => [
      for (final t in [
        'acceptance_events',
        'action_attempts',
        'action_provider_diagnostics',
      ])
        (await db.rawQuery('SELECT COUNT(*) AS c FROM $t')).single['c']! as int,
    ];

    test('30-day retention deletes old history rows only', () async {
      await repo.applyRetention(
        deleteBefore: t0.add(const Duration(days: 10)),
        redactBefore: t0.add(const Duration(days: 33)),
      );
      expect(await counts(), [1, 1, 1]);
      expect((await db.query('acceptance_events')).single['offer_id'], 'new');
    });

    test('deleteOlderThan covers history rows', () async {
      await repo.deleteOlderThan(t0.add(const Duration(days: 10)));
      expect(await counts(), [1, 1, 1]);
    });

    test('clearing history clears every ride-related table', () async {
      await repo.clear();
      expect(await counts(), [0, 0, 0]);
    });
  });

  group('capability model', () {
    test('unknown status is NOT_VERIFIED, never supported', () {
      expect(CapabilityStatus.fromWire('bogus'), CapabilityStatus.notVerified);
      expect(CapabilityStatus.fromWire(null), CapabilityStatus.notVerified);
      expect(
        ActionProviderPreference.fromWire('x'),
        ActionProviderPreference.automatic,
      );
    });

    test('provider diagnostics are appended to SQLite', () async {
      final db = await AppDatabase.open(
        databasePath: inMemoryDatabasePath,
        factory: databaseFactoryFfi,
      );
      await recordProviderDiagnostics(
        db,
        ActionCapabilities.fromMap(_nativeMap),
      );
      final rows = await db.query('action_provider_diagnostics', orderBy: 'id');
      expect(rows.map((r) => r['status']), [
        'SUPPORTED',
        'NOT_INSTALLED',
        'NOT_AUTHORIZED',
      ]);
      await db.close();
    });

    test('parses native map', () {
      final caps = ActionCapabilities.fromMap(_nativeMap);
      expect(caps.sdkInt, 37);
      expect(caps.activeProvider, 'accessibility');
      expect(caps.providers.map((p) => p.status), [
        CapabilityStatus.supported,
        CapabilityStatus.notInstalled,
        CapabilityStatus.notAuthorized,
      ]);
      expect(caps.platforms.last.packages, isEmpty);
    });
  });

  testWidgets('diagnostics page shows statuses; injection providers disabled', (
    tester,
  ) async {
    const channel = MethodChannel('com.shyblack.ride/control');
    final calls = <MethodCall>[];
    final recorded = <ActionCapabilities>[];
    tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(channel, (
      call,
    ) async {
      calls.add(call);
      if (call.method == 'getActionCapabilities') return _nativeMap;
      return (call.arguments as Map)['preference'];
    });
    addTearDown(
      () => tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
        channel,
        null,
      ),
    );
    tester.view.physicalSize = const Size(1080, 4000);
    tester.view.devicePixelRatio = 1;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          actionDiagnosticsSinkProvider.overrideWithValue((caps) async {
            recorded.add(caps);
          }),
        ],
        child: const MaterialApp(home: ActionCapabilitiesPage()),
      ),
    );
    await tester.pumpAndSettle();
    expect(recorded, isNotEmpty);
    expect(find.text('SUPPORTED'), findsOneWidget);
    expect(find.text('NOT_INSTALLED'), findsOneWidget);
    expect(find.text('NOT_AUTHORIZED'), findsOneWidget);

    final shizuku = tester.widget<RadioListTile<ActionProviderPreference>>(
      find.byKey(const ValueKey('pref-shizuku')),
    );
    expect(shizuku.enabled, isFalse);
    final privileged = tester.widget<RadioListTile<ActionProviderPreference>>(
      find.byKey(const ValueKey('pref-privilegedInput')),
    );
    expect(privileged.enabled, isFalse);

    await tester.tap(find.byKey(const ValueKey('pref-manualOnly')));
    await tester.pumpAndSettle();
    expect(
      calls
          .where((c) => c.method == 'setActionProviderPreference')
          .single
          .arguments,
      {'preference': 'manualOnly'},
    );
  });
}

const Map<Object?, Object?> _nativeMap = {
  'androidRelease': '17',
  'sdkInt': 37,
  'preference': 'automatic',
  'activeProvider': 'accessibility',
  'activeReason': 'automatic_accessibility',
  'providers': [
    {
      'provider': 'accessibility',
      'status': 'SUPPORTED',
      'reason': 'accessibility_gesture_available',
    },
    {
      'provider': 'shizuku',
      'status': 'NOT_INSTALLED',
      'reason': 'shizuku_manager_not_installed',
    },
    {
      'provider': 'privilegedInput',
      'status': 'NOT_AUTHORIZED',
      'reason': 'inject_events_not_granted_platform_signature_required',
    },
  ],
  'lastSelection': {'provider': null, 'reason': null, 'at': null},
  'platforms': [
    {
      'displayName': 'Rapido',
      'level': 'DETECTION_AND_ACTION',
      'packages': ['com.rapido.rider'],
      'note': 'detection_verified_real_device',
    },
    {
      'displayName': 'Jugnoo',
      'level': 'NOT_VERIFIED',
      'packages': <String>[],
      'note': 'driver_app_not_installed_on_test_device',
    },
  ],
};
