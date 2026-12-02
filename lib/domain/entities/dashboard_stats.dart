import 'fare_decision.dart';
import 'ride_offer.dart';

class DashboardStats {
  const DashboardStats({
    this.detected = 0,
    this.eligible = 0,
    this.ignored = 0,
    this.accepted = 0,
    this.rejected = 0,
  });

  final int detected;
  final int eligible;
  final int ignored;
  final int accepted;
  final int rejected;

  factory DashboardStats.fromOffers(
    Iterable<RideOffer> offers, {
    DateTime? day,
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
    for (final offer in filtered) {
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
      if (offer.resolvedAcceptanceState() ==
          AcceptanceState.acceptedConfirmed) {
        accepted++;
      }
    }
    return DashboardStats(
      detected: detected,
      eligible: eligible,
      ignored: ignored,
      accepted: accepted,
      rejected: rejected,
    );
  }
}
