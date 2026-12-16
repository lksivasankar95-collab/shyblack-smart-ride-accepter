import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/offer_outcome.dart';

/// OLA-8 (UNIT): an Ola card withdrawn during its countdown is shown in plain
/// words in History, never as "no button found" and never as an acceptance.
void main() {
  test('ola_withdrawn_during_countdown has driver-facing text', () {
    final text = OutcomeReasonText.describe('ola_withdrawn_during_countdown');
    expect(text, 'Ola withdrew the offer before its Accept button was enabled');
    expect(text!.toLowerCase(), isNot(contains('accepted')));
  });

  test('no_action_target text is unchanged', () {
    expect(
      OutcomeReasonText.describe('no_action_target'),
      'No Accept/Confirm button found',
    );
  });
}
