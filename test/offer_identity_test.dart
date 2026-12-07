import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_identity.dart';

void main() {
  test('same business fields produce the same identity', () {
    final first = OfferIdentity.create(
      platform: 'uber',
      farePaise: 3600,
      category: 'Bike',
      paymentType: 'Cash',
      pickupAddress: '12 Main St',
      dropAddress: '5 Park Ave',
      earningPerKm: '₹51.43/km',
      actionLabel: 'MATCH',
    );
    final second = OfferIdentity.create(
      platform: 'UBER',
      farePaise: 3600,
      category: ' bike ',
      paymentType: 'CASH',
      pickupAddress: '12  MAIN st.',
      dropAddress: '5 park  ave',
      earningPerKm: 'Rs 51.43 / KM',
      actionLabel: 'match',
    );
    expect(first, second);
  });

  test('different route produces a different identity', () {
    final first = OfferIdentity.create(
      platform: 'uber',
      farePaise: 3600,
      category: 'Bike',
      paymentType: 'Cash',
      pickupAddress: '12 Main St',
      dropAddress: '5 Park Ave',
    );
    final second = OfferIdentity.create(
      platform: 'uber',
      farePaise: 3600,
      category: 'Bike',
      paymentType: 'Cash',
      pickupAddress: '14 Main St',
      dropAddress: '5 Park Ave',
    );
    expect(first, isNot(second));
  });

  test('fare alone does not form an identity', () {
    expect(OfferIdentity.create(platform: 'uber', farePaise: 3600), isEmpty);
  });
}
