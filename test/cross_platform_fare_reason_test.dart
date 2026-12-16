import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';

/// UNIT: reasons recorded when several apps show orders at once and only the
/// biggest fare is tapped (CrossPlatformFareArbiter) read in plain words.
void main() {
  test('higher fare on another app is explained', () {
    final text = OutcomeReasonText.describe(
      'blocked_higher_fare_other_platform',
    );
    expect(text, isNotNull);
    expect(text, contains('Not tapped'));
    expect(text, contains('higher fare'));
  });

  test('another app being accepted is explained', () {
    final text = OutcomeReasonText.describe('blocked_other_platform_accepting');
    expect(text, isNotNull);
    expect(text, contains('Not tapped'));
  });
}
