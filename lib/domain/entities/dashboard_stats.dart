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
    this.resultUnknown = 0,
    this.actionBlocked = 0,
    this.notified = 0,
    this.notificationFailed = 0,
    this.complianceBlocked = 0,
    this.byOutcome = const {},
  });

  /// Offers that passed the fare / eligibility checks. NOT acceptances.

  final int detected;
  final int eligible;
  final int ignored;
  final int accepted;
  final int rejected;

  /// Eligible offers where native code reports a tap reached the platform app.
  /// Auto reject taps are not counted (REAL DEVICE 2026-12-25: 13 of "34 tap
  /// sent" were rejects, which hid how many accept taps failed).
  final int tapSent;

  /// Eligible-offer notifications reported as posted / not delivered.
  final int notified;
  final int notificationFailed;

  /// Offers whose tap was withheld by the build-level compliance gate.
  final int complianceBlocked;

  /// Every offer counted once, by its canonical [OfferOutcome]. The history
  /// list uses the same function, so the two always agree.
  final Map<OfferOutcome, int> byOutcome;

  int count(OfferOutcome outcome) => byOutcome[outcome] ?? 0;

  /// Every offer ShyBlack did not take because it failed the driver's rules
  /// or could not be read safely: below the minimum fare ([ignored]) plus
  /// rejected (pickup too far, fare unclear, expired). Shown as "Rejected".
  int get declined => ignored + rejected;

  /// Accept taps whose result the ride app never showed.
  final int resultUnknown;

  /// Eligible offers whose tap was blocked before it was sent.
  final int actionBlocked;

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
    var resultUnknown = 0;
    var actionBlocked = 0;
    var notified = 0;
    var notificationFailed = 0;
    var complianceBlocked = 0;
    final byOutcome = <OfferOutcome, int>{};
    for (final offer in filtered) {
      final outcome = OfferOutcomeX.of(offer, now: now);
      byOutcome[outcome] = (byOutcome[outcome] ?? 0) + 1;
      if (offer.eligibility == Eligibility.eligible) {
        if (outcome.tapSent) tapSent++;
        if (outcome == OfferOutcome.verificationUnknown) resultUnknown++;
        if (outcome == OfferOutcome.actionBlocked) actionBlocked++;
      }
      final status = offer.evidence.notificationStatus;
      if (status == 'posted') {
        notified++;
      } else if (status != null) {
        notificationFailed++;
      }
      if (OutcomeReasonText.isComplianceBlocked(offer.evidence)) {
        complianceBlocked++;
      }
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
      resultUnknown: resultUnknown,
      actionBlocked: actionBlocked,
      notified: notified,
      notificationFailed: notificationFailed,
      complianceBlocked: complianceBlocked,
      byOutcome: Map.unmodifiable(byOutcome),
    );
  }
}
