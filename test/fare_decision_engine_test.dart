import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_detection/fare_decision_engine.dart';

void main() {
  final engine = FareDecisionEngine();

  FareDecision evaluate(double? fare, {double confidence = 0.9}) {
    return engine.evaluateFare(
      fare: fare,
      confidence: confidence,
      minimumFare: 50,
    );
  }

  group('FareDecisionEngine', () {
    test('fare below minimum is ignored', () {
      expect(evaluate(35).eligibility, Eligibility.ignored);
      expect(evaluate(49).eligibility, Eligibility.ignored);
      expect(evaluate(49.99).eligibility, Eligibility.ignored);
    });

    test('fare exactly equal to minimum is eligible', () {
      expect(evaluate(50).eligibility, Eligibility.eligible);
    });

    test('fare above minimum is eligible', () {
      expect(evaluate(50.50).eligibility, Eligibility.eligible);
      expect(evaluate(75).eligibility, Eligibility.eligible);
      expect(evaluate(120).eligibility, Eligibility.eligible);
    });

    test('missing fare is rejected', () {
      expect(evaluate(null).eligibility, Eligibility.rejected);
    });

    test('invalid fare values are rejected', () {
      expect(evaluate(0).eligibility, Eligibility.rejected);
      expect(evaluate(-10).eligibility, Eligibility.rejected);
      expect(evaluate(double.nan).eligibility, Eligibility.rejected);
    });

    test('decimal fare equal to minimum is eligible', () {
      expect(evaluate(50.0).eligibility, Eligibility.eligible);
      expect(evaluate(50.25).eligibility, Eligibility.eligible);
      expect(evaluate(49.99).eligibility, Eligibility.ignored);
    });

    test('₹80 paise boundaries are exact', () {
      final decision = engine.evaluateFare(
        fare: 79.99,
        confidence: 0.93,
        minimumFare: 80,
      );
      expect(decision.eligibility, Eligibility.ignored);

      expect(
        engine
            .evaluateFare(fare: 80, confidence: 0.93, minimumFare: 80)
            .eligibility,
        Eligibility.eligible,
      );
      expect(
        engine
            .evaluateFare(fare: 80.01, confidence: 0.93, minimumFare: 80)
            .eligibility,
        Eligibility.eligible,
      );
      expect(
        engine
            .evaluateFare(
              fare: 79.99,
              farePaise: 7999,
              confidence: 0.93,
              minimumFare: 80,
              minimumFarePaise: 8000,
            )
            .eligibility,
        Eligibility.ignored,
      );
    });

    test('mandatory paise matrix for configured minimums', () {
      for (final minimum in [30, 50, 80, 100]) {
        final minimumPaise = minimum * 100;
        final below = engine.evaluateFare(
          fare: (minimumPaise - 1) / 100,
          farePaise: minimumPaise - 1,
          confidence: 0.95,
          minimumFare: minimum.toDouble(),
          minimumFarePaise: minimumPaise,
        );
        expect(
          below.eligibility,
          Eligibility.ignored,
          reason: '₹$minimum - ₹0.01 must be rejected',
        );

        final equal = engine.evaluateFare(
          fare: minimum.toDouble(),
          farePaise: minimumPaise,
          confidence: 0.95,
          minimumFare: minimum.toDouble(),
          minimumFarePaise: minimumPaise,
        );
        expect(
          equal.eligibility,
          Eligibility.eligible,
          reason: '₹$minimum exactly must be eligible',
        );

        final above = engine.evaluateFare(
          fare: (minimumPaise + 1) / 100,
          farePaise: minimumPaise + 1,
          confidence: 0.95,
          minimumFare: minimum.toDouble(),
          minimumFarePaise: minimumPaise,
        );
        expect(
          above.eligibility,
          Eligibility.eligible,
          reason: '₹$minimum + ₹0.01 must be eligible',
        );
      }
    });

    test('low confidence is rejected', () {
      expect(evaluate(75, confidence: 0.4).eligibility, Eligibility.rejected);
    });

    test('ambiguous fare is rejected even when value is present', () {
      final decision = engine.evaluateFare(
        fare: 75,
        confidence: 0.95,
        minimumFare: 50,
        ambiguous: true,
      );
      expect(decision.eligibility, Eligibility.rejected);
    });

    test('invalid minimum fare configuration is rejected', () {
      final decision = engine.evaluateFare(
        fare: 75,
        confidence: 0.9,
        minimumFare: 0,
      );
      expect(decision.eligibility, Eligibility.rejected);
    });

    test('non-offer screen requires manual review', () {
      final decision = engine.evaluateText(
        rawText: 'Profile settings and help centre',
        platform: RidePlatform.rapido,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.manualReview);
    });

    test('offer text is parsed through the platform adapter', () {
      final decision = engine.evaluateText(
        rawText: 'TRIP OFFER\nYou earn ₹75.50\nACCEPT TRIP',
        platform: RidePlatform.uber,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.eligible);
      expect(decision.fare, 75.5);
    });

    test('unreadable offer text is rejected', () {
      final decision = engine.evaluateText(
        rawText: 'TRIP OFFER\nFare unavailable\nACCEPT TRIP',
        platform: RidePlatform.uber,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.rejected);
    });

    test('expired offer text is rejected before fare evaluation', () {
      final decision = engine.evaluateText(
        rawText: 'TRIP OFFER\nNo longer available\n₹75\nACCEPT TRIP',
        platform: RidePlatform.uber,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.rejected);
      expect(decision.reason, contains('expired'));
    });

    test('total fare is preferred over driver earnings', () {
      final decision = engine.evaluateText(
        rawText: 'TRIP OFFER\nTotal fare ₹75.50\nYou earn ₹60\nACCEPT TRIP',
        platform: RidePlatform.uber,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.eligible);
      expect(decision.fare, 75.5);
    });

    test('per-kilometre rate is rejected as a total fare', () {
      final decision = engine.evaluateText(
        rawText: 'NEW RIDE REQUEST\n₹15/km\nACCEPT RIDE',
        platform: RidePlatform.rapido,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.rejected);
      expect(decision.fare, isNull);
    });

    test('Tamil offer text is evaluated by the same decision engine', () {
      final decision = engine.evaluateText(
        rawText: 'புதிய சவாரி\nமொத்த கட்டணம் ரூ.58\nஏற்றுக்கொள்',
        platform: RidePlatform.rapido,
        minimumFare: 50,
      );
      expect(decision.eligibility, Eligibility.eligible);
      expect(decision.fare, 58);
    });
  });
}
