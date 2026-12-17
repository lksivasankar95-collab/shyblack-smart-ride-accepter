import '../../../domain/entities/ride_platform.dart';
import '../fare_parser.dart';

abstract class PlatformAdapter {
  RidePlatform get platform;

  List<String> get offerKeywords;

  List<String> get strongOfferKeywords;

  List<String> get fareKeywords;

  List<String> get negativeKeywords => FareParser.defaultNegativeKeywords;

  FareExtraction extract(String rawText) {
    return FareParser.extract(
      rawText,
      fareKeywords: fareKeywords,
      negativeKeywords: negativeKeywords,
    );
  }

  bool looksLikeOffer(String rawText) {
    return FareParser.looksLikeRideOffer(
      rawText,
      offerKeywords: offerKeywords,
      strongOfferKeywords: strongOfferKeywords,
    );
  }
}

class RapidoAdapter extends PlatformAdapter {
  @override
  RidePlatform get platform => RidePlatform.rapido;

  @override
  List<String> get strongOfferKeywords => const [
    'new ride',
    'ride request',
    'new trip',
    'trip request',
    'ride offer',
    'new booking',
    'புதிய சவாரி',
    'சவாரி கோரிக்கை',
    'புதிய பயணம்',
    'பயண கோரிக்கை',
  ];

  @override
  List<String> get offerKeywords => const [
    'accept ride',
    'accept',
    'decline',
    'reject',
    'skip',
    'pickup',
    'drop',
    'captain',
    'ஏற்றுக்கொள்',
    'வேண்டாம்',
    'தவிர்',
  ];

  @override
  List<String> get fareKeywords => FareParser.defaultFareKeywords;
}

class UberAdapter extends PlatformAdapter {
  @override
  RidePlatform get platform => RidePlatform.uber;

  @override
  List<String> get strongOfferKeywords => const [
    'new request',
    'trip request',
    'new trip',
    'trip offer',
    'new ride',
    'ride request',
    'new booking',
    'புதிய சவாரி',
    'சவாரி கோரிக்கை',
    'புதிய பயணம்',
    'பயண கோரிக்கை',
  ];

  @override
  List<String> get offerKeywords => const [
    'accept',
    'decline',
    'skip',
    'pickup',
    'drop',
    'trip',
    'ஏற்றுக்கொள்',
    'வேண்டாம்',
  ];

  @override
  List<String> get fareKeywords => FareParser.defaultFareKeywords;
}

class OlaAdapter extends PlatformAdapter {
  @override
  RidePlatform get platform => RidePlatform.ola;

  @override
  List<String> get strongOfferKeywords => const [
    'ride request',
    'new ride',
    'new trip',
    'trip request',
    'ride offer',
    'new booking',
    'புதிய சவாரி',
    'சவாரி கோரிக்கை',
    'புதிய பயணம்',
    'பயண கோரிக்கை',
  ];

  @override
  List<String> get offerKeywords => const [
    'accept',
    'skip',
    'reject',
    'decline',
    'pickup',
    'drop',
    'ஏற்றுக்கொள்',
    'தவிர்',
    'வேண்டாம்',
  ];

  @override
  List<String> get fareKeywords => FareParser.defaultFareKeywords;
}

/// Capture only: no keywords until real Porter offers are captured.
class PorterAdapter extends PlatformAdapter {
  PorterAdapter([this.platform = RidePlatform.porter]);

  /// Also used for the other capture-only platforms (Namma Yatri, inDrive).
  @override
  final RidePlatform platform;

  @override
  List<String> get offerKeywords => const [];

  @override
  List<String> get strongOfferKeywords => const [];

  @override
  List<String> get fareKeywords => const [];

  @override
  bool looksLikeOffer(String rawText) => false;
}

class AdapterRegistry {
  const AdapterRegistry._();

  static final Map<RidePlatform, PlatformAdapter> _adapters = {
    RidePlatform.rapido: RapidoAdapter(),
    RidePlatform.uber: UberAdapter(),
    RidePlatform.ola: OlaAdapter(),
    RidePlatform.porter: PorterAdapter(),
    RidePlatform.nammayatri: PorterAdapter(RidePlatform.nammayatri),
    RidePlatform.indrive: PorterAdapter(RidePlatform.indrive),
  };

  static PlatformAdapter forPlatform(RidePlatform platform) =>
      _adapters[platform]!;

  static PlatformAdapter? fromText(String text) {
    final platform = PlatformRegistry.fromDisplayText(text);
    if (platform == null) return null;
    return forPlatform(platform);
  }
}
