import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_detection/pickup_distance.dart';

/// UNIT: owner request 2026-12-23 (1.0.51) — pickup 0–10 km, minimum fare
/// ₹30–5,000. Older saved values keep working.
void main() {
  test('pickup input 0 to 10 km', () {
    for (final ok in [0.0, 0.5, 2.0, 10.0]) {
      expect(AppSettings.pickupInputError(ok), isNull, reason: '$ok');
    }
    for (final bad in [-0.1, 10.01, 50.0, double.nan, double.infinity]) {
      expect(AppSettings.pickupInputError(bad), 'Enter 0 to 10 km.');
    }
  });

  test('minimum fare input ₹30 to ₹5,000', () {
    for (final ok in [30.0, 49.5, 150.0, 5000.0]) {
      expect(AppSettings.minimumFareInputError(ok), isNull, reason: '$ok');
    }
    for (final bad in [0.0, 29.99, 5000.01, double.nan]) {
      expect(AppSettings.minimumFareInputError(bad), 'Enter ₹30 to ₹5,000.');
    }
  });

  test('stored pickup: 0 km is valid; older values up to 50 km still load', () {
    expect(AppSettings.isValidPickupDistance(0), isTrue);
    expect(AppSettings.isValidPickupDistance(25), isTrue);
    expect(AppSettings.isValidPickupDistance(-1), isFalse);
  });

  test('a 0 km limit is a real limit, not "no limit"', () {
    expect(PickupDistance.exceedsLimit(0.1, 0), isTrue);
    expect(PickupDistance.exceedsLimit(0, 0), isFalse);
    expect(PickupDistance.exceedsLimit(null, 0), isFalse);
  });
}
