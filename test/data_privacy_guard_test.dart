import 'dart:io';

import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/compliance.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/policy_page.dart';

/// LOCAL DATA PRIVACY (permanent owner rule, 2026-12-19; see CLAUDE.md).
/// Ride-related data must never reach a server; the backend is for payments
/// only. A failure here is RELEASE-BLOCKING: do not weaken it. Extend the
/// allow-lists only for payment/account code, never for ride data.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();

  Iterable<File> sources(String root, String ext) => Directory(root)
      .listSync(recursive: true)
      .whereType<File>()
      .where((f) => f.path.endsWith(ext));

  String rel(File f) => f.path.replaceAll('\\', '/');

  /// The ONLY source files allowed to reach the network (payment/account).
  const networkAllowList = {
    'lib/features/subscription/subscription_api.dart',
    'lib/features/admin/admin_api.dart',
    'android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/entitlement/EntitlementRefresher.kt',
  };

  /// Fast tap helper (2026-12-23): talks to this phone itself on 127.0.0.1.
  /// Not a network permission: the test below checks these files can reach no
  /// other address and hold no ride data.
  const loopbackOnly = {
    'fasttap/TapHelperServer.kt',
    'fasttap/TapHelperClient.kt',
  };

  final networkApi = RegExp(
    r'package:cloud_functions|package:cloud_firestore|package:http/|package:dio|'
    r'package:firebase_analytics|package:firebase_crashlytics|package:firebase_database|'
    r'package:firebase_storage|HttpURLConnection|java\.net\.URL\b|okhttp|java\.net\.Socket|'
    r'FirebaseFirestore|FirebaseAnalytics|FirebaseCrashlytics',
  );

  test('only allow-listed payment/account files can reach the network', () {
    final offenders = [
      for (final f in [
        ...sources('lib', '.dart'),
        ...sources('android/app/src/main/kotlin', '.kt'),
      ])
        if (networkApi.hasMatch(f.readAsStringSync()) &&
            !networkAllowList.any((a) => rel(f).endsWith(a)) &&
            !loopbackOnly.any((a) => rel(f).endsWith(a)))
          rel(f),
    ];
    expect(offenders, isEmpty, reason: 'ride data must stay on the device');
  });

  test('fast tap files stay on 127.0.0.1 and hold no ride data', () {
    final files = sources('android/app/src/main/kotlin', '.kt')
        .where((f) => rel(f).contains('/fasttap/'))
        .toList();
    expect(files.length, greaterThanOrEqualTo(6));
    final ride = RegExp(
      r'ride_offer|RideOffer|acceptance_events|action_attempts|\bfare\b|pickup|OcrService',
      caseSensitive: false,
    );
    for (final file in files) {
      final text = file.readAsStringSync();
      expect(ride.hasMatch(text), isFalse, reason: rel(file));
      expect(RegExp(r'https?://').hasMatch(text), isFalse, reason: rel(file));
      final hosts = RegExp(r'\b\d{1,3}(?:\.\d{1,3}){3}\b')
          .allMatches(text)
          .map((m) => m.group(0));
      expect(hosts.every((h) => h == '127.0.0.1'), isTrue, reason: rel(file));
    }
    for (final name in loopbackOnly) {
      final text = files
          .firstWhere((f) => rel(f).endsWith(name))
          .readAsStringSync();
      expect(text.contains('"127.0.0.1"'), isTrue, reason: name);
    }
  });

  test('network files never touch ride storage', () {
    final ride = RegExp(
      r'ride_offer|offers_repository|app_database|AppDatabase|DetectionStore|'
      r'RideOffer\b|acceptance_events|action_attempts|OcrService|fare|pickup',
      caseSensitive: false,
    );
    for (final path in networkAllowList) {
      final text = File(path).readAsStringSync();
      expect(ride.hasMatch(text), isFalse, reason: path);
    }
  });

  test('no analytics, crash reporting or cloud database packages', () {
    final pubspec = File('pubspec.yaml').readAsStringSync();
    for (final pkg in [
      'cloud_firestore',
      'firebase_analytics',
      'firebase_crashlytics',
      'firebase_database',
      'firebase_storage',
      'sentry',
      'dio:',
      'http:',
    ]) {
      expect(pubspec.contains(pkg), isFalse, reason: pkg);
    }
    final gradle = File('android/app/build.gradle.kts').readAsStringSync();
    for (final dep in [
      'firebase-analytics',
      'firebase-crashlytics',
      'firebase-firestore',
    ]) {
      expect(gradle.contains(dep), isFalse, reason: dep);
    }
  });

  test('backend code has no ride-history fields', () {
    final ride = RegExp(
      r'\b(fare|pickup|ocr|dropAddress|drop_address|acceptance_events|'
      r'action_attempts|ride_history|rideHistory|ride_offers)\b',
      caseSensitive: false,
    );
    final offenders = [
      for (final f in sources('functions/src', '.ts'))
        if (ride.hasMatch(f.readAsStringSync())) rel(f),
    ];
    expect(offenders, isEmpty);
  });

  test('ride data is excluded from cloud backup and device transfer', () {
    final manifest = File(
      'android/app/src/main/AndroidManifest.xml',
    ).readAsStringSync();
    expect(manifest, contains('android:allowBackup="false"'));
    final rules = File(
      'android/app/src/main/res/xml/data_extraction_rules.xml',
    ).readAsStringSync();
    for (final domain in ['database', 'sharedpref', 'file', 'root']) {
      expect(
        RegExp(
          '<exclude domain="$domain" path="." />',
        ).allMatches(rules).length,
        2,
        reason: '$domain excluded from cloud-backup and device-transfer',
      );
    }
  });

  group('third-party platform disclaimer', () {
    test('is a bundled policy with the owner text', () async {
      expect(Policy.values, contains(Policy.disclaimer));
      final text = await rootBundle.loadString(Policy.disclaimer.asset);
      expect(
        text,
        contains(
          'not affiliated with, endorsed by, or officially connected to',
        ),
      );
      expect(
        text,
        contains('Only the respective third-party platform can confirm'),
      );
      expect(text, contains('does not bypass platform security mechanisms'));
      expect(
        Disclosures.thirdPartyDisclaimer,
        contains('does not guarantee ride acceptance'),
      );
    });

    test('website terms carry the same disclaimer', () {
      final terms = File('website/terms.html').readAsStringSync();
      expect(terms, contains('Third-Party Ride Platform Disclaimer'));
      expect(
        terms,
        contains('Only the respective third-party platform can confirm'),
      );
    });
  });
}
