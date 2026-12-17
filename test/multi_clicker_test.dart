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

  // Per-platform native state (owner request 2026-12-17).
  late Map<String, Map<String, Object?>> plat;

  Map<String, Map<String, Object?>> platformsState() => {
    for (final wire in ['rapido', 'uber', 'ola', 'porter']) wire: plat[wire]!,
  };

  List<Map<String, Object?>> platformList() => [
    for (final e in platformsState().entries)
      {
        'platform': e.key,
        'label': e.key[0].toUpperCase() + e.key.substring(1),
        'supported': e.key != 'porter',
        'enabled': e.key != 'porter' && e.value['enabled'] == true,
        'unlimited': e.value['unlimited'],
        'count': e.value['count'],
        'points': [
          for (final p in (e.value['points'] as List<List<int>>))
            {'x': p[0], 'y': p[1], 'savedWidth': 1080, 'savedHeight': 2400},
        ],
      },
  ];

  Map<String, Object?> state({
    bool enabled = false,
    List<List<int>> points = const [],
    bool premium = true,
    bool showUi = true,
    List<Map<String, Object?>> platforms = const [],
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
    'showUi': showUi,
    'minCount': 1,
    'maxCount': 100,
    'platforms': platforms,
  };

  late List<MethodCall> calls;
  late bool enabled;
  late bool premium;
  late bool showUi;

  setUp(() {
    calls = [];
    enabled = false;
    premium = true;
    showUi = true;
    plat = {
      for (final wire in ['rapido', 'uber', 'ola', 'porter'])
        wire: {
          'enabled': true,
          'unlimited': true,
          'count': 3,
          'points': <List<int>>[],
        },
    };
    messenger.setMockMethodCallHandler(channel, (call) async {
      calls.add(call);
      final args = (call.arguments as Map?) ?? const {};
      final wire = args['platform'] as String?;
      List<List<int>> pts() => plat[wire]!['points'] as List<List<int>>;
      switch (call.method) {
        case 'setEnabled':
          enabled = args['enabled'] as bool;
        case 'setShowUi':
          showUi = args['show'] as bool;
        case 'setPlatformEnabled':
          plat[wire]!['enabled'] = args['enabled'];
        case 'setPlatformMode':
          plat[wire]!['unlimited'] = args['unlimited'];
          if (args['count'] != null) plat[wire]!['count'] = args['count'];
        case 'addPoint':
          pts().add([args['x'] as int, args['y'] as int]);
        case 'removePoint':
          pts().removeAt(args['index'] as int);
        case 'startPositioning':
          return true;
      }
      return state(
        enabled: enabled,
        premium: premium,
        showUi: showUi,
        platforms: platformList(),
      );
    });
  });

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  Future<void> pumpWidget(WidgetTester tester, Widget page) async {
    // Tall surface: every control visible, never under a snackbar.
    tester.view.physicalSize = const Size(1080, 5600);
    tester.view.devicePixelRatio = 2;
    addTearDown(tester.view.reset);
    await tester.pumpWidget(ProviderScope(child: MaterialApp(home: page)));
    await tester.pump();
    await tester.pump();
  }

  Future<void> pumpPage(WidgetTester tester) =>
      pumpWidget(tester, const MultiClickerPage());

  Future<void> pumpPlatform(WidgetTester tester, String wire) =>
      pumpWidget(tester, ClickerPlatformPage(platform: wire));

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
    expect((await bridge.addPoint('uber', 1, 1)).error, isNotNull);
    expect(await bridge.startPositioning('uber'), isNotNull);
  });

  test('native errors are returned, not thrown', () async {
    messenger.setMockMethodCallHandler(channel, (call) async {
      throw PlatformException(code: 'not_saved', message: 'Up to 10 points');
    });
    final result = await const MultiClickerBridge().addPoint('uber', 1, 1);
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

  testWidgets(
    'platforms show only when the clicker is on; Porter is not clickable',
    (tester) async {
      await pumpPage(tester);
      expect(
        find.byKey(const Key('multiclicker-platforms-hint')),
        findsOneWidget,
      );
      expect(find.byKey(const Key('multiclicker-platform-uber')), findsNothing);

      enabled = true;
      await refresh(tester);
      expect(
        find.byKey(const Key('multiclicker-platforms-hint')),
        findsNothing,
      );
      for (final wire in ['rapido', 'uber', 'ola', 'porter']) {
        expect(find.byKey(Key('multiclicker-platform-$wire')), findsOneWidget);
      }
      final porter = tester.widget<ListTile>(
        find.byKey(const Key('multiclicker-platform-porter')),
      );
      expect(porter.enabled, isFalse);
      expect(porter.onTap, isNull);
      expect(find.text('Capture only, not yet'), findsOneWidget);

      // Tapping a platform opens its own clicker page.
      await tester.tap(find.byKey(const Key('multiclicker-platform-uber')));
      await tester.pumpAndSettle(const Duration(milliseconds: 100));
      expect(find.text('Uber clicker'), findsOneWidget);
    },
  );

  testWidgets('each platform keeps its own points', (tester) async {
    await pumpPlatform(tester, 'uber');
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
    final adds = calls.where((c) => c.method == 'addPoint').toList();
    expect(adds.map((c) => (c.arguments as Map)['platform']), ['uber', 'uber']);
    await refresh(tester);
    expect(find.text('Uber tap points (2 of 10)'), findsOneWidget);
    expect(find.text('X 540, Y 2000'), findsOneWidget);
    expect(find.text('U1'), findsOneWidget);
    // Fields clear after a successful add.
    expect(
      tester
          .widget<TextField>(find.byKey(const Key('multiclicker-x')))
          .controller!
          .text,
      isEmpty,
    );
    // Rapido is untouched.
    expect(plat['rapido']!['points'], isEmpty);

    await tester.tap(find.byKey(const Key('multiclicker-delete-0')));
    await tester.pump(const Duration(milliseconds: 300));
    final remove = calls.singleWhere((c) => c.method == 'removePoint');
    expect((remove.arguments as Map)['platform'], 'uber');
    await refresh(tester);
    expect(find.text('Uber tap points (1 of 10)'), findsOneWidget);
    expect(find.text('X 610, Y 465'), findsOneWidget);
  });

  testWidgets('a point saved from the drag marker appears without leaving', (
    tester,
  ) async {
    await pumpPlatform(tester, 'rapido');
    await tester.tap(find.byKey(const Key('multiclicker-drag')));
    await tester.pump(const Duration(milliseconds: 300));
    final start = calls.singleWhere((c) => c.method == 'startPositioning');
    expect((start.arguments as Map)['platform'], 'rapido');
    expect((start.arguments as Map).containsKey('index'), isFalse);
    // Native overlay Save stores it; the page's poll picks it up.
    (plat['rapido']!['points'] as List<List<int>>).add([610, 465]);
    await refresh(tester);
    expect(find.text('X 610, Y 465'), findsOneWidget);

    await tester.tap(find.byKey(const Key('multiclicker-move-0')));
    await tester.pump(const Duration(milliseconds: 300));
    final move = calls.where((c) => c.method == 'startPositioning').last;
    expect((move.arguments as Map)['index'], 0);
  });

  testWidgets('unlimited ignores the count; count mode saves a typed count', (
    tester,
  ) async {
    await pumpPlatform(tester, 'ola');
    TextField countField() =>
        tester.widget<TextField>(find.byKey(const Key('clicker-count')));
    // Unlimited: the count field and its Save are off.
    expect(countField().enabled, isFalse);

    // Choosing count mode uses the saved count (3) right away.
    await tester.tap(find.byKey(const Key('clicker-count-mode')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.lastWhere((c) => c.method == 'setPlatformMode').arguments, {
      'platform': 'ola',
      'unlimited': false,
      'count': 3,
    });
    await refresh(tester);
    expect(countField().enabled, isTrue);

    // Then a typed count is saved.
    await tester.enterText(find.byKey(const Key('clicker-count')), '5');
    await tester.tap(find.byKey(const Key('clicker-save-count')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.lastWhere((c) => c.method == 'setPlatformMode').arguments, {
      'platform': 'ola',
      'unlimited': false,
      'count': 5,
    });

    // Out of range is refused before reaching native code.
    final before = calls.where((c) => c.method == 'setPlatformMode').length;
    await tester.enterText(find.byKey(const Key('clicker-count')), '0');
    await tester.tap(find.byKey(const Key('clicker-save-count')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.where((c) => c.method == 'setPlatformMode').length, before);

    await tester.tap(find.byKey(const Key('clicker-unlimited')));
    await tester.pump(const Duration(milliseconds: 300));
    expect(calls.lastWhere((c) => c.method == 'setPlatformMode').arguments, {
      'platform': 'ola',
      'unlimited': true,
    });
  });

  testWidgets('a platform clicker can be switched off on its own', (
    tester,
  ) async {
    await pumpPlatform(tester, 'uber');
    await tester.tap(find.byKey(const Key('clicker-platform-enabled')));
    await tester.pump(const Duration(milliseconds: 300));
    final call = calls.singleWhere((c) => c.method == 'setPlatformEnabled');
    expect(call.arguments, {'platform': 'uber', 'enabled': false});
    // The global switch is never touched.
    expect(calls.where((c) => c.method == 'setEnabled'), isEmpty);
  });

  test('platform list parses; summary names the mode', () {
    final parsed = MultiClickerState.fromMap(state(platforms: platformList()));
    expect(parsed.platforms.map((p) => p.platform), [
      'rapido',
      'uber',
      'ola',
      'porter',
    ]);
    expect(parsed.platform('porter')!.supported, isFalse);
    expect(parsed.platform('uber')!.summary, 'On · 0 points · Unlimited taps');
    plat['uber']!['unlimited'] = false;
    final counted = MultiClickerState.fromMap(state(platforms: platformList()));
    expect(
      counted.platform('uber')!.summary,
      'On · 0 points · 3 taps per offer',
    );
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

  test('show-on-screen defaults to on when the native side omits it', () {
    final legacy = Map<String, Object?>.of(state())..remove('showUi');
    expect(MultiClickerState.fromMap(legacy).showUi, isTrue);
    expect(MultiClickerState.fromMap(state(showUi: false)).showUi, isFalse);
  });

  testWidgets('show clicker on screen can be turned off and back on', (
    tester,
  ) async {
    await pumpPage(tester);
    final toggle = find.byKey(const Key('multiclicker-show-ui'));
    expect(tester.widget<SwitchListTile>(toggle).value, isTrue);
    await tester.tap(toggle);
    await tester.pump();
    await tester.pump();
    // The page also polls getState; look at the setShowUi calls only.
    Iterable<MethodCall> showCalls() =>
        calls.where((c) => c.method == 'setShowUi');
    expect(showCalls(), hasLength(1));
    expect((showCalls().last.arguments as Map)['show'], isFalse);
    expect(tester.widget<SwitchListTile>(toggle).value, isFalse);
    expect(find.textContaining('still taps the same way'), findsOneWidget);
    // Hiding the UI never turns the clicker itself off.
    expect(calls.where((c) => c.method == 'setEnabled'), isEmpty);
    await tester.tap(toggle);
    await tester.pump();
    await tester.pump();
    expect((showCalls().last.arguments as Map)['show'], isTrue);
  });
}
