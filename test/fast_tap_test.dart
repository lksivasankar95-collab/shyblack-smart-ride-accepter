import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'support/fake_subscription.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/action_capabilities/action_capabilities.dart';
import 'package:shyblack_smart_ride_accepter/features/fast_tap/fast_tap.dart';
import 'package:shyblack_smart_ride_accepter/features/fast_tap/fast_tap_page.dart';

/// UNIT / WIDGET: fast tap switches (no device; native side mocked).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.shyblack.ride/fasttap');
  // Since 1.0.51 the same screen shows "How ShyBlack taps" (action providers).
  const control = MethodChannel('com.shyblack.ride/control');
  late List<MethodCall> controlCalls;
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  late List<MethodCall> calls;
  late Set<String> on;
  late bool premium;
  late bool subscriptionActive;
  late bool subscriptionUnknown;
  late Map<String, String> linkStatus;
  late bool paired;
  late bool? wirelessDebugging;
  late bool? usbDebugging;
  late bool fixedPort;

  setUp(() {
    calls = [];
    on = {};
    premium = true;
    subscriptionActive = true;
    subscriptionUnknown = false;
    linkStatus = {};
    paired = false;
    wirelessDebugging = null;
    usbDebugging = null;
    fixedPort = false;
    controlCalls = [];
    messenger.setMockMethodCallHandler(control, (call) async {
      controlCalls.add(call);
      if (call.method == 'getActionCapabilities') {
        return {
          'androidRelease': '15',
          'sdkInt': 35,
          'preference': 'automatic',
          'activeProvider': 'accessibility',
          'activeReason': 'automatic_accessibility',
          'providers': [
            {
              'provider': 'accessibility',
              'status': 'SUPPORTED',
              'reason': 'accessibility_gesture_available',
            },
          ],
          'lastSelection': {'provider': null, 'reason': null, 'at': null},
          'platforms': <Object?>[],
        };
      }
      return (call.arguments as Map?)?['preference'];
    });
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
              'status': on.contains(m.wire)
                  ? (linkStatus[m.wire] ?? 'not_connected')
                  : 'off',
            },
        },
        'active': [
          for (final m in FastTapMethod.values)
            if (on.contains(m.wire) && linkStatus[m.wire] == 'ready') m.wire,
        ].firstOrNull,
        'paired': paired,
        'automatic': true,
        'developerOptions': false,
        'wirelessDebugging': wirelessDebugging,
        'usbDebugging': usbDebugging,
        'fixedPort': fixedPort,
        'premium': premium,
        'supported': true,
        'complianceAuthorized': true,
      };
    });
  });

  tearDown(() {
    messenger.setMockMethodCallHandler(channel, null);
    messenger.setMockMethodCallHandler(control, null);
  });

  Future<void> pumpPage(WidgetTester tester) async {
    tester.view.physicalSize = const Size(1080, 6000);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          actionDiagnosticsSinkProvider.overrideWithValue((_) async {}),
          subscriptionStatusProvider.overrideWith(
            () => subscriptionUnknown
                ? FakeSubscriptionUnavailable()
                : FakeSubscription(fakeStatus(active: subscriptionActive)),
          ),
        ],
        child: const MaterialApp(home: FastTapPage()),
      ),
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

  testWidgets(
    'both switches start off, need a confirmation, and work together',
    (tester) async {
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
    },
  );

  test('paired but not connected says so; unknown paired reads as false', () {
    final paired = FastTapState.fromMap(const {
      'methods': {
        'wirelessAdb': {'enabled': true, 'status': 'not_connected'},
      },
      'paired': true,
    });
    expect(
      paired.statusOf(FastTapMethod.wirelessAdb),
      startsWith('Paired, not connected'),
    );
    expect(FastTapState.fromMap(const {'paired': 'yes'}).paired, isFalse);
  });

  testWidgets('status shows Connected by itself once the link comes up', (
    tester,
  ) async {
    on = {'wirelessAdb'};
    await pumpPage(tester);
    expect(find.textContaining('Not connected'), findsOneWidget);
    expect(find.text('3. Pair this phone (first time only)'), findsOneWidget);

    // Pairing finished in the background (notification), no tap on the page.
    paired = true;
    linkStatus = {'wirelessAdb': 'ready'};
    await tester.pump(FastTapPage.refreshEvery);
    await tester.pumpAndSettle();

    expect(find.textContaining('Connected'), findsOneWidget);
    expect(find.text('Taps now use: Wireless ADB tap'), findsOneWidget);
    // All on and connected: the setup card goes away.
    expect(find.byKey(const Key('fasttap-pair')), findsNothing);
  });

  testWidgets('paired step shows done while not connected', (tester) async {
    on = {'builtInHelper'};
    paired = true;
    await pumpPage(tester);
    expect(find.text('3. Paired'), findsOneWidget);
    expect(find.textContaining('Paired, not connected'), findsOneWidget);
  });

  testWidgets('one screen: Fast tap and How ShyBlack taps together', (
    tester,
  ) async {
    await pumpPage(tester);
    expect(find.text('Tap method & Fast tap'), findsWidgets);
    expect(find.text('How ShyBlack taps'), findsOneWidget);
    await tester.ensureVisible(find.byKey(const ValueKey('pref-manualOnly')));
    await tester.tap(find.byKey(const ValueKey('pref-manualOnly')));
    await tester.pumpAndSettle();
    expect(
      controlCalls
          .where((c) => c.method == 'setActionProviderPreference')
          .single
          .arguments,
      {'preference': 'manualOnly'},
    );
  });

  testWidgets('Wireless debugging off (no Wi-Fi) is said plainly', (
    tester,
  ) async {
    on = {'wirelessAdb'};
    wirelessDebugging = false;
    await pumpPage(tester);
    expect(find.textContaining('join Wi-Fi or a hotspot once'), findsOneWidget);
  });

  test('summary for the Settings switch', () {
    FastTapState state(Map<String, Object?> extra) => FastTapState.fromMap({
      'premium': true,
      'supported': true,
      'complianceAuthorized': true,
      ...extra,
    });
    expect(state({}).summary, 'Faster accept taps over Wireless debugging');
    expect(FastTapState.fromMap(const {}).summary, 'Premium members only');
    final adbOn = {
      'methods': {
        'wirelessAdb': {'enabled': true, 'status': 'ready'},
      },
    };
    expect(
      state({...adbOn, 'active': 'wirelessAdb'}).summary,
      'On · connected: Wireless ADB tap',
    );
    expect(
      state({...adbOn, 'wirelessDebugging': false}).summary,
      startsWith('On · Wireless debugging is off'),
    );
    expect(
      state({...adbOn, 'automatic': false}).summary,
      'On · not used: choose Automatic in Tap method',
    );
    expect(FastTapState.unavailable.summary, 'Not available on this device');
  });

  testWidgets('Settings switch turns both methods on (confirmed) and off', (
    tester,
  ) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          actionDiagnosticsSinkProvider.overrideWithValue((_) async {}),
          subscriptionStatusProvider.overrideWith(
            () => subscriptionUnknown
                ? FakeSubscriptionUnavailable()
                : FakeSubscription(fakeStatus(active: subscriptionActive)),
          ),
        ],
        child: const MaterialApp(home: Scaffold(body: FastTapSwitchRow())),
      ),
    );
    await tester.pumpAndSettle();
    expect(find.text('Tap method & Fast tap (Premium)'), findsOneWidget);
    await tester.tap(find.byKey(const Key('settings-fasttap-switch')));
    await tester.pumpAndSettle();
    expect(on, isEmpty);
    await tester.tap(find.byKey(const Key('fasttap-confirm')));
    await tester.pumpAndSettle();
    expect(on, {'builtInHelper', 'wirelessAdb'});
    expect(find.textContaining('On · not connected'), findsOneWidget);
    await tester.tap(find.byKey(const Key('settings-fasttap-switch')));
    await tester.pumpAndSettle();
    expect(on, isEmpty);
  });

  testWidgets(
    'subscription ended: Settings switch shows off and turns it off',
    (tester) async {
      on = {'builtInHelper', 'wirelessAdb'};
      subscriptionActive = false;
      await tester.pumpWidget(
        ProviderScope(
          overrides: [
            actionDiagnosticsSinkProvider.overrideWithValue((_) async {}),
            subscriptionStatusProvider.overrideWith(
              () => FakeSubscription(fakeStatus(active: false)),
            ),
          ],
          child: const MaterialApp(home: Scaffold(body: FastTapSwitchRow())),
        ),
      );
      await tester.pumpAndSettle();
      final sw = tester.widget<Switch>(
        find.byKey(const Key('settings-fasttap-switch')),
      );
      expect(sw.value, isFalse);
      expect(sw.onChanged, isNull);
      expect(find.text('Off · needs an active subscription'), findsOneWidget);
      // The saved switches are turned off too.
      expect(on, isEmpty);
    },
  );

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

  testWidgets('without Premium nothing can be turned on or is shown on', (
    tester,
  ) async {
    premium = false;
    subscriptionActive = false;
    on = {'wirelessAdb'};
    await pumpPage(tester);
    expect(find.byKey(const Key('fasttap-premium-banner')), findsOneWidget);
    expect(tile(tester, FastTapMethod.helper).onChanged, isNull);
    expect(tile(tester, FastTapMethod.wirelessAdb).value, isFalse);
    // Shown off: a tap must never try to turn it on.
    expect(tile(tester, FastTapMethod.wirelessAdb).onChanged, isNull);
  });

  testWidgets(
    'server unreachable: a switch that is on can still be turned off',
    (tester) async {
      premium = false;
      subscriptionUnknown = true;
      on = {'wirelessAdb'};
      await pumpPage(tester);
      expect(tile(tester, FastTapMethod.wirelessAdb).value, isTrue);
      await tester.tap(find.byKey(const Key('fasttap-wirelessAdb')));
      await tester.pumpAndSettle();
      expect(on, isEmpty);
      expect(tile(tester, FastTapMethod.wirelessAdb).value, isFalse);
    },
  );

  testWidgets('fixed port on: turning off the last method asks first', (
    tester,
  ) async {
    on = {'builtInHelper', 'wirelessAdb'};
    linkStatus = {'builtInHelper': 'ready', 'wirelessAdb': 'ready'};
    fixedPort = true;
    await pumpPage(tester);
    // One of two: the port stays open, so no question.
    await tester.tap(find.byKey(const Key('fasttap-wirelessAdb')));
    await tester.pumpAndSettle();
    expect(on, {'builtInHelper'});
    await tester.tap(find.byKey(const Key('fasttap-builtInHelper')));
    await tester.pumpAndSettle();
    expect(on, {'builtInHelper'});
    await tester.tap(find.text('Keep on'));
    await tester.pumpAndSettle();
    expect(on, {'builtInHelper'});
    await tester.tap(find.byKey(const Key('fasttap-builtInHelper')));
    await tester.pumpAndSettle();
    await tester.tap(find.byKey(const Key('fasttap-off-confirm')));
    await tester.pumpAndSettle();
    expect(on, isEmpty);
  });

  testWidgets('USB debugging off: warns and never promises no Wi-Fi', (
    tester,
  ) async {
    on = {'wirelessAdb'};
    linkStatus = {'wirelessAdb': 'ready'};
    fixedPort = true;
    usbDebugging = false;
    await pumpPage(tester);
    expect(find.byKey(const Key('fasttap-usb-banner')), findsOneWidget);
    // The status line only; the method's description mentions Wi-Fi too.
    expect(find.textContaining('Connected · works without'), findsNothing);
    expect(find.textContaining('Connected'), findsOneWidget);
  });

  test('fixed port: status says it works without Wi-Fi (owner 2026-12-24)', () {
    final on = FastTapState.fromMap(const {
      'methods': {
        'builtInHelper': {'enabled': true, 'status': 'ready'},
      },
      'active': 'builtInHelper',
      'paired': true,
      'fixedPort': true,
      'automatic': true,
    });
    expect(on.fixedPort, isTrue);
    expect(
      on.statusOf(FastTapMethod.helper),
      'Connected · works without Wi-Fi',
    );
    expect(on.summary, contains('works without Wi-Fi'));
    final off = FastTapState.fromMap(const {
      'methods': {
        'builtInHelper': {'enabled': true, 'status': 'ready'},
      },
      'active': 'builtInHelper',
    });
    expect(off.fixedPort, isFalse);
    expect(off.statusOf(FastTapMethod.helper), 'Connected');
  });

  test('the dashboard warns only when Ola or Uber taps would be weak', () {
    const off = FastTapState(supported: true, premium: true);
    const down = FastTapState(
      supported: true,
      premium: true,
      enabled: {FastTapMethod.helper},
    );
    const up = FastTapState(
      supported: true,
      premium: true,
      enabled: {FastTapMethod.helper},
      active: FastTapMethod.helper,
    );
    expect(fastTapWarning(off, usesOlaOrUber: true), contains('is off'));
    expect(
      fastTapWarning(down, usesOlaOrUber: true),
      contains('not connected'),
    );
    expect(fastTapWarning(up, usesOlaOrUber: true), isNull);
    expect(fastTapWarning(down, usesOlaOrUber: false), isNull);
    expect(fastTapWarning(null, usesOlaOrUber: true), isNull);
    expect(
      fastTapWarning(FastTapState.unavailable, usesOlaOrUber: true),
      isNull,
    );
  });
}
