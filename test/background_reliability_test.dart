import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/background_reliability/background_reliability.dart';
import 'package:shyblack_smart_ride_accepter/features/background_reliability/background_reliability_page.dart';

/// UNIT / WIDGET: background reliability diagnostics (no device).
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel(BackgroundReliabilityBridge.channelName);
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  // Shape of the REAL DEVICE 2026-12-16 report (battery optimization on).
  final deviceReport = <String, Object?>{
    'batteryOptimizationIgnored': false,
    'backgroundRestricted': false,
    'standbyBucket': 'active',
    'recentExits': [
      {
        'reason': 'other',
        'at': 1765849689510,
        'mainProcess': false,
        'disruptive': false,
        'crash': false,
      },
      {
        'reason': 'package_updated',
        'at': 1765849689493,
        'mainProcess': true,
        'disruptive': false,
        'crash': false,
      },
    ],
    'warnings': [
      'Battery optimization is on for ShyBlack; Android may delay background detection.',
    ],
    'errors': <String>[],
  };

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  test('report parses and hides helper-process exits', () {
    final report = BackgroundReliability.fromMap(deviceReport);
    expect(report.available, isTrue);
    expect(report.batteryOptimizationIgnored, isFalse);
    expect(report.standbyBucket, 'active');
    expect(report.recentExits, hasLength(2));
    expect(report.appExits.single.reason, 'package_updated');
    expect(report.warnings.single, contains('Battery optimization'));
  });

  test('bridge reads the native report', () async {
    messenger.setMockMethodCallHandler(channel, (call) async {
      expect(call.method, 'getBackgroundReliability');
      return deviceReport;
    });
    final report = await BackgroundReliabilityBridge()
        .getBackgroundReliability();
    expect(report.available, isTrue);
  });

  test('missing native side is unavailable, never throws', () async {
    final report = await BackgroundReliabilityBridge()
        .getBackgroundReliability();
    expect(report.available, isFalse);
  });

  test('native error is unavailable with the message', () async {
    messenger.setMockMethodCallHandler(channel, (call) async {
      throw PlatformException(code: 'reliability_error', message: 'boom');
    });
    final report = await BackgroundReliabilityBridge()
        .getBackgroundReliability();
    expect(report.available, isFalse);
    expect(report.errors, ['boom']);
  });

  Future<void> pump(
    WidgetTester tester,
    BackgroundReliability reliability, {
    VoidCallback? onBattery,
  }) => tester.pumpWidget(
    MaterialApp(
      home: Scaffold(
        body: SingleChildScrollView(
          child: BackgroundReliabilityCard(
            reliability: reliability,
            onOpenBatterySettings: onBattery,
          ),
        ),
      ),
    ),
  );

  testWidgets('card shows the device values and the battery action', (
    tester,
  ) async {
    await pump(
      tester,
      BackgroundReliability.fromMap(deviceReport),
      onBattery: () {},
    );
    expect(find.text('On (may delay detection)'), findsOneWidget);
    expect(find.text('Allowed'), findsOneWidget);
    expect(find.text('active'), findsOneWidget);
    expect(find.textContaining('package_updated'), findsOneWidget);
    expect(find.textContaining('other'), findsNothing);
    expect(find.byKey(const Key('reliability-battery')), findsOneWidget);
    expect(find.byKey(const Key('reliability-ok')), findsNothing);
  });

  testWidgets('healthy report says so and has no battery action', (
    tester,
  ) async {
    await pump(
      tester,
      BackgroundReliability.fromMap({
        ...deviceReport,
        'batteryOptimizationIgnored': true,
        'warnings': <String>[],
      }),
    );
    expect(find.text('Off for ShyBlack'), findsOneWidget);
    expect(find.byKey(const Key('reliability-ok')), findsOneWidget);
    expect(find.byKey(const Key('reliability-battery')), findsNothing);
  });

  testWidgets('unavailable report is a calm banner', (tester) async {
    await pump(tester, const BackgroundReliability.unavailable());
    expect(
      find.text('Diagnostics are not available in this build.'),
      findsOneWidget,
    );
  });
}
