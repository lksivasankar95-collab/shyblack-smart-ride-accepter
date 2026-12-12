import '../entities/outcome_evidence.dart';
import '../entities/ride_offer.dart';
import '../entities/ride_platform.dart';

/// Result of applying a native acceptance-state event (H4).
enum NativeStateApplyResult { applied, ignored, missing }

abstract class RideOfferRepository {
  Future<void> insert(RideOffer offer);

  Future<bool> insertIfNew(
    RideOffer offer, {
    Duration window = const Duration(seconds: 30),
  });

  /// Applies a native lifecycle state in one transaction. Forward-only:
  /// replayed or older states are [NativeStateApplyResult.ignored].
  /// [detail] (Phase 2) carries the event's stage, reason, action method and
  /// verification evidence; only its non-null fields are written.
  Future<NativeStateApplyResult> applyNativeState({
    required String id,
    required AcceptanceState state,
    OutcomeEvidence? detail,
  });

  Future<List<RideOffer>> query({
    RidePlatform? platform,
    DateTime? from,
    DateTime? to,
    int limit = 300,
    bool includeLegacy = false,
  });

  Future<bool> existsRecent({
    required String fingerprint,
    required String platform,
    double? fare,
    required DateTime since,
  });

  Future<void> updateDriverConfirmation({
    required String id,
    required DriverConfirmation confirmation,
    required AcceptanceResult acceptanceResult,
    AcceptanceState? acceptanceState,
  });

  Future<void> clear();

  Future<void> deleteOlderThan(DateTime cutoff);

  /// Privacy retention: deletes offers older than [deleteBefore] and removes
  /// pickup/drop addresses and identity keys from offers older than
  /// [redactBefore]. Returns the number of deleted rows.
  Future<int> applyRetention({
    required DateTime deleteBefore,
    required DateTime redactBefore,
  });
}
