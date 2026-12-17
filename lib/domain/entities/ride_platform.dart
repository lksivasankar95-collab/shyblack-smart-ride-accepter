/// [porter] is CAPTURE ONLY (2026-12-16): ShyBlack records its screens so the
/// real offer layout can be learned; it never filters or accepts Porter offers.
enum RidePlatform { rapido, uber, ola, porter }

extension RidePlatformX on RidePlatform {
  String get label => switch (this) {
    RidePlatform.rapido => 'Rapido',
    RidePlatform.uber => 'Uber',
    RidePlatform.ola => 'Ola',
    RidePlatform.porter => 'Porter',
  };

  String get shortLabel => switch (this) {
    RidePlatform.rapido => 'RAP',
    RidePlatform.uber => 'UBR',
    RidePlatform.ola => 'OLA',
    RidePlatform.porter => 'PTR',
  };

  String get packageName => switch (this) {
    RidePlatform.rapido => 'com.rapido.rider',
    RidePlatform.uber => 'com.ubercab.driver',
    RidePlatform.ola => 'com.olacabs.driver',
    RidePlatform.porter => 'com.theporter.android.driverapp',
  };

  List<String> get knownPackages => switch (this) {
    // Current Rapido builds ship a single combined app under
    // com.rapido.rider that runs captain mode. Passenger-only package
    // (com.rapido.passenger) must never be treated as a driver source.
    RidePlatform.rapido => const ['com.rapido.captain', 'com.rapido.rider'],
    RidePlatform.uber => const ['com.ubercab.driver'],
    RidePlatform.ola => const ['com.olacabs.driver', 'com.olacabs.oladriver'],
    // Confirmed on the test phone 2026-12-16 (Porter Partner 5.177.0).
    RidePlatform.porter => const ['com.theporter.android.driverapp'],
  };

  /// True while ShyBlack only captures this platform's screens.
  bool get captureOnly => this == RidePlatform.porter;
}

extension RidePlatformSetX on Set<RidePlatform> {
  String get csv => map((platform) => platform.name).join(',');
}

class PlatformRegistry {
  const PlatformRegistry._();

  static RidePlatform? fromPackageName(String? packageName) {
    if (packageName == null || packageName.trim().isEmpty) return null;
    final normalized = packageName.trim().toLowerCase();
    for (final platform in RidePlatform.values) {
      for (final known in platform.knownPackages) {
        if (normalized == known || normalized.startsWith('$known.')) {
          return platform;
        }
      }
    }
    return null;
  }

  static RidePlatform? fromDisplayText(String text) {
    final lower = text.toLowerCase();
    if (lower.contains('rapido')) return RidePlatform.rapido;
    if (lower.contains('uber')) return RidePlatform.uber;
    if (RegExp(r'\bola\b').hasMatch(lower)) return RidePlatform.ola;
    return null;
  }

  static Set<RidePlatform> fromCsv(String? csv) {
    if (csv == null || csv.trim().isEmpty) return <RidePlatform>{};
    final names = csv.split(',').map((value) => value.trim()).toSet();
    return RidePlatform.values
        .where((platform) => names.contains(platform.name))
        .toSet();
  }
}
