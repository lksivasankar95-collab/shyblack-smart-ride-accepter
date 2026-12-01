import 'fare_decision.dart';
import 'ride_offer.dart';
import 'ride_platform.dart';

class NativeDetection {
  const NativeDetection({
    required this.id,
    required this.platform,
    required this.detectedAt,
    required this.eligibility,
    required this.confidence,
    this.fare,
    this.fingerprint = '',
    this.source = 'accessibility',
    this.acceptanceState,
    this.farePaise,
    this.minimumFarePaise,
    this.decisionReason,
  });

  final String id;
  final RidePlatform platform;
  final double? fare;
  final DateTime detectedAt;
  final Eligibility eligibility;
  final double confidence;
  final String fingerprint;
  final String source;
  final AcceptanceState? acceptanceState;
  final int? farePaise;
  final int? minimumFarePaise;
  final String? decisionReason;

  factory NativeDetection.fromMap(Map<Object?, Object?> map) {
    final platformName = (map['platform'] as String?) ?? 'rapido';
    final platform = RidePlatform.values.firstWhere(
      (entry) => entry.name == platformName,
      orElse: () => RidePlatform.rapido,
    );
    final eligibility = EligibilityX.fromStorage(map['eligibility'] as String?);
    final stateName = map['acceptanceState'] as String?;
    final state = stateName == null
        ? null
        : AcceptanceStateX.fromStorage(
            stateName,
            eligible: eligibility == Eligibility.eligible,
          );
    return NativeDetection(
      id: (map['id'] as String?) ?? '',
      platform: platform,
      fare: (map['fare'] as num?)?.toDouble(),
      detectedAt: DateTime.fromMillisecondsSinceEpoch(
        ((map['detectedAt'] as num?)?.toInt()) ??
            DateTime.now().millisecondsSinceEpoch,
      ),
      eligibility: eligibility,
      confidence: (map['confidence'] as num?)?.toDouble() ?? 0,
      fingerprint: (map['fingerprint'] as String?) ?? '',
      source: (map['source'] as String?) ?? 'accessibility',
      acceptanceState: state,
      farePaise: (map['farePaise'] as num?)?.toInt(),
      minimumFarePaise: (map['minimumFarePaise'] as num?)?.toInt(),
      decisionReason: map['decisionReason'] as String?,
    );
  }

  RideOffer toRideOffer() {
    return RideOffer(
      id: id.isEmpty
          ? '${platform.name}-${detectedAt.millisecondsSinceEpoch}'
          : id,
      platform: platform,
      fare: fare,
      detectedAt: detectedAt,
      eligibility: eligibility,
      confidence: confidence,
      fingerprint: fingerprint,
      source: source,
      acceptanceState:
          acceptanceState ??
          (eligibility == Eligibility.eligible
              ? AcceptanceState.driverActionRequired
              : AcceptanceState.rejected),
      farePaise: farePaise,
      minimumFarePaise: minimumFarePaise,
      decisionReason: decisionReason,
    );
  }
}
