import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_detection/fare_parser.dart';

void main() {
  group('FareParser', () {
    test('parses a plain rupee fare', () {
      final result = FareParser.extract('Total fare ₹58 Accept ride');
      expect(result.fare, 58);
      expect(result.confidence, greaterThanOrEqualTo(0.6));
      expect(result.ambiguous, isFalse);
    });

    test('parses decimal fare', () {
      final result = FareParser.extract('Trip offer ₹75.50 You earn');
      expect(result.fare, 75.5);
    });

    test('parses grouped thousands', () {
      final result = FareParser.extract('Fare ₹1,250.50');
      expect(result.fare, 1250.5);
    });

    test('supports Rs and INR prefixes', () {
      expect(FareParser.extract('Fare Rs. 58').fare, 58);
      expect(FareParser.extract('Fare INR 42').fare, 42);
      expect(FareParser.extract('Fare Rs 1,250.50').fare, 1250.5);
    });

    test('supports Tamil currency and fare labels', () {
      final result = FareParser.extract(
        'புதிய சவாரி\nமொத்த கட்டணம் ரூ.58\nஏற்றுக்கொள்',
      );
      expect(result.fare, 58);
      expect(result.confidence, greaterThanOrEqualTo(0.6));
    });

    test('supports Tamil currency after the amount', () {
      expect(FareParser.extract('பயணக் கட்டணம் 75.50 ரூபாய்').fare, 75.5);
    });

    test('returns null when no fare exists', () {
      final result = FareParser.extract('Fare unavailable. Accept ride.');
      expect(result.fare, isNull);
      expect(result.confidence, 0);
    });

    test('does not select a promotional amount', () {
      final result = FareParser.extract(
        '₹50 off your next ride. Total fare ₹75. Accept trip.',
      );
      expect(result.fare, 75);
    });

    test('negative keywords disqualify cashback and wallet amounts', () {
      expect(
        FareParser.extract('₹60 cashback on this trip. Accept ride.').fare,
        isNull,
      );
      expect(
        FareParser.extract('Wallet balance ₹200. Accept ride.').fare,
        isNull,
      );
      expect(
        FareParser.extract('₹50 coupon. Total fare ₹80. Accept trip.').fare,
        80,
      );
    });

    test('prefers total fare over driver earnings', () {
      final result = FareParser.extract(
        'Total fare ₹58. You earn ₹50. Accept trip.',
      );
      expect(result.fare, 58);
      expect(result.ambiguous, isFalse);
    });

    test('fails closed on conflicting primary fares', () {
      final result = FareParser.extract(
        'Total fare ₹58. Trip fare ₹60. Accept trip.',
      );
      expect(result.fare, isNull);
      expect(result.ambiguous, isTrue);
      expect(result.confidence, lessThan(0.6));
    });

    test('rejects per-kilometre rates as total fare', () {
      final result = FareParser.extract(
        'New ride request. ₹15/km. Accept ride.',
      );
      expect(result.fare, isNull);
    });

    test('does not use a pickup charge as the total fare', () {
      final result = FareParser.extract(
        'New ride request. Pickup charge ₹20. Total fare ₹74. Accept ride.',
      );
      expect(result.fare, 74);
    });

    test('recognises a strong English offer screen', () {
      expect(
        FareParser.looksLikeRideOffer(
          'New ride request\n₹58\nAccept',
          strongOfferKeywords: const ['new ride request', 'new ride'],
          offerKeywords: const ['accept'],
        ),
        isTrue,
      );
    });

    test('recognises a currency and accept fallback screen', () {
      expect(
        FareParser.looksLikeRideOffer(
          '₹80\nAccept',
          strongOfferKeywords: const ['new ride'],
          offerKeywords: const ['accept'],
        ),
        isTrue,
      );
    });

    test('keeps decimal fares exact in paise', () {
      final result = FareParser.extract('Total fare ₹80.01. Accept ride.');
      expect(result.fare, 80.01);
      expect(result.farePaise, 8001);
    });

    test('rejects expired offer screens', () {
      expect(
        FareParser.looksLikeRideOffer(
          'Ride request expired. No longer available. ₹58',
          strongOfferKeywords: const ['ride request'],
          offerKeywords: const ['accept'],
        ),
        isFalse,
      );
    });
  });
}
