import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_detection/fare_decision_engine.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_detection/pickup_distance.dart';

String offerText(double pickupKm) {
  return 'New ride request\n'
      'Fare ₹100\n'
      'Pickup ${pickupKm.toStringAsFixed(1)} km\n'
      'Drop 6.0 km\n'
      'Accept ride';
}

void main() {
  group('PickupDistance parser', () {
    test('parses decimal and whole kilometre values', () {
      expect(PickupDistance.parseKm('0.6 km'), 0.6);
      expect(PickupDistance.parseKm('2 km'), 2);
      expect(PickupDistance.parseKm('1,5 km'), 1.5);
    });

    test('rejects missing or non-positive distances', () {
      expect(PickupDistance.parseKm(null), isNull);
      expect(PickupDistance.parseKm(''), isNull);
      expect(PickupDistance.parseKm('0 km'), isNull);
      expect(PickupDistance.parseKm('not a distance'), isNull);
    });

    test('extracts pickup distance from offer text', () {
      expect(PickupDistance.fromText('Pickup 1.5 km\nDrop 6 km'), 1.5);
      expect(PickupDistance.fromText('Pickup: 7 min (0.6 km)'), 0.6);
      expect(PickupDistance.fromText('Drop 6 km only'), isNull);
    });

    test('compares distances against the configured limit', () {
      expect(PickupDistance.exceedsLimit(2.5, 2), isTrue);
      expect(PickupDistance.exceedsLimit(2, 2), isFalse);
      expect(PickupDistance.exceedsLimit(1.5, 2), isFalse);
      expect(PickupDistance.exceedsLimit(4, 5), isFalse);
      expect(PickupDistance.exceedsLimit(null, 2), isFalse);
    });
  });

  group('Pickup distance validation', () {
    test('accepts positive values up to the configured maximum', () {
      expect(AppSettings.isValidPickupDistance(2), isTrue);
      expect(AppSettings.isValidPickupDistance(1.5), isTrue);
      expect(AppSettings.isValidPickupDistance(50), isTrue);
    });

    test(
      'rejects negative, non-finite and oversized values; 0 km is valid',
      () {
        // 1.0.51 (owner: pickup 0–10 km): 0 km is a real limit.
        expect(AppSettings.isValidPickupDistance(0), isTrue);
        expect(AppSettings.isValidPickupDistance(-1), isFalse);
        expect(AppSettings.isValidPickupDistance(double.nan), isFalse);
        expect(AppSettings.isValidPickupDistance(double.infinity), isFalse);
        expect(AppSettings.isValidPickupDistance(50.01), isFalse);
      },
    );
  });

  group('FareDecisionEngine pickup gate', () {
    final engine = FareDecisionEngine();

    FareDecision evaluate(double pickupKm, double configuredKm) {
      return engine.evaluateText(
        rawText: offerText(pickupKm),
        platform: RidePlatform.uber,
        minimumFare: 50,
        maxPickupDistanceKm: configuredKm,
      );
    }

    test('1.5 km is eligible when configured distance is 2 km', () {
      expect(evaluate(1.5, 2).eligibility, Eligibility.eligible);
    });

    test('2.5 km is rejected when configured distance is 2 km', () {
      final decision = evaluate(2.5, 2);
      expect(decision.eligibility, Eligibility.rejected);
      expect(decision.reason, contains('Pickup distance'));
    });

    test('4 km is eligible when configured distance is 5 km', () {
      expect(evaluate(4, 5).eligibility, Eligibility.eligible);
    });

    test('missing pickup distance preserves existing fare behavior', () {
      final decision = engine.evaluateText(
        rawText: 'New ride request\nFare ₹100\nAccept ride',
        platform: RidePlatform.uber,
        minimumFare: 50,
        maxPickupDistanceKm: 2,
      );
      expect(decision.eligibility, Eligibility.eligible);
    });

    test('all supported platforms use the same configured distance', () {
      for (final platform in RidePlatform.values) {
        final within = engine.evaluateText(
          rawText: offerText(1.5),
          platform: platform,
          minimumFare: 50,
          maxPickupDistanceKm: 2,
        );
        final outside = engine.evaluateText(
          rawText: offerText(2.5),
          platform: platform,
          minimumFare: 50,
          maxPickupDistanceKm: 2,
        );
        expect(within.eligibility, Eligibility.eligible, reason: '$platform');
        expect(outside.eligibility, Eligibility.rejected, reason: '$platform');
      }
    });
  });

  group('PickupDistance status', () {
    test('known text distance', () {
      final result = PickupDistance.resolveResult(
        'Pickup: 7 min (0.6 km)',
        null,
      );
      expect(result.status, PickupDistanceStatus.knownDistance);
      expect(result.distanceKm, 0.6);
      expect(result.source, 'text');
    });

    test('distance not visible when only a per-km rate is present', () {
      final result = PickupDistance.resolveResult(
        'Uber\nBike\nRs.82.66\nRs.13.01/km\nMatch',
        null,
      );
      expect(result.status, PickupDistanceStatus.distanceNotVisible);
      expect(result.distanceKm, isNull);
    });

    test('never treats the per-km rate as pickup distance', () {
      expect(PickupDistance.fromText('Pickup Rs.13.01/km'), isNull);
      expect(
        PickupDistance.resolveResult('Pickup Rs.13.01/km', null).status,
        PickupDistanceStatus.extractionFailed,
      );
      expect(PickupDistance.parseKm('13.01 km / km'), isNull);
    });

    test('ignores the drop distance', () {
      expect(PickupDistance.fromText('Drop 6 km only'), isNull);
      expect(
        PickupDistance.resolveResult('Drop 6 km only', null).status,
        PickupDistanceStatus.distanceNotVisible,
      );
    });

    test('parses the Tamil kilometre unit', () {
      expect(PickupDistance.fromText('Pickup 1.2 கி.மீ'), 1.2);
    });

    test('invalid non-positive visible distance', () {
      final result = PickupDistance.resolveResult('Pickup 0 km', null);
      expect(result.status, PickupDistanceStatus.invalidDistance);
      expect(result.distanceKm, isNull);
    });

    test('extraction failure for a malformed extracted field', () {
      final result = PickupDistance.resolveResult('Pickup soon', 'soon');
      expect(result.status, PickupDistanceStatus.extractionFailed);
      expect(result.distanceKm, isNull);
    });

    test('invalid extracted token', () {
      final result = PickupDistance.resolveResult('Pickup soon', '0 km');
      expect(result.status, PickupDistanceStatus.invalidDistance);
    });

    test('extracted field wins over text', () {
      final result = PickupDistance.resolveResult('Pickup 1.4 km', '0.6 km');
      expect(result.status, PickupDistanceStatus.knownDistance);
      expect(result.distanceKm, 0.6);
      expect(result.source, 'extracted');
    });
  });
}
