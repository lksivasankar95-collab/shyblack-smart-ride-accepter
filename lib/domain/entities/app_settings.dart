import '../../core/money.dart';
import 'ride_platform.dart';

class AppSettings {
  const AppSettings({
    this.minimumFare = 50,
    this.maxPickupDistanceKm = defaultMaxPickupDistanceKm,
    this.enabledPlatforms = const {
      RidePlatform.rapido,
      RidePlatform.uber,
      RidePlatform.ola,
    },
    this.notificationsEnabled = true,
    this.overlayEnabled = true,
    this.confidenceThreshold = 0.6,
    this.securePackages = defaultSecurePackages,
    this.upiProtectionEnabled = true,
    this.automaticAcceptanceEnabled = false,
  });

  static const double defaultMinimumFare = 50;

  static const double defaultMaxPickupDistanceKm = 2;

  /// Storage bound (older versions allowed up to 50 km; such values keep
  /// working). New input is limited to [pickupInputMinKm]–[pickupInputMaxKm].
  static const double maxPickupDistanceLimitKm = 50;

  /// Owner request 2026-12-23 (1.0.51): pickup range 0 to 10 km. 0 km means
  /// only offers with a 0 km pickup pass.
  static const double pickupInputMinKm = 0;
  static const double pickupInputMaxKm = 10;

  /// Owner request 2026-12-23 (1.0.51): minimum fare range ₹30 to ₹5,000.
  static const double minimumFareInputMin = 30;
  static const double minimumFareInputMax = 5000;

  static bool isValidPickupDistance(double value) =>
      value.isFinite && value >= 0 && value <= maxPickupDistanceLimitKm;

  /// Null when [km] may be entered, else the message to show.
  static String? pickupInputError(double km) =>
      !km.isFinite || km < pickupInputMinKm || km > pickupInputMaxKm
      ? 'Enter 0 to 10 km.'
      : null;

  /// Null when [rupees] may be entered, else the message to show.
  static String? minimumFareInputError(double rupees) =>
      !rupees.isFinite ||
          rupees < minimumFareInputMin ||
          rupees > minimumFareInputMax
      ? 'Enter ₹30 to ₹5,000.'
      : null;

  static const Set<String> defaultSecurePackages = {
    'com.google.android.apps.nbu.paisa.user',
    'com.phonepe.app',
    'net.one97.paytm',
  };

  static final RegExp _packagePattern = RegExp(
    r'^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+$',
  );

  static String? normalizeSecurePackage(String value) {
    final normalized = value.trim().toLowerCase();
    if (!_packagePattern.hasMatch(normalized)) return null;
    return normalized;
  }

  static Set<String> normalizeSecurePackages(Iterable<String> values) {
    return values.map(normalizeSecurePackage).whereType<String>().toSet();
  }

  final double minimumFare;
  final double maxPickupDistanceKm;
  final Set<RidePlatform> enabledPlatforms;
  final bool notificationsEnabled;
  final bool overlayEnabled;
  final double confidenceThreshold;
  final Set<String> securePackages;
  final bool upiProtectionEnabled;
  final bool automaticAcceptanceEnabled;

  bool isPlatformEnabled(RidePlatform platform) =>
      enabledPlatforms.contains(platform);

  bool get hasEnabledPlatform => enabledPlatforms.isNotEmpty;

  int get securePackageCount => securePackages.length;

  int get minimumFarePaise => rupeesToPaise(minimumFare);

  AppSettings copyWith({
    double? minimumFare,
    double? maxPickupDistanceKm,
    Set<RidePlatform>? enabledPlatforms,
    bool? notificationsEnabled,
    bool? overlayEnabled,
    double? confidenceThreshold,
    Set<String>? securePackages,
    bool? upiProtectionEnabled,
    bool? automaticAcceptanceEnabled,
  }) {
    return AppSettings(
      minimumFare: minimumFare ?? this.minimumFare,
      maxPickupDistanceKm: maxPickupDistanceKm ?? this.maxPickupDistanceKm,
      enabledPlatforms: enabledPlatforms ?? this.enabledPlatforms,
      notificationsEnabled: notificationsEnabled ?? this.notificationsEnabled,
      overlayEnabled: overlayEnabled ?? this.overlayEnabled,
      confidenceThreshold: confidenceThreshold ?? this.confidenceThreshold,
      securePackages: securePackages ?? this.securePackages,
      upiProtectionEnabled: upiProtectionEnabled ?? this.upiProtectionEnabled,
      automaticAcceptanceEnabled:
          automaticAcceptanceEnabled ?? this.automaticAcceptanceEnabled,
    );
  }

  String get minimumFareLabel => formatRupees(minimumFare);

  String get maxPickupDistanceLabel {
    final value = maxPickupDistanceKm;
    final text = value == value.roundToDouble()
        ? value.toStringAsFixed(0)
        : value.toStringAsFixed(2);
    return '$text km';
  }
}
