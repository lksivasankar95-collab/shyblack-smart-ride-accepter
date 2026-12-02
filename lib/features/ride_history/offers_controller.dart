import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/dependencies.dart';
import '../../domain/entities/detection_event.dart';
import '../../domain/entities/ride_offer.dart';

class OffersController extends AsyncNotifier<List<RideOffer>> {
  @override
  Future<List<RideOffer>> build() async {
    final repository = await ref.watch(offersRepositoryProvider.future);
    return repository.query(limit: 300);
  }

  Future<void> refresh() async {
    final repository = await ref.read(offersRepositoryProvider.future);
    final offers = await repository.query(limit: 300);
    state = AsyncData(offers);
  }

  Future<int> addDetections(Iterable<NativeDetection> detections) async {
    final repository = await ref.read(offersRepositoryProvider.future);
    var added = 0;
    for (final detection in detections) {
      if (detection.id.isEmpty) continue;
      final since = detection.detectedAt.subtract(
        const Duration(seconds: 120),
      );
      final duplicate = await repository.existsRecent(
        fingerprint: detection.fingerprint,
        platform: detection.platform.name,
        fare: detection.fingerprint.isEmpty ? detection.fare : null,
        since: since,
      );
      if (duplicate) continue;
      await repository.insert(detection.toRideOffer());
      added++;
    }
    if (added > 0) {
      await refresh();
    }
    return added;
  }

  Future<void> setDriverConfirmation(
    RideOffer offer, {
    required bool accepted,
  }) async {
    final repository = await ref.read(offersRepositoryProvider.future);
    await repository.updateDriverConfirmation(
      id: offer.id,
      confirmation: accepted
          ? DriverConfirmation.confirmed
          : DriverConfirmation.dismissed,
      acceptanceResult: accepted
          ? AcceptanceResult.driverConfirmed
          : AcceptanceResult.driverDeclined,
      acceptanceState: accepted
          ? AcceptanceState.acceptedConfirmed
          : AcceptanceState.acceptanceFailed,
    );
    await refresh();
  }

  Future<void> clearHistory() async {
    final repository = await ref.read(offersRepositoryProvider.future);
    await repository.clear();
    state = const AsyncData([]);
  }
}

final offersProvider = AsyncNotifierProvider<OffersController, List<RideOffer>>(
  OffersController.new,
);
