import '../../core/money.dart';
import '../../domain/entities/fare_decision.dart';
import '../fare_detection/fare_decision_engine.dart';

class DecisionRuleExample {
  const DecisionRuleExample({
    required this.fareLabel,
    required this.resultLabel,
    required this.description,
    required this.eligibility,
  });

  final String fareLabel;
  final String resultLabel;
  final String description;
  final Eligibility eligibility;
}

List<DecisionRuleExample> buildDecisionRuleExamples(double minimumFare) {
  final engine = FareDecisionEngine();
  final minimumPaise = rupeesToPaise(minimumFare);
  final examples = <DecisionRuleExample>[];
  final seen = <int>{};

  void addFare(int paise) {
    if (paise <= 0 || !seen.add(paise)) return;
    final decision = engine.evaluateFare(
      fare: paiseToRupees(paise),
      farePaise: paise,
      confidence: 0.93,
      minimumFare: minimumFare,
      minimumFarePaise: minimumPaise,
    );
    final description = switch (decision.eligibility) {
      Eligibility.eligible => paise == minimumPaise
          ? 'Equal to your minimum'
          : 'Above your minimum',
      Eligibility.ignored => 'Below your minimum',
      Eligibility.rejected ||
      Eligibility.manualReview => 'Fails closed, never accepted',
    };
    examples.add(
      DecisionRuleExample(
        fareLabel: formatPaise(paise),
        resultLabel: switch (decision.eligibility) {
          Eligibility.eligible => 'Eligible',
          Eligibility.ignored => 'Ignored',
          Eligibility.rejected ||
          Eligibility.manualReview => 'Rejected',
        },
        description: description,
        eligibility: decision.eligibility,
      ),
    );
  }

  final low = minimumPaise - 4500;
  if (low > 0 && low < minimumPaise) addFare(low);
  final near = minimumPaise - 3001;
  if (near > 0 && near < minimumPaise) addFare(near);
  if (minimumPaise > 1) addFare(minimumPaise - 1);
  addFare(minimumPaise);
  addFare(minimumPaise + 1);
  addFare(minimumPaise + 4000);

  final unreadable = engine.evaluateFare(
    fare: null,
    confidence: 0,
    minimumFare: minimumFare,
    minimumFarePaise: minimumPaise,
  );
  examples.add(
    DecisionRuleExample(
      fareLabel: 'Unreadable',
      resultLabel: 'Rejected',
      description: 'Fails closed, never accepted',
      eligibility: unreadable.eligibility,
    ),
  );
  return examples;
}
