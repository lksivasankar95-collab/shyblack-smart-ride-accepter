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

    test('rejects empty, zero, negative, non-finite and oversized values', () {
      expect(AppSettings.isValidPickupDistance(0), isFalse);
      expect(AppSettings.isValidPickupDistance(-1), isFalse);
      expect(AppSettings.isValidPickupDistance(double.nan), isFalse);
      expect(AppSettings.isValidPickupDistance(double.infinity), isFalse);
      expect(AppSettings.isValidPickupDistance(50.01), isFalse);
    });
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
        expect(
          outside.eligibility,
          Eligibility.rejected,
          reason: '$platform',
        );
      }
    });
  });
}
