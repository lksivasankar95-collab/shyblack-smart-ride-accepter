import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/dependencies.dart';
import '../../core/services/native_bridge.dart';
import '../../domain/entities/detection_event.dart';
import '../../domain/entities/outcome_evidence.dart';
import '../../domain/entities/ride_offer.dart';
import '../../domain/repositories/ride_offer_repository.dart';

class OffersController extends AsyncNotifier<List<RideOffer>> {
  /// Offers are kept for 30 days; addresses are removed after 7 days.
  static const Duration historyRetention = Duration(days: 30);
  static const Duration addressRetention = Duration(days: 7);

  @override
  Future<List<RideOffer>> build() async {
    final repository = await ref.watch(offersRepositoryProvider.future);
    final now = DateTime.now();
    await repository.applyRetention(
      deleteBefore: now.subtract(historyRetention),
      redactBefore: now.subtract(addressRetention),
    );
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
      final inserted = await repository.insertIfNew(detection.toRideOffer());
      if (inserted) added++;
    }
    if (added > 0) {
      await refresh();
    }
    return added;
  }

  /// Applies durable native state events; returns the event ids that may be
  /// acknowledged (committed, or permanently not applicable).
  Future<List<String>> applyStateEvents(
    Iterable<NativeStateEvent> events, {
    DateTime? now,
  }) async {
    final repository = await ref.read(offersRepositoryProvider.future);
    final clock = now ?? DateTime.now();
    final acknowledged = <String>[];
    var changed = false;
    for (final event in events) {
      final state = AcceptanceState.values
          .where((value) => value.name == event.state)
          .firstOrNull;
      if (state == null || event.recordId.isEmpty) {
        acknowledged.add(event.eventId);
        continue;
      }
      final result = await repository.applyNativeState(
        id: event.recordId,
        state: state,
        detail: eventDetail(event),
        eventAt: event.at,
      );
      switch (result) {
        case NativeStateApplyResult.applied:
        case NativeStateApplyResult.detailMerged:
          changed = true;
          acknowledged.add(event.eventId);
        case NativeStateApplyResult.ignored:
          acknowledged.add(event.eventId);
        case NativeStateApplyResult.missing:
          // The detection may not be ingested yet; keep the event unless it
          // is too old to ever match (test-mode or purged records).
          final age = clock.difference(
            DateTime.fromMillisecondsSinceEpoch(event.at),
          );
          if (age > const Duration(hours: 24)) acknowledged.add(event.eventId);
      }
    }
    if (changed) await refresh();
    return acknowledged;
  }

  /// Phase 2: the native event's detail, or null for events from builds
  /// that did not report one.
  static OutcomeEvidence? eventDetail(NativeStateEvent event) {
    final detail = OutcomeEvidence(
      actionMethod: event.actionMethod,
      outcomeStage: event.stage,
      outcomeReason: event.reason,
      verificationSource: event.verificationSource,
      verificationResult: event.verificationResult,
      verificationEvidence: event.evidence,
    );
    return detail.isEmpty ? null : detail;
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
          ? AcceptanceState.acceptanceUnverified
          : AcceptanceState.dismissed,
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
