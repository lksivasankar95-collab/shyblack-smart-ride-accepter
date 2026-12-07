import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_offer.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/domain/usecases/offer_deduplicator.dart';

void main() {
  final now = DateTime(2026, 11, 30, 12);

  RideOffer offer({
    required String id,
    RidePlatform platform = RidePlatform.uber,
    double? fare = 75,
    String fingerprint = 'uber|75.00|abc',
    String dedupeKey = '',
    DateTime? at,
  }) {
    return RideOffer(
      id: id,
      platform: platform,
      fare: fare,
      detectedAt: at ?? now,
      eligibility: Eligibility.eligible,
      confidence: 0.9,
      fingerprint: fingerprint,
      dedupeKey: dedupeKey,
    );
  }

  group('OfferDeduplicator', () {
    test('duplicate fingerprint inside the window is rejected', () {
      final deduplicator = OfferDeduplicator();
      final candidate = offer(
        id: 'new',
        at: now.add(const Duration(seconds: 5)),
      );
      final existing = [offer(id: 'old')];
      expect(
        deduplicator.isDuplicate(candidate: candidate, existing: existing),
        isTrue,
      );
    });

    test('same platform and fare alone is not a duplicate', () {
      final deduplicator = OfferDeduplicator();
      final candidate = offer(
        id: 'new',
        fare: 75,
        fingerprint: 'different',
        at: now.add(const Duration(seconds: 10)),
      );
      expect(
        deduplicator.isDuplicate(
          candidate: candidate,
          existing: [offer(id: 'old')],
        ),
        isFalse,
      );
    });

    test('same stable identity inside window is rejected', () {
      final deduplicator = OfferDeduplicator();
      final candidate = offer(
        id: 'new',
        fingerprint: 'different',
        dedupeKey: 'uber|75|bike|cash|main-st|park-ave',
        at: now.add(const Duration(seconds: 5)),
      );
      expect(
        deduplicator.isDuplicate(
          candidate: candidate,
          existing: [
            offer(id: 'old', dedupeKey: 'uber|75|bike|cash|main-st|park-ave'),
          ],
        ),
        isTrue,
      );
    });

    test('same fare but different route is not a duplicate', () {
      final deduplicator = OfferDeduplicator();
      final candidate = offer(
        id: 'new',
        fare: 75,
        dedupeKey: 'uber|75|bike|cash|14-main-st|park-ave',
        at: now.add(const Duration(seconds: 5)),
      );
      expect(
        deduplicator.isDuplicate(
          candidate: candidate,
          existing: [
            offer(
              id: 'old',
              dedupeKey: 'uber|75|bike|cash|12-main-st|park-ave',
            ),
          ],
        ),
        isFalse,
      );
    });

    test('different platform is not a duplicate', () {
      final deduplicator = OfferDeduplicator();
      final candidate = offer(
        id: 'new',
        platform: RidePlatform.rapido,
        at: now.add(const Duration(seconds: 2)),
      );
      expect(
        deduplicator.isDuplicate(
          candidate: candidate,
          existing: [offer(id: 'old')],
        ),
        isFalse,
      );
    });

    test('same offer outside the window is not a duplicate', () {
      final deduplicator = OfferDeduplicator();
      final candidate = offer(
        id: 'new',
        at: now.add(const Duration(minutes: 2)),
      );
      expect(
        deduplicator.isDuplicate(
          candidate: candidate,
          existing: [offer(id: 'old')],
        ),
        isFalse,
      );
    });

    test('offer older than the offer TTL is expired', () {
      final deduplicator = OfferDeduplicator(
        offerTtl: const Duration(seconds: 15),
      );
      expect(
        deduplicator.isExpired(
          offer: offer(id: 'old'),
          now: now.add(const Duration(seconds: 16)),
        ),
        isTrue,
      );
      expect(
        deduplicator.isExpired(
          offer: offer(id: 'new'),
          now: now.add(const Duration(seconds: 5)),
        ),
        isFalse,
      );
    });
  });

  group('OfferFingerprint', () {
    test('is stable for normalized equivalent text', () {
      final first = OfferFingerprint.create(
        platform: RidePlatform.rapido,
        fare: 58,
        normalizedText: OfferFingerprint.normalize('New   ride\n₹58'),
      );
      final second = OfferFingerprint.create(
        platform: RidePlatform.rapido,
        fare: 58,
        normalizedText: OfferFingerprint.normalize('new ride ₹58'),
      );
      expect(first, second);
    });

    test('changes when fare changes', () {
      final first = OfferFingerprint.create(
        platform: RidePlatform.uber,
        fare: 50,
        normalizedText: 'trip',
      );
      final second = OfferFingerprint.create(
        platform: RidePlatform.uber,
        fare: 75,
        normalizedText: 'trip',
      );
      expect(first, isNot(second));
    });
  });
}
