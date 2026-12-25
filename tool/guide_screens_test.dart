import 'dart:io';
import 'dart:ui' as ui;

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/rendering.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/dependencies.dart';
import 'package:shyblack_smart_ride_accepter/core/theme/app_theme.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/action_capabilities/action_capabilities_page.dart';
import 'package:shyblack_smart_ride_accepter/features/auto_reject/auto_reject_page.dart';
import 'package:shyblack_smart_ride_accepter/features/background_reliability/background_reliability_page.dart';
import 'package:shyblack_smart_ride_accepter/features/dashboard/dashboard_page.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_settings/fare_settings_page.dart';
import 'package:shyblack_smart_ride_accepter/features/fast_tap/fast_tap_page.dart';
import 'package:shyblack_smart_ride_accepter/features/monitoring/monitoring_page.dart';
import 'package:shyblack_smart_ride_accepter/features/multi_clicker/multi_clicker_page.dart';
import 'package:shyblack_smart_ride_accepter/features/permissions/permissions_page.dart';
import 'package:shyblack_smart_ride_accepter/features/pickup_distance/pickup_distance_settings_page.dart';
import 'package:shyblack_smart_ride_accepter/features/platform_rules/platform_rules_page.dart';
import 'package:shyblack_smart_ride_accepter/features/platform_selection/platform_selection_page.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/offers_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/ride_history_page.dart';
import 'package:shyblack_smart_ride_accepter/features/settings/settings_page.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_controller.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_page.dart';
import 'package:shyblack_smart_ride_accepter/features/upi_safety/upi_safety_page.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// Draws the User guide pictures (assets/guide/*.png) from ShyBlack's own
/// screens with SAMPLE data: no phone, no account, no real rides. Run after a
/// screen changes:  flutter test tool/guide_screens_test.dart
class _Offers extends OffersController {
  @override
  Future<List<RideOffer>> build() async {
    final now = DateTime.now();
    RideOffer offer(
      String id,
      RidePlatform p,
      double fare,
      Eligibility e,
      AcceptanceState s,
      double km,
      int minutes,
    ) => RideOffer(
      id: id,
      platform: p,
      detectedAt: now.subtract(Duration(minutes: minutes)),
      eligibility: e,
      acceptanceState: s,
      fare: fare,
      confidence: 0.96,
      farePaise: (fare * 100).round(),
      pickupAddress: 'Sample pickup road',
      dropAddress: 'Sample drop street',
      evidence: OutcomeEvidence(pickupDistanceKm: km, dropDistanceKm: 6.2),
    );
    return [
      offer(
        'a',
        RidePlatform.uber,
        182,
        Eligibility.eligible,
        AcceptanceState.acceptedConfirmed,
        1.2,
        2,
      ),
      offer(
        'b',
        RidePlatform.rapido,
        38,
        Eligibility.ignored,
        AcceptanceState.ineligible,
        0.9,
        6,
      ),
      offer(
        'c',
        RidePlatform.ola,
        140,
        Eligibility.rejected,
        AcceptanceState.rejected,
        5.4,
        9,
      ),
    ];
  }
}

class _Status extends SubscriptionStatusController {
  _Status(this.paid);
  final bool paid;
  @override
  Future<SubscriptionStatus?> build() async {
    final now = DateTime.now();
    return SubscriptionStatus.fromMap({
      'entitled': true,
      'serverNow': now.millisecondsSinceEpoch,
      'subscription': {
        'status': 'active',
        'expiresAt': now
            .add(const Duration(hours: 18, minutes: 25))
            .millisecondsSinceEpoch,
      },
      'manualPayment': {'allowed': !paid},
      'priceInr': 69,
      'implementation': {'paid': paid, 'priceInr': 100},
      'history': [
        if (paid)
          {
            'kind': 'implementation',
            'amountInr': 100,
            'status': 'captured',
            'verified': true,
            'updatedAt': now.millisecondsSinceEpoch,
          },
        {
          'kind': 'one_time',
          'amountInr': 69,
          'status': 'captured',
          'verified': true,
          'updatedAt': now
              .subtract(const Duration(hours: 5, minutes: 35))
              .millisecondsSinceEpoch,
        },
      ],
    });
  }
}

Map<String, Object?> _platform(String wire, String label, bool on) => {
  'platform': wire,
  'label': label,
  'supported': true,
  'enabled': on,
  'unlimited': false,
  'count': 3,
  'points': on
      ? [
          {'x': 540, 'y': 1900},
        ]
      : <Object?>[],
};

Map<String, Object?> _rule(String wire, String label, int? fare, double? km) =>
    {
      'platform': wire,
      'label': label,
      'minimumFarePaise': fare,
      'maxPickupDistanceKm': km,
      'effectiveMinimumFarePaise': fare ?? 10000,
      'effectiveMaxPickupDistanceKm': km ?? 2.0,
    };

final _native = <String, Map<String, Object?>>{
  'com.shyblack.ride/control': {
    'getPermissions': {
      'accessibilityEnabled': true,
      'overlayGranted': true,
      'notificationsEnabled': true,
      'batteryOptimizationIgnored': true,
    },
    'getMonitoringSnapshot': {
      'status': 'running',
      'minimumFare': 100.0,
      'enabledPlatforms': ['rapido', 'uber', 'ola'],
      'overlayVisible': true,
      'productionAutoAcceptEnabled': true,
      'complianceAuthorized': true,
      'monitoringState': 'monitoring',
    },
    'getPlatformRules': [
      _rule('rapido', 'Rapido', 6000, 1.5),
      _rule('uber', 'Uber', 15000, 3),
      _rule('ola', 'Ola', null, null),
    ],
    'getEntitlementStatus': {
      'valid': true,
      'reason': 'OK',
      'configured': true,
      'sessionRevoked': false,
    },
    'getActionCapabilities': {
      'androidRelease': '15',
      'sdkInt': 35,
      'preference': 'auto',
      'activeProvider': 'accessibility',
      'activeReason': 'Ready',
    },
  },
  'com.shyblack.ride/fasttap': {
    'getState': {
      'methods': {
        'builtInHelper': {'enabled': true, 'status': 'ready'},
        'wirelessAdb': {'enabled': false, 'status': 'off'},
      },
      'active': 'builtInHelper',
      'paired': true,
      'fixedPort': true,
      'automatic': true,
      'developerOptions': true,
      'wirelessDebugging': true,
      'usbDebugging': true,
      'premium': true,
      'supported': true,
      'complianceAuthorized': true,
    },
  },
  'com.shyblack.ride/autoreject': {
    'getState': {
      'enabled': true,
      'premium': true,
      'complianceAuthorized': true,
      'rejects': 4,
    },
  },
  'com.shyblack.ride/multiclicker': {
    'getState': {
      'enabled': true,
      'premium': true,
      'complianceAuthorized': true,
      'serviceRunning': true,
      'intervalMs': 500,
      'platforms': [
        _platform('rapido', 'Rapido', true),
        _platform('uber', 'Uber', true),
        _platform('ola', 'Ola', false),
      ],
    },
  },
  'com.shyblack.ride/reliability': {
    'getBackgroundReliability': {
      'batteryOptimizationIgnored': true,
      'standbyBucket': 'active',
    },
  },
};

/// The app's theme; styles that name no font would use the test font's boxes.
ThemeData _pictureTheme() {
  final t = AppTheme.dark;
  ButtonStyle? roboto(ButtonStyle? s) => s?.copyWith(
    textStyle: WidgetStateProperty.resolveWith(
      (states) => (s.textStyle?.resolve(states) ?? const TextStyle()).copyWith(
        fontFamily: 'Roboto',
      ),
    ),
  );
  return t.copyWith(
    appBarTheme: t.appBarTheme.copyWith(
      titleTextStyle: t.appBarTheme.titleTextStyle?.copyWith(
        fontFamily: 'Roboto',
      ),
    ),
    filledButtonTheme: FilledButtonThemeData(
      style: roboto(t.filledButtonTheme.style),
    ),
    outlinedButtonTheme: OutlinedButtonThemeData(
      style: roboto(t.outlinedButtonTheme.style),
    ),
    textButtonTheme: TextButtonThemeData(
      style: roboto(t.textButtonTheme.style),
    ),
  );
}

/// Fast tap switched on but not paired yet: the page shows the 3 steps.
const _fastTapNotConnected = <String, Object?>{
  'methods': {
    'builtInHelper': {'enabled': true, 'status': 'off'},
    'wirelessAdb': {'enabled': false, 'status': 'off'},
  },
  'paired': false,
  'fixedPort': false,
  'automatic': true,
  'developerOptions': true,
  'wirelessDebugging': true,
  'usbDebugging': true,
  'premium': true,
  'supported': true,
  'complianceAuthorized': true,
};

void main() {
  setUpAll(() async {
    sqfliteFfiInit();
    // Real letters and icons instead of the test font's boxes.
    final flutter = Platform.environment['FLUTTER_ROOT']!;
    final dir = '$flutter/bin/cache/artifacts/material_fonts';
    Future<void> load(String family, List<String> files) async {
      final loader = FontLoader(family);
      for (final f in files) {
        final bytes = File('$dir/$f').readAsBytesSync();
        loader.addFont(Future.value(ByteData.sublistView(bytes)));
      }
      await loader.load();
    }

    await load('Roboto', [
      'roboto-regular.ttf',
      'roboto-medium.ttf',
      'roboto-bold.ttf',
      'roboto-black.ttf',
    ]);
    await load('MaterialIcons', ['materialicons-regular.otf']);
  });

  final screens = <(String, Widget, String?, bool)>[
    ('dashboard', const DashboardPage(), null, true),
    ('permissions', const PermissionsPage(), null, true),
    ('platforms', const PlatformSelectionPage(), null, true),
    ('fare', const FareSettingsPage(), null, true),
    ('pickup', const PickupDistanceSettingsPage(), null, true),
    ('platform_rules', const PlatformRulesPage(), null, true),
    ('monitoring', const MonitoringPage(), null, true),
    ('settings', const SettingsPage(), 'Automatic acceptance', true),
    ('fast_tap', const FastTapPage(), null, true),
    ('fast_tap_setup', const FastTapPage(), 'Connect in 3 steps', true),
    ('auto_reject', const AutoRejectPage(), null, true),
    ('multi_clicker', const MultiClickerPage(), null, true),
    ('action_providers', const ActionCapabilitiesPage(), null, true),
    ('history', const RideHistoryPage(), null, true),
    ('upi_safety', const UpiSafetyPage(), null, true),
    ('reliability', const BackgroundReliabilityPage(), null, true),
    ('subscription', const SubscriptionPage(), null, true),
    (
      'implementation_pay',
      const SubscriptionPage(),
      'Implementation charges',
      false,
    ),
    (
      'implementation_paid',
      const SubscriptionPage(),
      'Implementation charges',
      true,
    ),
  ];

  for (final (name, page, scrollTo, paid) in screens) {
    testWidgets('guide picture: $name', (tester) async {
      debugDefaultTargetPlatformOverride = TargetPlatform.android;
      tester.view.physicalSize = const Size(400, 780);
      tester.view.devicePixelRatio = 1;
      addTearDown(tester.view.reset);
      for (final MapEntry(key: channel, value: replies) in _native.entries) {
        tester.binding.defaultBinaryMessenger.setMockMethodCallHandler(
          MethodChannel(channel),
          (call) async =>
              name == 'fast_tap_setup' && channel.endsWith('/fasttap')
              ? _fastTapNotConnected
              : replies[call.method],
        );
      }
      final dir = (await tester.runAsync(
        () => Directory.systemTemp.createTemp('shyblack-pictures'),
      ))!;
      final db = (await tester.runAsync(
        () => AppDatabase.open(
          databasePath: '${dir.path}/g.db',
          factory: databaseFactoryFfi,
        ),
      ))!;
      await tester.runAsync(() async {
        for (final (k, v) in [
          ('minimum_fare', '100.00'),
          ('minimum_fare_paise', '10000'),
          ('max_pickup_distance_km', '2.0'),
          ('automatic_acceptance_enabled', 'true'),
        ]) {
          await db.insert('settings', {
            'key': k,
            'value': v,
          }, conflictAlgorithm: ConflictAlgorithm.replace);
        }
      });
      final shot = GlobalKey();
      try {
        await tester.pumpWidget(
          ProviderScope(
            overrides: [
              databaseProvider.overrideWith((ref) async => db),
              offersProvider.overrideWith(_Offers.new),
              subscriptionStatusProvider.overrideWith(() => _Status(paid)),
            ],
            child: RepaintBoundary(
              key: shot,
              child: MaterialApp(
                debugShowCheckedModeBanner: false,
                theme: _pictureTheme(),
                home: page is DashboardPage || page is RideHistoryPage
                    ? Scaffold(body: page)
                    : page,
              ),
            ),
          ),
        );
        for (var i = 0; i < 25; i++) {
          await tester.runAsync(
            () => Future<void>.delayed(const Duration(milliseconds: 20)),
          );
          await tester.pump(const Duration(milliseconds: 50));
        }
        if (scrollTo != null) {
          await tester.scrollUntilVisible(
            find.text(scrollTo).first,
            200,
            scrollable: find.byType(Scrollable).first,
          );
          await Scrollable.ensureVisible(
            tester.element(find.text(scrollTo).first),
            alignment: 0.05,
          );
          await tester.pump();
        }
        final boundary =
            shot.currentContext!.findRenderObject()! as RenderRepaintBoundary;
        await tester.runAsync(() async {
          final image = await boundary.toImage(pixelRatio: 1.5);
          final data = await image.toByteData(format: ui.ImageByteFormat.png);
          File(
            'assets/guide/$name.png',
          ).writeAsBytesSync(data!.buffer.asUint8List());
        });
      } finally {
        await tester.pumpWidget(const SizedBox());
        await tester.runAsync(() => db.close());
        debugDefaultTargetPlatformOverride = null;
      }
    });
  }
}
