import '../domain/entities/app_settings.dart';
import '../domain/entities/ride_platform.dart';
import 'compliance.dart';

/// Why automatic execution does not run for a platform. Order = first block.
enum AutoAcceptBlock {
  /// Execution may run (only possible once platform authorization exists).
  none,
  preferenceOff,
  platformDisabled,
  masterOff,
  testMode,
  notAuthorized,
  manualOnlyPlatform,
}

/// The driver's PREFERENCE for one platform, kept apart from whether
/// ShyBlack is allowed to EXECUTE it. A preference can be ON while execution
/// is BLOCKED; the UI must show both and never present a blocked preference
/// as active acceptance.
class AutoAcceptStatus {
  const AutoAcceptStatus({
    required this.platform,
    required this.preferenceOn,
    required this.block,
  });

  final RidePlatform platform;
  final bool preferenceOn;
  final AutoAcceptBlock block;

  bool get executionAllowed => block == AutoAcceptBlock.none;

  String get preferenceLabel => preferenceOn ? 'ON' : 'OFF';

  String get executionLabel => executionAllowed ? 'ACTIVE' : 'BLOCKED';

  String get reason => switch (block) {
    AutoAcceptBlock.none => 'Eligible offers are accepted automatically',
    AutoAcceptBlock.preferenceOff => 'Auto-accept is off for ${platform.label}',
    AutoAcceptBlock.platformDisabled =>
      '${platform.label} is not selected for monitoring',
    AutoAcceptBlock.masterOff => 'Automatic acceptance (master) is off',
    AutoAcceptBlock.testMode => 'Test mode is on: no real actions',
    AutoAcceptBlock.notAuthorized => 'Platform authorization required',
    AutoAcceptBlock.manualOnlyPlatform =>
      '${platform.label} is manual-only: you tap Match yourself',
  };

  /// e.g. "Preference ON · Execution BLOCKED: Platform authorization required"
  String get summary => executionAllowed
      ? 'Preference ON · Execution ACTIVE'
      : 'Preference $preferenceLabel · Execution BLOCKED: $reason';

  static const manualOnly = {RidePlatform.uber};

  static AutoAcceptStatus of(
    AppSettings settings,
    RidePlatform platform, {
    bool authorized = kPlatformAcceptanceAuthorized,
    bool testMode = false,
  }) {
    final preferenceOn = settings.isAutoAcceptPreferred(platform);
    final block = !preferenceOn
        ? AutoAcceptBlock.preferenceOff
        : !settings.isPlatformEnabled(platform)
        ? AutoAcceptBlock.platformDisabled
        : !settings.automaticAcceptanceEnabled
        ? AutoAcceptBlock.masterOff
        : testMode
        ? AutoAcceptBlock.testMode
        : !authorized
        ? AutoAcceptBlock.notAuthorized
        : manualOnly.contains(platform)
        ? AutoAcceptBlock.manualOnlyPlatform
        : AutoAcceptBlock.none;
    return AutoAcceptStatus(
      platform: platform,
      preferenceOn: preferenceOn,
      block: block,
    );
  }

  /// True only when at least one platform may really execute.
  static bool anyExecutionAllowed(
    AppSettings settings, {
    bool authorized = kPlatformAcceptanceAuthorized,
    bool testMode = false,
  }) => RidePlatform.values.any(
    (p) => of(
      settings,
      p,
      authorized: authorized,
      testMode: testMode,
    ).executionAllowed,
  );
}
