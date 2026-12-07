import '../entities/ride_offer.dart';
import '../entities/ride_platform.dart';

abstract class RideOfferRepository {
  Future<void> insert(RideOffer offer);

  Future<bool> insertIfNew(
    RideOffer offer, {
    Duration window = const Duration(seconds: 120),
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
}
