class PermissionsState {
  const PermissionsState({
    this.accessibilityEnabled = false,
    this.overlayGranted = false,
    this.notificationsEnabled = false,
    this.batteryOptimizationIgnored = false,
  });

  final bool accessibilityEnabled;
  final bool overlayGranted;
  final bool notificationsEnabled;
  final bool batteryOptimizationIgnored;

  bool get readyForMonitoring => accessibilityEnabled;

  PermissionsState copyWith({
    bool? accessibilityEnabled,
    bool? overlayGranted,
    bool? notificationsEnabled,
    bool? batteryOptimizationIgnored,
  }) {
    return PermissionsState(
      accessibilityEnabled: accessibilityEnabled ?? this.accessibilityEnabled,
      overlayGranted: overlayGranted ?? this.overlayGranted,
      notificationsEnabled: notificationsEnabled ?? this.notificationsEnabled,
      batteryOptimizationIgnored:
          batteryOptimizationIgnored ?? this.batteryOptimizationIgnored,
    );
  }
}
