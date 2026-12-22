import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/fast_tap/fast_tap.dart';
import 'package:shyblack_smart_ride_accepter/features/fast_tap/fast_tap_page.dart';

/// UNIT / WIDGET: fast tap switches (no device; native side mocked).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.shyblack.ride/fasttap');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  late List<MethodCall> calls;
  late Set<String> on;
  late bool premium;

  setUp(() {
    calls = [];
    on = {};
    premium = true;
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      if (call.method == 'setEnabled') {
        final args = call.arguments as Map;
        final method = args['method'] as String;
        args['enabled'] == true ? on.add(method) : on.remove(method);
      }
      return {
        'methods': {
          for (final m in FastTapMethod.values)
            m.wire: {
              'enabled': on.contains(m.wire),
              'status': on.contains(m.wire) ? 'not_connected' : 'off',
            },
        },
        'active': null,
        'automatic': true,
        'developerOptions': false,
        'wirelessDebugging': null,
        'premium': premium,
        'supported': true,
        'complianceAuthorized': true,
      };
    });
  });

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> pumpPage(WidgetTester tester) async {
    tester.view.physicalSize = const Size(1080, 6000);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      const ProviderScope(child: MaterialApp(home: FastTapPage())),
    );
    await tester.pumpAndSettle();
  }

  SwitchListTile tile(WidgetTester tester, FastTapMethod m) =>
      tester.widget<SwitchListTile>(find.byKey(Key('fasttap-${m.wire}')));

  test('unknown values never read as on or connected', () {
    final state = FastTapState.fromMap(const {'methods': 'x', 'active': 'y'});
    expect(state.enabled, isEmpty);
    expect(state.canTurnOn, isFalse);
    expect(state.activeText, contains('Accessibility'));
  });

  testWidgets('both switches start off, need a confirmation, and work together', (
    tester,
  ) async {
    await pumpPage(tester);
    expect(find.byKey(const Key('fasttap-pair')), findsNothing);
    expect(find.text('Taps now use: Accessibility'), findsOneWidget);
    for (final m in FastTapMethod.values) {
      expect(tile(tester, m).value, isFalse);
      await tester.tap(find.byKey(Key('fasttap-${m.wire}')));
      await tester.pumpAndSettle();
      expect(on, isNot(contains(m.wire)));
      await tester.tap(find.byKey(const Key('fasttap-confirm')));
      await tester.pumpAndSettle();
      expect(on, contains(m.wire));
    }
    for (final m in FastTapMethod.values) {
      expect(tile(tester, m).value, isTrue);
    }
    // Not connected yet: accessibility still taps.
    expect(find.text('Taps now use: Accessibility'), findsOneWidget);
  });

  testWidgets('setup buttons open the right phone screens', (tester) async {
    on = {'builtInHelper'};
    await pumpPage(tester);
    for (final (key, method) in [
      ('fasttap-about', 'openAboutPhone'),
      ('fasttap-wireless', 'openWirelessDebugging'),
      ('fasttap-pair', 'startPairing'),
      ('fasttap-reconnect', 'reconnect'),
    ]) {
      await tester.tap(find.byKey(Key(key)));
      await tester.pumpAndSettle();
      expect(calls.map((c) => c.method), contains(method));
    }
  });

  testWidgets('without Premium nothing can be turned on, only off', (
    tester,
  ) async {
    premium = false;
    on = {'wirelessAdb'};
    await pumpPage(tester);
    expect(find.byKey(const Key('fasttap-premium-banner')), findsOneWidget);
    expect(tile(tester, FastTapMethod.helper).onChanged, isNull);
    await tester.tap(find.byKey(const Key('fasttap-wirelessAdb')));
    await tester.pumpAndSettle();
    expect(tile(tester, FastTapMethod.wirelessAdb).value, isFalse);
  });
}
