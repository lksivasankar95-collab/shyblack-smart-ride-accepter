import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/diagnostics_snapshot.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/diagnostics/diagnostics_export.dart';

/// Phase 3 (UNIT): diagnostics export redaction (required test 10).
/// All values below are synthetic.
void main() {
  final now = DateTime.utc(2026, 12, 12, 10, 7, 42, 123);

  const phone = '+91 98765 43210';
  const email = 'driver.person@example.com';
  const uuid = '3f2504e0-4f89-11d3-9a0c-0305e82c3301';
  const pickup = '12 MG Road, Indiranagar, Bengaluru';
  const drop = 'Flat 4B, Lake View Apartments';
  const dedupe = 'k1:rapido|5000|secret-dedupe';
  const fingerprint = 'rapido|50.00|fingerprint-secret';
  const serial = 'ZN5224DQ2V';
  const androidId = '9774d56d682e549c';

  RideOffer offer(int index) => RideOffer(
    id: uuid,
    platform: RidePlatform.rapido,
    fare: 50,
    detectedAt: now.subtract(Duration(minutes: index)),
    eligibility: Eligibility.eligible,
    confidence: 0.82,
    fingerprint: fingerprint,
    dedupeKey: dedupe,
    pickupAddress: pickup,
    dropAddress: drop,
    riderRating: 4.87,
    paymentType: 'Cash',
    category: 'Bike',
    actionLabel: 'Accept $phone',
    decisionReason: 'Rider $email at $pickup',
    failureReason: 'Exception: $email',
    acceptanceState: AcceptanceState.acceptanceFailed,
    evidence: OutcomeEvidence(
      pickupDistanceKm: 1.2345,
      pickupStatus: 'KNOWN_DISTANCE',
      decisionCode: 'approved',
      outcomeStage: 'dispatch_blocked',
      outcomeReason: 'failed_foreground_platform_conflict:com.ubercab.driver',
      // Hostile values in evidence must also be cleaned.
      verificationEvidence: 'call $phone mail $email id $uuid',
    ),
  );

  final device = <Object?, Object?>{
    'manufacturer': 'motorola',
    'model': 'moto g57 power',
    'androidRelease': '17',
    'sdkInt': 37,
    'serial': serial,
    'androidId': androidId,
    'accountEmail': email,
    'accessibilityEnabled': true,
    'fontScale': 1.15,
    'platforms': [
      {
        'platform': 'rapido',
        'installed': true,
        'appVersion': '8.1.2',
        'evidence': 'verified_on_one_device',
        'phone': phone,
      },
    ],
  };

  final diagnostics = const DiagnosticsSnapshot(
    lastError: 'Crash near $pickup for $email',
    lastEventPackage: 'com.whatsapp',
    lastDecisionReason: 'Rider $phone',
    eventCount: 12,
  );

  String build() => DiagnosticsExport.encode(
    DiagnosticsExport.build(
      deviceReport: device,
      settings: const AppSettings(),
      diagnostics: diagnostics,
      offers: [for (var i = 0; i < 60; i++) offer(i)],
      now: now,
    ),
  );

  test('export contains no personal data or identifiers', () {
    final text = build();
    final leaks = DiagnosticsRedactor.findLeaks(
      text,
      known: [
        phone,
        '9876543210',
        email,
        uuid,
        pickup,
        'MG Road',
        drop,
        'Lake View',
        dedupe,
        'secret-dedupe',
        fingerprint,
        'fingerprint-secret',
        serial,
        androidId,
        'com.whatsapp',
        '4.87',
        'Cash',
        'Exception',
      ],
    );
    expect(leaks, isEmpty, reason: leaks.join('\n'));
  });

  test('export keeps the diagnostic signal', () {
    final text = build();
    expect(text, contains('"model": "moto g57 power"'));
    expect(text, contains('"sdkInt": 37'));
    expect(text, contains('"decisionCode": "approved"'));
    expect(text, contains('"outcome": "ACTION_BLOCKED"'));
    expect(text, contains('failed_foreground_platform_conflict'));
    expect(text, contains('"pickupKm": 1.2'));
    expect(text, contains('"actionLabel": "Accept"'));
    expect(text, contains('"evidence": "verified_on_one_device"'));
  });

  test('times are rounded to the minute and offers are capped', () {
    final export = DiagnosticsExport.build(
      deviceReport: device,
      settings: const AppSettings(),
      diagnostics: diagnostics,
      offers: [for (var i = 0; i < 60; i++) offer(i)],
      now: now,
    );
    expect(export['generatedAt'], '2026-12-12T10:07:00.000Z');
    final offers = export['recentOffers'] as List;
    expect(offers, hasLength(DiagnosticsExport.maxOffers));
    final first = offers.first as Map;
    expect(first['seq'], 1);
    expect(first.containsKey('id'), isFalse);
    expect(first.containsKey('pickupAddress'), isFalse);
    expect(first.containsKey('dedupeKey'), isFalse);
    expect(first.containsKey('fingerprint'), isFalse);
  });

  group('redactor', () {
    test('detects phones, emails and uuids', () {
      expect(DiagnosticsRedactor.findLeaks('{"a": "$phone"}'), isNotEmpty);
      expect(DiagnosticsRedactor.findLeaks('{"a": "9876543210"}'), isNotEmpty);
      expect(DiagnosticsRedactor.findLeaks('{"a": "$email"}'), isNotEmpty);
      expect(DiagnosticsRedactor.findLeaks('{"a": "$uuid"}'), isNotEmpty);
    });

    test('allows timestamps, versions and counts', () {
      expect(
        DiagnosticsRedactor.findLeaks(
          '{"at": "2026-12-12T10:07:00.000Z", "v": "1.0.14", "n": 123456789}',
        ),
        isEmpty,
      );
    });

    test('scrub removes contact data', () {
      final scrubbed = DiagnosticsRedactor.scrub('x $phone $email $uuid y');
      expect(scrubbed, isNot(contains('98765')));
      expect(scrubbed, isNot(contains('@')));
      expect(scrubbed, isNot(contains('4f89')));
      expect(scrubbed, startsWith('x '));
    });
  });

  test('Fix 3: journal lines export without ids or long numbers', () {
    const id = '3f2b8c1e-1a2b-4c3d-9e8f-0123456789ab';
    final export = DiagnosticsExport.build(
      deviceReport: {
        'eventJournalCritical': [
          '{"t":1765700135000,"e":"accept-dispatch","id":"$id","platform":"rapido"}',
          '{"t":1765700137000,"e":"accept-verify","id":"$id","outcome":"FAILED","final":"true","reason":"verify_failed"}',
          '{"t":1765700138000,"e":"detect","id":"other","farePaise":"98765432101"}',
          'not json',
        ],
        'eventJournalBytes': 2048,
      },
      settings: const AppSettings(),
      diagnostics: const DiagnosticsSnapshot(),
      offers: const [],
      now: now,
    );
    final journal = export['eventJournal']! as List;
    expect(journal, hasLength(3));
    final first = journal[0] as Map;
    final second = journal[1] as Map;
    expect(first['offer'], 'o1');
    expect(second['offer'], 'o1');
    expect(second['reason'], 'verify_failed');
    expect((journal[2] as Map)['offer'], 'o2');
    expect((journal[2] as Map).containsKey('farePaise'), isFalse);
    final text = DiagnosticsExport.encode(export);
    expect(text.contains(id), isFalse);
    expect(DiagnosticsRedactor.findLeaks(text), isEmpty);
  });
}
