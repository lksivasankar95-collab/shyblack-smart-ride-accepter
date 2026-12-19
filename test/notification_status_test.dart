import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/compliance.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_ride_offer_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/dashboard_stats.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/detection_event.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// 2026-12-12 notification recovery (UNIT, synthetic data): per-offer
/// notification status, schema v7 migration and compliance-gate wording.
void main() {
  setUpAll(sqfliteFfiInit);

  RideOffer offer(
    String id, {
    String? notification,
    String? reason,
    AcceptanceState state = AcceptanceState.driverActionRequired,
    Eligibility eligibility = Eligibility.eligible,
  }) => RideOffer(
    id: id,
    platform: RidePlatform.rapido,
    fare: 63,
    detectedAt: DateTime(2026, 12, 12, 18, 54),
    eligibility: eligibility,
    acceptanceState: state,
    evidence: OutcomeEvidence(
      notificationStatus: notification,
      outcomeReason: reason,
    ),
  );

  group('schema v7', () {
    late Directory dir;
    setUp(() async => dir = await Directory.systemTemp.createTemp('sb-v7'));
    tearDown(() => dir.delete(recursive: true));

    test('v6 database with 51 offers upgrades without losing a row', () async {
      final path = '${dir.path}/v6.db';
      // Build a genuine v6 file: current schema minus the v7 and v8 columns.
      var db = await AppDatabase.open(
        databasePath: path,
        factory: databaseFactoryFfi,
      );
      final repo = SqliteRideOfferRepository(db);
      for (var i = 0; i < 51; i++) {
        await repo.insert(offer('h$i'));
      }
      await db.execute('ALTER TABLE offers DROP COLUMN notification_status');
      await db.execute('ALTER TABLE offers DROP COLUMN drop_distance_km');
      await db.setVersion(6);
      await db.close();

      db = await AppDatabase.open(
        databasePath: path,
        factory: databaseFactoryFfi,
      );
      // 2026-12-19: current schema is v9 (history tables only).
      expect(await db.getVersion(), 9);
      final rows = await SqliteRideOfferRepository(db).query();
      expect(rows, hasLength(51));
      expect(rows.every((o) => o.evidence.notificationStatus == null), isTrue);
      await db.close();
    });

    test('native notification status is stored and read back', () async {
      final db = await AppDatabase.open(
        databasePath: '${dir.path}/fresh.db',
        factory: databaseFactoryFfi,
      );
      final detection = NativeDetection.fromMap({
        'id': 'n1',
        'platform': 'uber',
        'fare': 90.06,
        'farePaise': 9006,
        'detectedAt': DateTime(2026, 12, 12).millisecondsSinceEpoch,
        'eligibility': 'eligible',
        'confidence': 0.9,
        'notificationStatus': 'posted',
      });
      final repo = SqliteRideOfferRepository(db);
      await repo.insert(detection.toRideOffer());
      final stored = (await repo.query()).single;
      expect(stored.evidence.notificationStatus, 'posted');
      await db.close();
    });
  });

  group('wording', () {
    test('compliance-gate reasons are explained, never shown raw', () {
      expect(
        OutcomeReasonText.describe('blocked_by_compliance_gate'),
        'Automatic acceptance unavailable — platform authorization required',
      );
      expect(
        OutcomeReasonText.describe(
          'simulated_not_executed:blocked_by_compliance_gate',
        ),
        contains('platform authorization required'),
      );
      expect(
        Disclosures.autoAcceptDisabled,
        startsWith(
          'Automatic acceptance unavailable — platform authorization required',
        ),
      );
    });

    test('a gate-withheld offer is labelled as such, never as accepted', () {
      final o = offer(
        'g1',
        state: AcceptanceState.actionSimulated,
        reason: 'simulated_not_executed:blocked_by_compliance_gate',
      );
      final outcome = OfferOutcomeX.of(o);
      expect(outcome.isPlatformVerified, isFalse);
      expect(outcome.tapSent, isFalse);
      expect(
        OutcomeReasonText.outcomeLabel(outcome, o.evidence),
        'Auto-accept unavailable — authorization required',
      );
      expect(
        OutcomeReasonText.outcomeLabel(OfferOutcome.eligible, o.evidence),
        OfferOutcome.eligible.label,
      );
    });

    test('notification statuses have plain text; null stays unreported', () {
      expect(OutcomeReasonText.notification('posted'), 'Notification sent');
      expect(
        OutcomeReasonText.notification('permission_denied'),
        contains('permission'),
      );
      expect(OutcomeReasonText.notification(null), isNull);
    });
  });

  test('dashboard counts notified, undelivered and gate-withheld offers', () {
    final stats = DashboardStats.fromOffers([
      offer('a', notification: 'posted'),
      offer('b', notification: 'posted'),
      offer('c', notification: 'channel_blocked'),
      offer('d'),
      offer(
        'e',
        state: AcceptanceState.actionSimulated,
        reason: 'simulated_not_executed:blocked_by_compliance_gate',
      ),
      offer('f', eligibility: Eligibility.ignored),
    ], day: DateTime(2026, 12, 12));
    expect(stats.notified, 2);
    expect(stats.notificationFailed, 1);
    expect(stats.complianceBlocked, 1);
    expect(stats.accepted, 0);
  });
}
