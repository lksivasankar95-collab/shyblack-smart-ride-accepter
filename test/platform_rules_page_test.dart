import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/providers.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/platform_rules/platform_rules_page.dart';

/// Owner request 2026-12-17 (WIDGET): own minimum fare / pickup km per
/// platform. The fake follows the native rule: null = global (₹100, 2 km).
class _FakeNative extends NativeBridge {
  final rules = <String, (int?, double?)>{
    'rapido': (null, null),
    'uber': (null, null),
    'ola': (null, null),
  };
  final saves = <(String, int?, double?)>[];

  @override
  Future<List<PlatformRuleState>> getPlatformRules() async => [
    for (final e in rules.entries)
      PlatformRuleState(
        platform: e.key,
        label: e.key[0].toUpperCase() + e.key.substring(1),
        minimumFarePaise: e.value.$1,
        maxPickupDistanceKm: e.value.$2,
        effectiveMinimumFarePaise: e.value.$1 ?? 10000,
        effectiveMaxPickupDistanceKm: e.value.$2 ?? 2,
      ),
  ];

  @override
  Future<bool> setPlatformRule({
    required String platform,
    int? minimumFarePaise,
    double? maxPickupDistanceKm,
  }) async {
    saves.add((platform, minimumFarePaise, maxPickupDistanceKm));
    rules[platform] = (minimumFarePaise, maxPickupDistanceKm);
    return true;
  }
}

Future<_FakeNative> _pump(WidgetTester tester) async {
  final native = _FakeNative();
  await tester.pumpWidget(
    ProviderScope(
      overrides: [nativeBridgeProvider.overrideWithValue(native)],
      child: const MaterialApp(home: PlatformRulesPage()),
    ),
  );
  await tester.pumpAndSettle();
  return native;
}

String _summary(WidgetTester tester, String p) =>
    tester.widget<Text>(find.byKey(Key('platform-rule-$p-summary'))).data!;

void main() {
  testWidgets('one card per actionable platform, using main settings', (
    tester,
  ) async {
    await _pump(tester);
    for (final p in ['rapido', 'uber', 'ola']) {
      expect(find.byKey(Key('platform-rule-$p')), findsOneWidget);
    }
    expect(
      _summary(tester, 'rapido'),
      'Now: min ₹100 · pickup up to 2 km (main settings)',
    );
    expect(find.byKey(const Key('platform-rule-porter')), findsNothing);
  });

  testWidgets('saves Rapido fare and km without touching Uber', (tester) async {
    final native = await _pump(tester);
    await tester.enterText(
      find.byKey(const Key('platform-rule-rapido-fare')),
      '70',
    );
    await tester.enterText(
      find.byKey(const Key('platform-rule-rapido-km')),
      '3.5',
    );
    await tester.tap(find.byKey(const Key('platform-rule-rapido-save')));
    await tester.pumpAndSettle();
    expect(native.saves, [('rapido', 7000, 3.5)]);
    expect(_summary(tester, 'rapido'), 'Now: min ₹70 · pickup up to 3.5 km');
    expect(
      _summary(tester, 'uber'),
      'Now: min ₹100 · pickup up to 2 km (main settings)',
    );
  });

  testWidgets('an empty box keeps the main setting for that field', (
    tester,
  ) async {
    final native = await _pump(tester);
    await tester.enterText(
      find.byKey(const Key('platform-rule-ola-fare')),
      '120',
    );
    await tester.ensureVisible(find.byKey(const Key('platform-rule-ola-save')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('platform-rule-ola-save')));
    await tester.pumpAndSettle();
    expect(native.saves, [('ola', 12000, null)]);
  });

  testWidgets('refuses out-of-range km and zero fare', (tester) async {
    final native = await _pump(tester);
    await tester.enterText(
      find.byKey(const Key('platform-rule-uber-km')),
      '80',
    );
    await tester.enterText(
      find.byKey(const Key('platform-rule-uber-fare')),
      '0',
    );
    await tester.tap(find.byKey(const Key('platform-rule-uber-save')));
    await tester.pumpAndSettle();
    expect(native.saves, isEmpty);
    expect(find.text('Enter 0 to 10 km.'), findsOneWidget);
    expect(find.text('Enter ₹30 to ₹5,000.'), findsOneWidget);
  });

  testWidgets('1.0.51 ranges: ₹30–5,000 and 0–10 km', (tester) async {
    final native = await _pump(tester);
    for (final (fare, km) in [('29', '2'), ('5001', '2'), ('100', '10.5')]) {
      await tester.enterText(
        find.byKey(const Key('platform-rule-uber-fare')),
        fare,
      );
      await tester.enterText(
        find.byKey(const Key('platform-rule-uber-km')),
        km,
      );
      await tester.tap(find.byKey(const Key('platform-rule-uber-save')));
      await tester.pumpAndSettle();
    }
    expect(native.saves, isEmpty);
    await tester.enterText(
      find.byKey(const Key('platform-rule-uber-fare')),
      '5000',
    );
    await tester.enterText(find.byKey(const Key('platform-rule-uber-km')), '0');
    await tester.tap(find.byKey(const Key('platform-rule-uber-save')));
    await tester.pumpAndSettle();
    expect(native.saves, [('uber', 500000, 0.0)]);
  });

  testWidgets('USE MAIN clears the platform rule', (tester) async {
    final native = await _pump(tester);
    native.rules['uber'] = (9000, 4);
    await tester.pumpWidget(const SizedBox());
    await _pumpWith(tester, native);
    await tester.tap(find.byKey(const Key('platform-rule-uber-clear')));
    await tester.pumpAndSettle();
    expect(native.saves, [('uber', null, null)]);
    expect(
      _summary(tester, 'uber'),
      'Now: min ₹100 · pickup up to 2 km (main settings)',
    );
  });

  test('km text hides float noise', () {
    expect(formatPickupKm(2.299999952316284), '2.3');
    expect(formatPickupKm(1.2000000476837158), '1.2');
    expect(formatPickupKm(2.0), '2');
    expect(formatPickupKm(3.25), '3.25');
    expect(formatPickupKm(10.0), '10');
  });

  test('Namma Yatri and inDrive are prototypes with exact packages', () {
    expect(RidePlatform.nammayatri.captureOnly, isFalse);
    expect(RidePlatform.indrive.captureOnly, isFalse);
    expect(RidePlatform.nammayatri.isPrototype, isTrue);
    expect(RidePlatform.indrive.isPrototype, isTrue);
    expect(RidePlatform.rapido.isPrototype, isFalse);
    expect(
      PlatformRegistry.fromPackageName('in.juspay.nammayatripartner'),
      RidePlatform.nammayatri,
    );
    expect(
      PlatformRegistry.fromPackageName('sinet.startup.inDriver'),
      RidePlatform.indrive,
    );
    expect(RidePlatform.indrive.packageName, 'sinet.startup.inDriver');
  });
}

Future<void> _pumpWith(WidgetTester tester, _FakeNative native) async {
  await tester.pumpWidget(
    ProviderScope(
      overrides: [nativeBridgeProvider.overrideWithValue(native)],
      child: const MaterialApp(home: PlatformRulesPage()),
    ),
  );
  await tester.pumpAndSettle();
}
