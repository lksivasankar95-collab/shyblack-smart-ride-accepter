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
    this.autoAcceptPlatforms = const {},
  });

  static const double defaultMinimumFare = 50;

  static const double defaultMaxPickupDistanceKm = 2;

  static const double maxPickupDistanceLimitKm = 50;

  static bool isValidPickupDistance(double value) =>
      value.isFinite && value > 0 && value <= maxPickupDistanceLimitKm;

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

  /// The driver's master auto-accept PREFERENCE (confirmed dialog). It is
  /// not an execution state: execution also needs the platform preference,
  /// production mode and platform authorization (see auto_accept_status.dart).
  final bool automaticAcceptanceEnabled;

  /// Per-platform auto-accept preferences (independent; default none).
  final Set<RidePlatform> autoAcceptPlatforms;

  bool isAutoAcceptPreferred(RidePlatform platform) =>
      autoAcceptPlatforms.contains(platform);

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
    Set<RidePlatform>? autoAcceptPlatforms,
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
      autoAcceptPlatforms: autoAcceptPlatforms ?? this.autoAcceptPlatforms,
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
