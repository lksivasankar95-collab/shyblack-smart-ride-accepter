import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/dependencies.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/settings_page.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/entitlement_bridge.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// REAL DEVICE report 2026-12-17: "subscription paid but not synced". The
/// signed token lives 60 s and is renewed in the background only while auto
/// accept is ON, so after an update (auto accept forced OFF) the stored token
/// has expired by the time the driver flips the switch. The switch must fetch
/// a fresh token before it checks the native gate. WIDGET; no platform action.
class _Gate implements EntitlementBridge {
  bool valid = false;
  int statusReads = 0;

  NativeEntitlementStatus get _s => NativeEntitlementStatus(
    valid: valid,
    reason: valid ? 'VALID' : 'EXPIRED',
    configured: true,
    sessionRevoked: false,
  );

  @override
  Future<NativeEntitlementStatus> getStatus() async {
    statusReads++;
    return _s;
  }

  @override
  Future<void> setSession(String sessionId, String uid) async {}
  @override
  Future<NativeEntitlementStatus> applyResult(EntitlementResult r) async => _s;
  @override
  Future<void> clear() async {}
}

/// Stands in for the server round trip: a paid account gets a fresh token.
class _PaidServer extends SubscriptionStatusController {
  _PaidServer(this.gate, {required this.paid});
  final _Gate gate;
  final bool paid;
  int refreshes = 0;

  @override
  Future<SubscriptionStatus?> build() async => null;

  @override
  Future<void> refresh() async {
    refreshes++;
    if (paid) gate.valid = true;
  }
}

Future<void> _run(
  WidgetTester tester, {
  required bool paid,
  required void Function(_Gate gate, _PaidServer server) verify,
}) async {
  debugDefaultTargetPlatformOverride = TargetPlatform.linux;
  final dir = (await tester.runAsync(
    () => Directory.systemTemp.createTemp('shyblack-fresh-token'),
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

  final gate = _Gate();
  late _PaidServer server;
  try {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          databaseProvider.overrideWith((ref) async => db),
          entitlementBridgeProvider.overrideWithValue(gate),
          subscriptionStatusProvider.overrideWith(
            () => server = _PaidServer(gate, paid: paid),
          ),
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
    verify(gate, server);
  } finally {
    await tester.pumpWidget(const SizedBox());
    await tester.runAsync(db.close);
    await tester.runAsync(() => dir.delete(recursive: true));
    debugDefaultTargetPlatformOverride = null;
  }
}

void main() {
  setUpAll(sqfliteFfiInit);

  testWidgets(
    'paid account with an expired token: switch fetches a fresh one',
    (tester) async {
      await _run(
        tester,
        paid: true,
        verify: (gate, server) {
          expect(server.refreshes, 1);
          expect(find.text('Subscription required'), findsNothing);
          expect(find.text('Enable automatic acceptance?'), findsOneWidget);
        },
      );
    },
  );

  testWidgets('unpaid account stays blocked after the fresh fetch', (
    tester,
  ) async {
    await _run(
      tester,
      paid: false,
      verify: (gate, server) {
        expect(server.refreshes, 1);
        expect(find.text('Subscription required'), findsOneWidget);
        expect(find.text('Enable automatic acceptance?'), findsNothing);
      },
    );
  });
}
