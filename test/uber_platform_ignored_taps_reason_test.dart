import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';

/// UC1 (UNIT): the native reason for a withheld Uber tap is shown in plain
/// words in History, and never as an acceptance.
void main() {
  test('blocked_platform_ignored_taps has driver-facing text', () {
    final text = OutcomeReasonText.describe('blocked_platform_ignored_taps');
    expect(text, isNotNull);
    if (text == null) return;
    expect(text, contains('Not tapped'));
    expect(text, contains('Accept it yourself'));
    expect(text.toLowerCase(), isNot(contains('accepted')));
  });
}
