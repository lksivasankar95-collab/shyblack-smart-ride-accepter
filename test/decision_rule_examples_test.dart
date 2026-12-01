import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/money.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/fare_decision.dart';
import 'package:shyblack_smart_ride_accepter/features/fare_settings/decision_rule_examples.dart';

void main() {
  group('Decision rule examples', () {
    test('₹80 rules are generated from the current minimum', () {
      final rules = buildDecisionRuleExamples(80);
      final byLabel = {
        for (final rule in rules) rule.fareLabel: rule,
      };

      expect(byLabel['₹35']?.eligibility, Eligibility.ignored);
      expect(byLabel['₹49.99']?.eligibility, Eligibility.ignored);
      expect(byLabel['₹79.99']?.eligibility, Eligibility.ignored);
      expect(byLabel['₹80']?.eligibility, Eligibility.eligible);
      expect(byLabel['₹80']?.description, 'Equal to your minimum');
      expect(byLabel['₹80.01']?.eligibility, Eligibility.eligible);
      expect(byLabel['₹120']?.eligibility, Eligibility.eligible);
      expect(byLabel['Unreadable']?.eligibility, Eligibility.rejected);
    });

    test('equal row follows every supported minimum', () {
      for (final minimum in [30.0, 50.0, 75.0, 80.0, 100.0, 150.0]) {
        final rules = buildDecisionRuleExamples(minimum);
        final equalLabel = formatPaise(rupeesToPaise(minimum));
        final equal = rules.firstWhere(
          (rule) => rule.fareLabel == equalLabel,
        );
        expect(equal.eligibility, Eligibility.eligible);
        expect(equal.description, 'Equal to your minimum');

        final below = rules.where(
          (rule) => rule.eligibility == Eligibility.ignored,
        );
        expect(below, isNotEmpty, reason: 'minimum $minimum');

        final above = rules.where(
          (rule) =>
              rule.eligibility == Eligibility.eligible &&
              rule.fareLabel != equalLabel,
        );
        expect(above, isNotEmpty, reason: 'minimum $minimum');
      }
    });

    test('decimal minimum keeps exact paise boundaries', () {
      final rules = buildDecisionRuleExamples(79.99);
      final byLabel = {
        for (final rule in rules) rule.fareLabel: rule,
      };
      expect(byLabel['₹79.98']?.eligibility, Eligibility.ignored);
      expect(byLabel['₹79.99']?.eligibility, Eligibility.eligible);
      expect(byLabel['₹80']?.eligibility, Eligibility.eligible);
    });
  });
}
