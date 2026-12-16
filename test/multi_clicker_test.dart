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

  Map<String, Object?> state({
    bool enabled = false,
    List<List<int>> points = const [],
    bool premium = true,
  }) => {
    'enabled': enabled,
    'points': [
      for (final p in points)
        {'x': p[0], 'y': p[1], 'savedWidth': 1080, 'savedHeight': 2400},
    ],
    'maxPoints': 10,
    'intervalMs': 1000,
    'minIntervalMs': 0,
    'maxIntervalMs': 10000,
    'serviceRunning': true,
    'positioning': false,
    'displayWidth': 1080,
    'displayHeight': 2400,
    'status': enabled ? 'monitoring_not_running' : 'off',
    'statusText': enabled ? 'Waiting: press Start monitoring' : 'Off',
    'taps': 0,
    'complianceAuthorized': true,
    'premium': premium,
  };

  late List<MethodCall> calls;
  late List<List<int>> points;
  late bool enabled;
  late bool premium;

  setUp(() {
    calls = [];
    points = [];
    enabled = false;
    premium = true;
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      final args = (call.arguments as Map?) ?? const {};
      switch (call.method) {
        case 'setEnabled':
          enabled = args['enabled'] as bool;
        case 'addPoint':
          points.add([args['x'] as int, args['y'] as int]);
        case 'removePoint':
          points.removeAt(args['index'] as int);
        case 'startPositioning':
          return true;
      }
      return state(enabled: enabled, points: points, premium: premium);
    });
  });

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> pumpPage(WidgetTester tester) async {
    // Tall surface: every control visible, never under a snackbar.
    tester.view.physicalSize = const Size(1080, 5600);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(
      const ProviderScope(child: MaterialApp(home: MultiClickerPage())),
    );
    await tester.pump();
    await tester.pump();
  }

  /// The page polls every second; refresh it the same way.
  Future<void> refresh(WidgetTester tester) async {
    await tester.pump(const Duration(seconds: 1));
    await tester.pump();
  }

  test('state parses the point list; defaults are off with no points', () {
    final empty = MultiClickerState.fromMap(state());
    expect(empty.available, isTrue);
    expect(empty.enabled, isFalse);
    expect(empty.points, isEmpty);
    final two = MultiClickerState.fromMap(
      state(
        points: [
          [610, 465],
          [540, 2000],
        ],
      ),
    );
    expect(two.points.map((p) => '${p.x},${p.y}'), ['610,465', '540,2000']);
    expect(two.full, isFalse);
  });

  test('bridge never throws when the channel is missing', () async {
    messenger.setMockMethodCallHandler(channel, null);
    const bridge = MultiClickerBridge();
    expect((await bridge.getState()).available, isFalse);
    expect((await bridge.setEnabled(true)).error, isNotNull);
    expect((await bridge.addPoint(1, 1)).error, isNotNull);
    expect(await bridge.startPositioning(), isNotNull);
  });

  test('native errors are returned, not thrown', () async {
    messenger.setMockMethodCallHandler(channel, (call) async {
      throw PlatformException(code: 'not_saved', message: 'Up to 10 points');
    });
    final result = await const MultiClickerBridge().addPoint(1, 1);
    expect(result.state, isNull);
    expect(result.error, 'Up to 10 points');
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

  testWidgets('several points can be typed in, listed and deleted', (
    tester,
  ) async {
    await pumpPage(tester);
    // Off-screen X is refused before reaching native code.
    await tester.enterText(find.byKey(const Key('multiclicker-x')), '1080');
    await tester.enterText(find.byKey(const Key('multiclicker-y')), '100');
    await tester.tap(find.byKey(const Key('multiclicker-add-point')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.where((c) => c.method == 'addPoint'), isEmpty);

    for (final p in [
      [540, 2000],
      [610, 465],
    ]) {
      await tester.enterText(
        find.byKey(const Key('multiclicker-x')),
        '${p[0]}',
      );
      await tester.enterText(
        find.byKey(const Key('multiclicker-y')),
        '${p[1]}',
      );
      await tester.tap(find.byKey(const Key('multiclicker-add-point')));
      await tester.pump(const Duration(milliseconds: 300));
    }
    await refresh(tester);
    expect(find.text('Tap points (2 of 10)'), findsOneWidget);
    expect(find.text('X 540, Y 2000'), findsOneWidget);
    expect(find.text('X 610, Y 465'), findsOneWidget);
    // Fields clear after a successful add.
    expect(
      tester
          .widget<TextField>(find.byKey(const Key('multiclicker-x')))
          .controller!
          .text,
      isEmpty,
    );

    await tester.tap(find.byKey(const Key('multiclicker-delete-0')));
    await tester.pump(const Duration(milliseconds: 300));
    await refresh(tester);
    expect(find.text('Tap points (1 of 10)'), findsOneWidget);
    expect(find.text('X 610, Y 465'), findsOneWidget);
  });

  testWidgets('a point saved from the drag marker appears without leaving', (
    tester,
  ) async {
    await pumpPage(tester);
    await tester.tap(find.byKey(const Key('multiclicker-drag')));
    await tester.pump(const Duration(milliseconds: 300));
    final start = calls.singleWhere((c) => c.method == 'startPositioning');
    expect((start.arguments as Map).containsKey('index'), isFalse);
    // Native overlay Save stores it; the page's poll picks it up.
    points.add([610, 465]);
    await refresh(tester);
    expect(find.text('X 610, Y 465'), findsOneWidget);

    await tester.tap(find.byKey(const Key('multiclicker-move-0')));
    await tester.pump(const Duration(milliseconds: 300));
    final move = calls.where((c) => c.method == 'startPositioning').last;
    expect((move.arguments as Map)['index'], 0);
  });

  testWidgets('non-premium member cannot turn the multi-clicker on', (
    tester,
  ) async {
    premium = false;
    await pumpPage(tester);
    expect(
      find.byKey(const Key('multiclicker-premium-banner')),
      findsOneWidget,
    );
    final tile = tester.widget<SwitchListTile>(
      find.byKey(const Key('multiclicker-enabled')),
    );
    expect(tile.onChanged, isNull);
  });
}
