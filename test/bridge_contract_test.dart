import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/detection_event.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/outcome_evidence.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/features/ride_history/offers_controller.dart';

/// Phase 2 (UNIT): Kotlin → Flutter serialization (required tests 5 and 6).
/// The same fixture pins the key list on the Kotlin side
/// (ContractFixtureTest.kt), so a renamed key fails one of the two suites.
void main() {
  final contract =
      jsonDecode(
            File(
              'test/fixtures/native_bridge_contract.json',
            ).readAsStringSync(),
          )
          as Map<String, dynamic>;
  Map<Object?, Object?> sample(String key) =>
      Map<Object?, Object?>.from(contract[key] as Map);

  test('detection sample carries every contract key', () {
    final keys = (contract['detectionKeys'] as List).cast<String>();
    expect(sample('sampleDetection').keys.toSet(), keys.toSet());
  });

  test('state event sample carries every contract key', () {
    final keys = (contract['stateEventKeys'] as List).cast<String>();
    expect(sample('sampleStateEvent').keys.toSet(), keys.toSet());
  });

  test('detection evidence fields deserialize', () {
    final detection = NativeDetection.fromMap(sample('sampleDetection'));
    final evidence = detection.evidence;
    expect(evidence.pickupDistanceKm, isNull);
    expect(evidence.pickupStatus, 'DISTANCE_NOT_VISIBLE');
    expect(evidence.pickupSource, 'none');
    expect(evidence.decisionCode, 'pickup_unreadable');
    expect(evidence.autoDecision, isFalse);
    expect(evidence.safetyResult, 'not_reached');
    expect(evidence.dispatchResult, 'not_reached');
    expect(evidence.interactionMode, 'auto');
    expect(evidence.notificationStatus, 'posted');
    final offer = detection.toRideOffer();
    expect(offer.evidence.decisionCode, 'pickup_unreadable');
    expect(offer.acceptanceState, AcceptanceState.driverActionRequired);
  });

  test('legacy detection without new keys yields empty evidence', () {
    final detection = NativeDetection.fromMap(sample('sampleDetectionLegacy'));
    expect(detection.evidence.isEmpty, isTrue);
    expect(detection.toRideOffer().evidence.isEmpty, isTrue);
  });

  test('wrong types are treated as absent, never coerced', () {
    final map = sample('sampleDetection')
      ..['autoDecision'] = 'true'
      ..['pickupDistanceKm'] = null
      ..['decisionCode'] = '';
    final evidence = NativeDetection.fromMap(map).evidence;
    expect(evidence.autoDecision, isNull);
    expect(evidence.decisionCode, isNull);
  });

  test('state event detail deserializes', () {
    final event = NativeStateEvent.fromMap(sample('sampleStateEvent'));
    expect(event.state, 'acceptanceFailed');
    expect(event.stage, 'dispatch_blocked');
    expect(
      event.reason,
      'failed_foreground_platform_conflict:com.ubercab.driver',
    );
    expect(event.actionMethod, isNull);
    final detail = OffersController.eventDetail(event)!;
    expect(detail.outcomeStage, 'dispatch_blocked');
    expect(detail.pickupStatus, isNull);
  });

  test('legacy state event has no detail', () {
    final event = NativeStateEvent.fromMap(sample('sampleStateEventLegacy'));
    expect(event.stage, isNull);
    expect(event.reason, isNull);
    expect(OffersController.eventDetail(event), isNull);
  });

  test('evidence survives the SQLite row mapping', () {
    final offer = NativeDetection.fromMap(
      sample('sampleDetection'),
    ).toRideOffer();
    final restored = RideOffer.fromMap(offer.toMap());
    expect(restored.evidence.toColumns(), offer.evidence.toColumns());
    expect(restored.evidence.autoDecision, isFalse);
  });

  test('every evidence column is mapped both ways', () {
    const evidence = OutcomeEvidence(
      pickupDistanceKm: 1.3,
      pickupStatus: 'KNOWN_DISTANCE',
      pickupSource: 'pair_order',
      decisionCode: 'approved',
      autoDecision: true,
      safetyResult: 'allowed',
      dispatchResult: 'real_action_dispatched',
      interactionMode: 'auto',
      actionMethod: 'node',
      outcomeStage: 'verification',
      outcomeReason: 'verify_confirmed',
      verificationSource: 'ocr',
      verificationResult: 'CONFIRMED',
      verificationEvidence: 'attempt=1',
      notificationStatus: 'posted',
      dropDistanceKm: 4.8,
    );
    final columns = evidence.toColumns();
    // v6 evidence columns plus the v7 notification and v8 drop-distance columns.
    expect(columns.keys.toSet(), {
      ...OutcomeEvidence.columns.keys,
      ...OutcomeEvidence.v7Columns.keys,
      ...OutcomeEvidence.v8Columns.keys,
    });
    expect(columns.values.every((value) => value != null), isTrue);
    expect(OutcomeEvidence.fromColumns(columns).toColumns(), columns);
  });
}
