import 'dart:io';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/dependencies.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/monitoring_state.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/history_action.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/settings_page.dart';
import 'package:shyblack_smart_ride_accepter/features/user_guide/user_guide_content.dart';
import 'package:shyblack_smart_ride_accepter/features/user_guide/user_guide_page.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// The in-app user guide must keep up with the app: every status label the
/// app can show and every Settings entry has a guide entry (UNIT).
void main() {
  final titles = {
    for (final s in userGuide)
      for (final e in s.entries) e.title,
  };
  final allText = [
    for (final s in userGuide)
      for (final e in s.entries) '${e.title} ${e.what} ${e.when} ${e.where}',
  ].join('\n');

  test('every monitoring status label is explained', () {
    for (final c in MonitoringCapability.values) {
      if (c == MonitoringCapability.unknown) continue; // shows no label
      expect(titles, contains(c.label), reason: 'MonitoringCapability.$c');
    }
    for (final s in MonitoringStatus.values) {
      expect(titles, contains(s.label), reason: 'MonitoringStatus.$s');
    }
  });

  test('every History outcome, action and eligibility label is explained', () {
    for (final o in OfferOutcome.values) {
      expect(titles, contains(o.label), reason: 'OfferOutcome.$o');
    }
    for (final a in HistoryAction.values) {
      if (a == HistoryAction.none) continue; // empty label
      expect(titles, contains(a.label), reason: 'HistoryAction.$a');
    }
    for (final e in Eligibility.values) {
      expect(titles, contains(e.label), reason: 'Eligibility.$e');
    }
    expect(
      titles,
      contains('Auto-accept unavailable — authorization required'),
    );
  });

  test('every Settings entry is covered by the guide', () {
    final source = File(
      'lib/features/settings/settings_page.dart',
    ).readAsStringSync();
    // Titles of the setting tiles themselves (not headers or subtitles).
    final settingTitles =
        RegExp(
              r"_(?:Nav|Switch|Info)Tile\(\s*(?:key: const Key\('[^']*'\),\s*)?"
              r"icon: [^,]+,\s*title: '([^']+)'",
            )
            .allMatches(source)
            .map((m) => m.group(1)!)
            // Admin-only and the guide's own entry.
            .where((t) => t != 'User management (admin)' && t != 'User guide')
            .toSet();
    expect(settingTitles.length, greaterThan(15));
    for (final t in settingTitles) {
      expect(allText, contains(t), reason: 'Settings entry "$t"');
    }
    // Dashboard counts.
    for (final t in [
      'Detected',
      'Rejected',
      'Eligible',
      'Tap sent',
      'Accepted',
      'Result unknown',
    ]) {
      expect(titles, contains(t));
    }
  });

  test('setup covers permissions, accessibility and auto-accept in order', () {
    final setup = userGuide.first.entries.map((e) => e.title).toList();
    final a11y = setup.indexWhere((t) => t.contains('accessibility'));
    final start = setup.indexWhere((t) => t.contains('Start monitoring'));
    final auto = setup.indexWhere(
      (t) => t.contains('auto-accept') || t.contains('automatic acceptance'),
    );
    expect(a11y, greaterThanOrEqualTo(0));
    expect(start, greaterThan(a11y));
    expect(auto, greaterThan(start));
  });

  testWidgets('guide search finds pickup distance and hides the rest', (
    tester,
  ) async {
    await tester.pumpWidget(const MaterialApp(home: UserGuidePage()));
    await tester.enterText(
      find.byKey(const Key('user-guide-search')),
      'farthest you are willing',
    );
    await tester.pumpAndSettle();
    expect(find.text('Pickup distance'), findsOneWidget);
    expect(find.text('Clear ride history'), findsNothing);

    await tester.enterText(
      find.byKey(const Key('user-guide-search')),
      'zzzz-no-match',
    );
    await tester.pumpAndSettle();
    expect(find.text('Nothing found'), findsOneWidget);
  });

  setUpAll(sqfliteFfiInit);

  testWidgets('Settings opens the user guide', (tester) async {
    debugDefaultTargetPlatformOverride = TargetPlatform.linux;
    final dir = (await tester.runAsync(
      () => Directory.systemTemp.createTemp('shyblack-guide'),
    ))!;
    final db = (await tester.runAsync(
      () => AppDatabase.open(
        databasePath: '${dir.path}/g.db',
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
          overrides: [databaseProvider.overrideWith((ref) async => db)],
          child: const MaterialApp(home: SettingsPage()),
        ),
      );
      await settle();
      final entry = find.byKey(const Key('user-guide-entry'));
      expect(entry, findsOneWidget);
      await tester.tap(entry);
      await settle();
      expect(find.byType(UserGuidePage), findsOneWidget);
      expect(find.text('How to use ShyBlack'), findsOneWidget);
    } finally {
      await tester.pumpWidget(const SizedBox());
      await tester.runAsync(() => db.close());
      debugDefaultTargetPlatformOverride = null;
    }
  });
}
