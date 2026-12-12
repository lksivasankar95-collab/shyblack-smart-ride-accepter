/// Explicit monitoring capability state, computed natively by
/// `MonitoringCapabilityPolicy` (all-app/background project). `active` is
/// reported only when every component needed for detection is running.
/// [unknown] means the native build did not report a state.
enum MonitoringCapability {
  active,
  paused,
  accessibilityDisabled,
  permissionMissing,
  serviceStopped,
  processRestarting,
  screenLocked,
  screenOff,
  capabilityRestricted,
  error,
  unknown,
}

extension MonitoringCapabilityX on MonitoringCapability {
  static MonitoringCapability fromNative(String? value) => switch (value) {
    'MONITORING_ACTIVE' => MonitoringCapability.active,
    'MONITORING_PAUSED' => MonitoringCapability.paused,
    'ACCESSIBILITY_DISABLED' => MonitoringCapability.accessibilityDisabled,
    'PERMISSION_MISSING' => MonitoringCapability.permissionMissing,
    'SERVICE_STOPPED' => MonitoringCapability.serviceStopped,
    'PROCESS_RESTARTING' => MonitoringCapability.processRestarting,
    'SCREEN_LOCKED' => MonitoringCapability.screenLocked,
    'SCREEN_OFF' => MonitoringCapability.screenOff,
    'CAPABILITY_RESTRICTED' => MonitoringCapability.capabilityRestricted,
    'MONITORING_ERROR' => MonitoringCapability.error,
    _ => MonitoringCapability.unknown,
  };

  bool get isActive => this == MonitoringCapability.active;

  /// Short label for the status pill.
  String get label => switch (this) {
    MonitoringCapability.active => 'Monitoring',
    MonitoringCapability.paused => 'Paused',
    MonitoringCapability.accessibilityDisabled => 'Accessibility off',
    MonitoringCapability.permissionMissing => 'Permission missing',
    MonitoringCapability.serviceStopped => 'Service stopped',
    MonitoringCapability.processRestarting => 'Reconnecting',
    MonitoringCapability.screenLocked => 'Screen locked',
    MonitoringCapability.screenOff => 'Screen off',
    MonitoringCapability.capabilityRestricted => 'Limited',
    MonitoringCapability.error => 'Error',
    MonitoringCapability.unknown => 'Unknown',
  };

  /// What the driver should know; never promises detection that is not running.
  String describe(String? reason) => switch (this) {
    MonitoringCapability.active =>
      'All monitoring components are running. Ride offers are checked while '
          'you use other apps.',
    MonitoringCapability.paused => 'Monitoring is paused.',
    MonitoringCapability.accessibilityDisabled =>
      'The ShyBlack accessibility service is turned off. Offers cannot be '
          'detected until it is enabled in Android Settings.',
    MonitoringCapability.permissionMissing =>
      'Notifications are blocked, so the persistent monitoring notification '
          'and offer alerts cannot be shown.',
    MonitoringCapability.serviceStopped =>
      'The monitoring service is not running. Press Start to restart it.',
    MonitoringCapability.processRestarting =>
      'The accessibility service is enabled but not connected yet. Android '
          'may be restarting it; detection is not running right now.',
    MonitoringCapability.screenLocked =>
      'The phone is locked. Detection depends on whether the ride app shows '
          'its offer over the lock screen.',
    MonitoringCapability.screenOff =>
      'The screen is off. Android may not deliver ride-app screen content '
          'while the display is off.',
    MonitoringCapability.capabilityRestricted => switch (reason) {
      'battery_optimization_active' =>
        'Battery optimization is on for ShyBlack; Android may stop '
            'monitoring in the background.',
      'background_restricted' =>
        'Background activity is restricted for ShyBlack in Android Settings.',
      'ocr_unavailable_api_below_30' =>
        'This Android version cannot take accessibility screenshots, so the '
            'OCR fallback is unavailable.',
      'no_platform_enabled' => 'No ride platform is enabled.',
      _ => 'Monitoring is running with reduced capability.',
    },
    MonitoringCapability.error => 'Monitoring failed to start.',
    MonitoringCapability.unknown => '',
  };
}
