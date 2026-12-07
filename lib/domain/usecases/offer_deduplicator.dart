import '../../domain/entities/ride_offer.dart';
import '../../domain/entities/ride_platform.dart';

class OfferFingerprint {
  const OfferFingerprint._();

  static String normalize(String text) =>
      text.toLowerCase().replaceAll(RegExp(r'\s+'), ' ').trim();

  static String create({
    required RidePlatform platform,
    required double? fare,
    required String normalizedText,
  }) {
    var hash = 0xcbf29ce484222325;
    for (final code in normalizedText.codeUnits) {
      hash ^= code;
      hash *= 0x100000001b3;
    }
    final farePart = fare == null ? 'none' : fare.toStringAsFixed(2);
    return '${platform.name}|$farePart|${hash.toUnsigned(64).toRadixString(16)}';
  }
}

class OfferDeduplicator {
  OfferDeduplicator({
    this.window = const Duration(seconds: 30),
    this.offerTtl = const Duration(seconds: 15),
  });

  final Duration window;
  final Duration offerTtl;

  bool isExpired({required RideOffer offer, DateTime? now}) {
    final reference = now ?? DateTime.now();
    final age = reference.difference(offer.detectedAt);
    return age.isNegative || age > offerTtl;
  }

  bool isDuplicate({
    required RideOffer candidate,
    required Iterable<RideOffer> existing,
    DateTime? now,
  }) {
    final reference = now ?? candidate.detectedAt;
    for (final offer in existing) {
      if (offer.platform != candidate.platform) continue;
      final age = reference.difference(offer.detectedAt);
      if (age.isNegative || age > window) continue;

      if (candidate.dedupeKey.isNotEmpty &&
          offer.dedupeKey.isNotEmpty &&
          candidate.dedupeKey == offer.dedupeKey) {
        return true;
      }

      if (candidate.dedupeKey.isEmpty &&
          candidate.fingerprint.isNotEmpty &&
          offer.fingerprint.isNotEmpty &&
          candidate.fingerprint == offer.fingerprint) {
        return true;
      }
    }
    return false;
  }
}
