import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/multi_clicker/multi_clicker.dart';
import 'package:shyblack_smart_ride_accepter/features/multi_clicker/multi_clicker_page.dart';

/// UNIT / WIDGET: multi-clicker settings (no device; native side mocked).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel('com.shyblack.ride/multiclicker');
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  Map<String, Object?> state({bool enabled = false, int? x, int? y}) => {
    'enabled': enabled,
    'x': x,
    'y': y,
    'intervalMs': 1000,
    'minIntervalMs': 300,
    'maxIntervalMs': 10000,
    'serviceRunning': true,
    'positioning': false,
    'displayWidth': 1080,
    'displayHeight': 2400,
    'status': enabled ? 'monitoring_not_running' : 'off',
    'statusText': enabled ? 'Waiting: press Start monitoring' : 'Off',
    'taps': 0,
    'complianceAuthorized': true,
  };

  late List<MethodCall> calls;
  late Map<String, Object?> current;

  setUp(() {
    calls = [];
    current = state();
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      final args = (call.arguments as Map?) ?? const {};
      switch (call.method) {
        case 'setEnabled':
          current = {...current, 'enabled': args['enabled']};
        case 'setPosition':
          current = {...current, 'x': args['x'], 'y': args['y']};
        case 'setInterval':
          current = {...current, 'intervalMs': args['intervalMs']};
        case 'startPositioning':
          return true;
      }
      return current;
    });
  });

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> pumpPage(WidgetTester tester) async {
    // Tall surface: every control visible, never under a snackbar.
    tester.view.physicalSize = const Size(1080, 4800);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      const ProviderScope(child: MaterialApp(home: MultiClickerPage())),
    );
    await tester.pump();
    await tester.pump();
  }

  test('state parses; defaults are off with no position', () {
    final parsed = MultiClickerState.fromMap(state());
    expect(parsed.available, isTrue);
    expect(parsed.enabled, isFalse);
    expect(parsed.hasPosition, isFalse);
    final placed = MultiClickerState.fromMap(state(x: 540, y: 2000));
    expect(placed.hasPosition, isTrue);
  });

  test('bridge never throws when the channel is missing', () async {
    messenger.setMockMethodCallHandler(channel, null);
    final bridge = const MultiClickerBridge();
    expect((await bridge.getState()).available, isFalse);
    expect((await bridge.setEnabled(true)).error, isNotNull);
    expect(await bridge.startPositioning(), isNotNull);
  });

  test('native errors are returned, not thrown', () async {
    messenger.setMockMethodCallHandler(channel, (call) async {
      throw PlatformException(code: 'out_of_screen', message: 'outside');
    });
    final result = await const MultiClickerBridge().setPosition(5000, 1);
    expect(result.state, isNull);
    expect(result.error, 'outside');
  });

  testWidgets('turning on needs the confirm dialog; cancel keeps it off', (
    tester,
  ) async {
    await pumpPage(tester);
    await tester.tap(find.byKey(const Key('multiclicker-enabled')));
    await tester.pumpAndSettle(const Duration(milliseconds: 100));
    expect(find.text('Turn on multi-clicker?'), findsOneWidget);
    await tester.tap(find.text('Cancel'));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.where((c) => c.method == 'setEnabled'), isEmpty);

    await tester.tap(find.byKey(const Key('multiclicker-enabled')));
    await tester.pumpAndSettle(const Duration(milliseconds: 100));
    await tester.tap(find.byKey(const Key('multiclicker-confirm')));
    await tester.pump(const Duration(milliseconds: 300));
    final enable = calls.singleWhere((c) => c.method == 'setEnabled');
    expect((enable.arguments as Map)['enabled'], isTrue);
  });

  testWidgets('manual position is validated against the screen', (
    tester,
  ) async {
    await pumpPage(tester);
    await tester.enterText(find.byKey(const Key('multiclicker-x')), '1080');
    await tester.enterText(find.byKey(const Key('multiclicker-y')), '100');
    await tester.tap(find.byKey(const Key('multiclicker-save-position')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.where((c) => c.method == 'setPosition'), isEmpty);

    await tester.enterText(find.byKey(const Key('multiclicker-x')), '540');
    await tester.enterText(find.byKey(const Key('multiclicker-y')), '2000');
    await tester.tap(find.byKey(const Key('multiclicker-save-position')));
    await tester.pump(const Duration(milliseconds: 300));
    final set = calls.singleWhere((c) => c.method == 'setPosition');
    expect(set.arguments, {'x': 540, 'y': 2000});
  });

  testWidgets('drag button opens the native position marker', (tester) async {
    await pumpPage(tester);
    await tester.tap(find.byKey(const Key('multiclicker-drag')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.where((c) => c.method == 'startPositioning'), hasLength(1));
  });
}
