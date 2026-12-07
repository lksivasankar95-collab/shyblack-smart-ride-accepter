import '../../core/money.dart';
import '../../domain/entities/fare_decision.dart';
import '../../domain/entities/ride_platform.dart';
import 'adapters/platform_adapters.dart';
import 'fare_parser.dart';
import 'pickup_distance.dart';

class FareDecisionEngine {
  FareDecisionEngine({this.confidenceThreshold = 0.6});

  final double confidenceThreshold;

  FareDecision evaluateText({
    required String rawText,
    required RidePlatform platform,
    required double minimumFare,
    double? maxPickupDistanceKm,
  }) {
    if (rawText.trim().isEmpty) {
      return const FareDecision(
        eligibility: Eligibility.rejected,
        fare: null,
        confidence: 0,
        reason: 'No screen text was captured',
      );
    }

    if (FareParser.hasExpiredSignal(rawText)) {
      return const FareDecision(
        eligibility: Eligibility.rejected,
        fare: null,
        confidence: 0,
        reason: 'Offer is expired or no longer available',
      );
    }

    final adapter = AdapterRegistry.forPlatform(platform);
    if (!adapter.looksLikeOffer(rawText)) {
      return const FareDecision(
        eligibility: Eligibility.manualReview,
        fare: null,
        confidence: 0,
        reason: 'Screen does not look like a ride offer',
      );
    }

    final extraction = adapter.extract(rawText);
    return evaluateFare(
      fare: extraction.fare,
      farePaise: extraction.farePaise,
      confidence: extraction.confidence,
      minimumFare: minimumFare,
      reason: extraction.reason,
      ambiguous: extraction.ambiguous,
      pickupDistanceKm: PickupDistance.fromText(rawText),
      maxPickupDistanceKm: maxPickupDistanceKm,
    );
  }

  FareDecision evaluateFare({
    required double? fare,
    int? farePaise,
    required double confidence,
    required double minimumFare,
    int? minimumFarePaise,
    String reason = '',
    bool ambiguous = false,
    double? pickupDistanceKm,
    double? maxPickupDistanceKm,
  }) {
    final resolvedMinimumPaise = minimumFarePaise ?? rupeesToPaise(minimumFare);
    if (resolvedMinimumPaise <= 0) {
      return FareDecision(
        eligibility: Eligibility.rejected,
        fare: null,
        confidence: 0,
        reason:
            'Invalid minimum fare configuration (${formatPaise(resolvedMinimumPaise)})',
      );
    }

    final resolvedFarePaise =
        farePaise ?? (fare == null ? null : rupeesToPaise(fare));
    if (resolvedFarePaise == null) {
      return FareDecision(
        eligibility: Eligibility.rejected,
        fare: null,
        confidence: confidence,
        reason: reason.isEmpty ? 'Fare is missing' : reason,
        ambiguous: ambiguous,
      );
    }

    final resolvedFare = fare ?? paiseToRupees(resolvedFarePaise);
    if (!resolvedFare.isFinite || resolvedFarePaise <= 0) {
      return FareDecision(
        eligibility: Eligibility.rejected,
        fare: null,
        confidence: confidence,
        reason: 'Fare is not a valid positive amount',
        ambiguous: ambiguous,
      );
    }

    if (ambiguous || confidence < confidenceThreshold) {
      return FareDecision(
        eligibility: Eligibility.rejected,
        fare: resolvedFare,
        confidence: confidence,
        reason: confidence < confidenceThreshold
            ? 'Detection confidence is below the safety threshold'
            : 'Fare reading is ambiguous',
        ambiguous: ambiguous,
      );
    }

    if (PickupDistance.exceedsLimit(pickupDistanceKm, maxPickupDistanceKm)) {
      final distanceLabel = pickupDistanceKm!.toStringAsFixed(2);
      final limitLabel = maxPickupDistanceKm!.toStringAsFixed(2);
      return FareDecision(
        eligibility: Eligibility.rejected,
        fare: resolvedFare,
        confidence: confidence,
        reason:
            'Pickup distance $distanceLabel km exceeds the configured $limitLabel km',
      );
    }

    if (resolvedFarePaise < resolvedMinimumPaise) {
      return FareDecision(
        eligibility: Eligibility.ignored,
        fare: resolvedFare,
        confidence: confidence,
        reason:
            'Fare ${formatPaise(resolvedFarePaise)} is below the configured minimum ${formatPaise(resolvedMinimumPaise)}',
      );
    }

    return FareDecision(
      eligibility: Eligibility.eligible,
      fare: resolvedFare,
      confidence: confidence,
      reason:
          'Fare ${formatPaise(resolvedFarePaise)} meets or exceeds the configured minimum ${formatPaise(resolvedMinimumPaise)}',
    );
  }
}
