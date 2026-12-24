import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'support/fake_subscription.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/auto_reject/auto_reject.dart';
import 'package:shyblack_smart_ride_accepter/features/auto_reject/auto_reject_page.dart';

/// UNIT / WIDGET: auto reject settings (no device; native side mocked).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.shyblack.ride/autoreject');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  late List<MethodCall> calls;
  late bool enabled;
  late bool premium;
  late bool subscriptionActive;

  setUp(() {
    calls = [];
    enabled = false;
    premium = true;
    subscriptionActive = true;
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      if (call.method == 'setEnabled') {
        final want = (call.arguments as Map)['enabled'] as bool;
        if (want && !premium) {
          throw PlatformException(
            code: 'not_premium',
            message: 'Auto reject is for Premium members only',
          );
        }
        enabled = want;
      }
      return {
        'enabled': enabled,
        'premium': premium,
        'complianceAuthorized': true,
        'rejects': 3,
        'lastAt': 1,
        'lastResult': 'tapped',
      };
    });
  });

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> pumpPage(WidgetTester tester) async {
    tester.view.physicalSize = const Size(1080, 4000);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          subscriptionStatusProvider.overrideWith(
            () => FakeSubscription(fakeStatus(active: subscriptionActive)),
          ),
        ],
        child: const MaterialApp(home: AutoRejectPage()),
      ),
    );
    await tester.pump();
    await tester.pump();
  }

  Future<void> pumpRow(WidgetTester tester) async {
    await tester.pumpWidget(
      ProviderScope(
        overrides: [
          subscriptionStatusProvider.overrideWith(
            () => FakeSubscription(fakeStatus(active: subscriptionActive)),
          ),
        ],
        child: const MaterialApp(home: Scaffold(body: AutoRejectSwitchRow())),
      ),
    );
    await tester.pumpAndSettle();
  }

  Switch rowSwitch(WidgetTester tester) => tester.widget<Switch>(
    find.byKey(const Key('settings-autoreject-switch')),
  );

  testWidgets('Settings switch: on needs the confirmation, off is direct', (
    tester,
  ) async {
    await pumpRow(tester);
    expect(find.text('Auto reject (Premium)'), findsOneWidget);
    expect(rowSwitch(tester).value, isFalse);
    await tester.tap(find.byKey(const Key('settings-autoreject-switch')));
    await tester.pumpAndSettle();
    expect(find.text('Turn on auto reject?'), findsOneWidget);
    expect(enabled, isFalse);
    await tester.tap(find.byKey(const Key('autoreject-confirm')));
    await tester.pumpAndSettle();
    expect(enabled, isTrue);
    expect(rowSwitch(tester).value, isTrue);
    await tester.tap(find.byKey(const Key('settings-autoreject-switch')));
    await tester.pumpAndSettle();
    expect(find.text('Turn on auto reject?'), findsNothing);
    expect(enabled, isFalse);
  });

  testWidgets('subscription ended: switch shows off and the saved one is off', (
    tester,
  ) async {
    enabled = true;
    subscriptionActive = false;
    await pumpRow(tester);
    expect(rowSwitch(tester).value, isFalse);
    expect(rowSwitch(tester).onChanged, isNull);
    expect(find.text('Off · needs an active subscription'), findsOneWidget);
    expect(enabled, isFalse);
  });

  testWidgets('Settings switch: without Premium it cannot be turned on', (
    tester,
  ) async {
    premium = false;
    subscriptionActive = false;
    await pumpRow(tester);
    expect(find.text('Off · needs an active subscription'), findsOneWidget);
    expect(rowSwitch(tester).onChanged, isNull);
  });

  test('state parsing and result text', () {
    final state = AutoRejectState.fromMap({
      'enabled': true,
      'premium': true,
      'complianceAuthorized': true,
      'rejects': 2,
      'lastResult': 'ambiguous_2',
    });
    expect(state.enabled, isTrue);
    expect(state.rejects, 2);
    expect(state.lastResultText, contains('more than one'));
  });

  test('missing channel means unavailable', () async {
    messenger.setMockMethodCallHandler(channel, null);
    final state = await const AutoRejectBridge().getState();
    expect(state.available, isFalse);
  });

  testWidgets('premium member turns it on only after confirming', (
    tester,
  ) async {
    await pumpPage(tester);
    expect(find.text('Offers rejected: 3'), findsOneWidget);
    expect(find.byKey(const Key('autoreject-premium-banner')), findsNothing);

    await tester.tap(find.byKey(const Key('autoreject-enabled')));
    await tester.pumpAndSettle();
    expect(find.text('Turn on auto reject?'), findsOneWidget);
    expect(calls.where((c) => c.method == 'setEnabled'), isEmpty);

    await tester.tap(find.byKey(const Key('autoreject-confirm')));
    await tester.pumpAndSettle();
    expect(enabled, isTrue);
    expect(
      tester
          .widget<SwitchListTile>(find.byKey(const Key('autoreject-enabled')))
          .value,
      isTrue,
    );
  });

  testWidgets('non-premium member cannot turn it on', (tester) async {
    premium = false;
    subscriptionActive = false;
    await pumpPage(tester);
    expect(find.byKey(const Key('autoreject-premium-banner')), findsOneWidget);
    final tile = tester.widget<SwitchListTile>(
      find.byKey(const Key('autoreject-enabled')),
    );
    expect(tile.onChanged, isNull);
    expect(find.text('Premium members only'), findsOneWidget);
  });

  testWidgets('it can always be turned off', (tester) async {
    premium = false;
    enabled = true;
    await pumpPage(tester);
    await tester.tap(find.byKey(const Key('autoreject-enabled')));
    await tester.pumpAndSettle();
    expect(enabled, isFalse);
  });
}
