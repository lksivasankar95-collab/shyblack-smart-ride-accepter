import 'fare_decision.dart';
import 'offer_outcome.dart';
import 'ride_offer.dart';

class DashboardStats {
  const DashboardStats({
    this.detected = 0,
    this.eligible = 0,
    this.ignored = 0,
    this.accepted = 0,
    this.rejected = 0,
    this.tapSent = 0,
    this.byOutcome = const {},
  });

  /// Offers that passed the fare / eligibility checks. NOT acceptances.

  final int detected;
  final int eligible;
  final int ignored;
  final int accepted;
  final int rejected;

  /// Offers where native code reports a tap reached the platform app.
  final int tapSent;

  /// Every offer counted once, by its canonical [OfferOutcome]. The history
  /// list uses the same function, so the two always agree.
  final Map<OfferOutcome, int> byOutcome;

  int count(OfferOutcome outcome) => byOutcome[outcome] ?? 0;

  factory DashboardStats.fromOffers(
    Iterable<RideOffer> offers, {
    DateTime? day,
    DateTime? now,
  }) {
    final target = day ?? DateTime.now();
    final filtered = offers.where(
      (offer) =>
          offer.detectedAt.year == target.year &&
          offer.detectedAt.month == target.month &&
          offer.detectedAt.day == target.day,
    );
    var detected = 0;
    var eligible = 0;
    var ignored = 0;
    var accepted = 0;
    var rejected = 0;
    var tapSent = 0;
    final byOutcome = <OfferOutcome, int>{};
    for (final offer in filtered) {
      final outcome = OfferOutcomeX.of(offer, now: now);
      byOutcome[outcome] = (byOutcome[outcome] ?? 0) + 1;
      if (outcome.tapSent) tapSent++;
      detected++;
      switch (offer.eligibility) {
        case Eligibility.eligible:
          eligible++;
        case Eligibility.ignored:
          ignored++;
        case Eligibility.rejected:
        case Eligibility.manualReview:
          rejected++;
      }
      // Only platform-verified acceptance counts (driver reports do not).
      if (outcome.isPlatformVerified) accepted++;
    }
    return DashboardStats(
      detected: detected,
      eligible: eligible,
      ignored: ignored,
      accepted: accepted,
      rejected: rejected,
      tapSent: tapSent,
      byOutcome: Map.unmodifiable(byOutcome),
    );
  }
}
