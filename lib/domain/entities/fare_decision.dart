enum Eligibility { eligible, ignored, rejected, manualReview }

extension EligibilityX on Eligibility {
  String get label => switch (this) {
        Eligibility.eligible => 'Eligible',
        Eligibility.ignored => 'Ignored',
        Eligibility.rejected => 'Rejected',
        Eligibility.manualReview => 'Manual review',
      };

  String get storageValue => name;

  static Eligibility fromStorage(String? value) {
    return Eligibility.values.firstWhere(
      (entry) => entry.name == value,
      orElse: () => Eligibility.rejected,
    );
  }
}

class FareDecision {
  const FareDecision({
    required this.eligibility,
    required this.fare,
    required this.confidence,
    required this.reason,
    this.ambiguous = false,
  });

  final Eligibility eligibility;
  final double? fare;
  final double confidence;
  final String reason;
  final bool ambiguous;

  bool get isEligible => eligibility == Eligibility.eligible;
  bool get isIgnored => eligibility == Eligibility.ignored;
  bool get isRejected => eligibility == Eligibility.rejected;
  bool get needsManualReview => eligibility == Eligibility.manualReview;

  String get fareLabel {
    if (fare == null) return '—';
    final value = fare!;
    final text = value == value.roundToDouble()
        ? value.toStringAsFixed(0)
        : value.toStringAsFixed(2);
    return '₹$text';
  }
}
