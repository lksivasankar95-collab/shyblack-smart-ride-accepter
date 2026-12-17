import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/providers.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/accept_delay_tile.dart';

/// Owner request 2026-12-17 (WIDGET): a typed 0–1000 ms wait before the
/// automatic accept tap. No platform action.
class _FakeNative extends NativeBridge {
  _FakeNative(this.stored);
  int stored;
  final saves = <int>[];

  @override
  Future<int> getAcceptDelayMs() async => stored;

  @override
  Future<int> setAcceptDelayMs(int ms) async {
    saves.add(ms);
    stored = ms.clamp(0, 1000);
    return stored;
  }
}

Future<_FakeNative> _pump(WidgetTester tester, int stored) async {
  final native = _FakeNative(stored);
  await tester.pumpWidget(
    ProviderScope(
      overrides: [nativeBridgeProvider.overrideWithValue(native)],
      child: const MaterialApp(home: Scaffold(body: AcceptDelayTile())),
    ),
  );
  await tester.pumpAndSettle();
  return native;
}

void main() {
  testWidgets('loads the stored delay', (tester) async {
    await _pump(tester, 250);
    expect(find.text('250'), findsOneWidget);
    expect(find.text('Waits 250 ms, then taps Accept'), findsOneWidget);
  });

  testWidgets('zero means tap immediately', (tester) async {
    await _pump(tester, 0);
    expect(find.text('Taps Accept immediately (0 ms)'), findsOneWidget);
  });

  testWidgets('saves a typed value in range', (tester) async {
    final native = await _pump(tester, 0);
    await tester.enterText(find.byKey(const Key('accept-delay-ms')), '600');
    await tester.tap(find.byKey(const Key('accept-delay-save')));
    await tester.pumpAndSettle();
    expect(native.saves, [600]);
    expect(find.text('Waits 600 ms, then taps Accept'), findsOneWidget);
  });

  testWidgets('refuses values above 1000 without saving', (tester) async {
    final native = await _pump(tester, 100);
    await tester.enterText(find.byKey(const Key('accept-delay-ms')), '1500');
    await tester.tap(find.byKey(const Key('accept-delay-save')));
    await tester.pumpAndSettle();
    expect(native.saves, isEmpty);
    expect(find.text('Enter 0 to 1000 ms'), findsOneWidget);
    expect(find.text('Waits 100 ms, then taps Accept'), findsOneWidget);
  });

  testWidgets('refuses an empty value', (tester) async {
    final native = await _pump(tester, 100);
    await tester.enterText(find.byKey(const Key('accept-delay-ms')), '');
    await tester.tap(find.byKey(const Key('accept-delay-save')));
    await tester.pumpAndSettle();
    expect(native.saves, isEmpty);
    expect(find.text('Enter 0 to 1000 ms'), findsOneWidget);
  });
}
