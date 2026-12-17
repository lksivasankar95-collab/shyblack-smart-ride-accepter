/// [porter] is CAPTURE ONLY (2026-12-16): ShyBlack records its screens so the
/// real offer layout can be learned; it never filters or accepts Porter offers.
/// [nammayatri] and [indrive] are CAPTURE ONLY too (2026-12-17). The enum
/// names are the native wire names.
enum RidePlatform { rapido, uber, ola, porter, nammayatri, indrive }

extension RidePlatformX on RidePlatform {
  String get label => switch (this) {
    RidePlatform.rapido => 'Rapido',
    RidePlatform.uber => 'Uber',
    RidePlatform.ola => 'Ola',
    RidePlatform.porter => 'Porter',
    RidePlatform.nammayatri => 'Namma Yatri',
    RidePlatform.indrive => 'inDrive',
  };

  String get shortLabel => switch (this) {
    RidePlatform.rapido => 'RAP',
    RidePlatform.uber => 'UBR',
    RidePlatform.ola => 'OLA',
    RidePlatform.porter => 'PTR',
    RidePlatform.nammayatri => 'NMY',
    RidePlatform.indrive => 'IND',
  };

  String get packageName => switch (this) {
    RidePlatform.rapido => 'com.rapido.rider',
    RidePlatform.uber => 'com.ubercab.driver',
    RidePlatform.ola => 'com.olacabs.driver',
    RidePlatform.porter => 'com.theporter.android.driverapp',
    RidePlatform.nammayatri => 'in.juspay.nammayatripartner',
    RidePlatform.indrive => 'sinet.startup.inDriver',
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
    // Confirmed on the test phone 2026-12-17 (Namma Yatri Partner 4.15.0,
    // inDrive 5.197.0). inDrive's package has capitals; matching ignores case.
    RidePlatform.nammayatri => const ['in.juspay.nammayatripartner'],
    RidePlatform.indrive => const ['sinet.startup.inDriver'],
  };

  /// True while ShyBlack only captures this platform's screens.
  bool get captureOnly => switch (this) {
    RidePlatform.porter ||
    RidePlatform.nammayatri ||
    RidePlatform.indrive => true,
    _ => false,
  };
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
      for (final package in platform.knownPackages) {
        final known = package.toLowerCase();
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
