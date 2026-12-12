import 'monitoring_capability.dart';
import 'ride_platform.dart';

export 'monitoring_capability.dart';

enum MonitoringStatus { stopped, starting, running, paused, error }

extension MonitoringStatusX on MonitoringStatus {
  String get label => switch (this) {
    MonitoringStatus.stopped => 'Stopped',
    MonitoringStatus.starting => 'Starting',
    MonitoringStatus.running => 'Monitoring',
    MonitoringStatus.paused => 'Paused',
    MonitoringStatus.error => 'Error',
  };

  bool get isActive => this == MonitoringStatus.running;
  bool get isPaused => this == MonitoringStatus.paused;

  static MonitoringStatus fromNative(String? value) {
    return switch (value) {
      'running' => MonitoringStatus.running,
      'paused' => MonitoringStatus.paused,
      'starting' => MonitoringStatus.starting,
      'error' => MonitoringStatus.error,
      _ => MonitoringStatus.stopped,
    };
  }
}

class MonitoringState {
  const MonitoringState({
    this.status = MonitoringStatus.stopped,
    this.message = 'Monitoring is stopped.',
    this.lastSyncAt,
    this.minimumFare = 50,
    this.enabledPlatforms = const {
      RidePlatform.rapido,
      RidePlatform.uber,
      RidePlatform.ola,
    },
    this.overlayVisible = false,
    this.upiProtectionActive = false,
    this.secureAppActive = false,
    this.nativeAutoAcceptEnabled = false,
    this.complianceAuthorized = false,
    this.bridgeError,
    this.capability = MonitoringCapability.unknown,
    this.capabilityReason,
  });

  final MonitoringStatus status;
  final String message;
  final DateTime? lastSyncAt;
  final double minimumFare;
  final Set<RidePlatform> enabledPlatforms;
  final bool overlayVisible;
  final bool upiProtectionActive;
  final bool secureAppActive;

  /// Production auto-accept as enforced by Android (authoritative, M6).
  final bool nativeAutoAcceptEnabled;

  /// Whether this build has documented ride-platform authorization.
  final bool complianceAuthorized;

  /// Last safety-relevant bridge failure, surfaced to the driver (M6).
  final String? bridgeError;

  /// Explicit native monitoring state (all-app/background project).
  final MonitoringCapability capability;
  final String? capabilityReason;

  /// Running and, when the native build reports it, every component active.
  /// The UI must not show "Monitoring" otherwise.
  bool get isFullyActive =>
      status == MonitoringStatus.running &&
      (capability.isActive || capability == MonitoringCapability.unknown);

  bool get isRunning => status == MonitoringStatus.running;
  bool get isPaused => status == MonitoringStatus.paused;

  MonitoringState copyWith({
    MonitoringStatus? status,
    String? message,
    DateTime? lastSyncAt,
    double? minimumFare,
    Set<RidePlatform>? enabledPlatforms,
    bool? overlayVisible,
    bool? upiProtectionActive,
    bool? secureAppActive,
    bool? nativeAutoAcceptEnabled,
    bool? complianceAuthorized,
    String? bridgeError,
    bool clearBridgeError = false,
    MonitoringCapability? capability,
    String? capabilityReason,
  }) {
    return MonitoringState(
      status: status ?? this.status,
      message: message ?? this.message,
      lastSyncAt: lastSyncAt ?? this.lastSyncAt,
      minimumFare: minimumFare ?? this.minimumFare,
      enabledPlatforms: enabledPlatforms ?? this.enabledPlatforms,
      overlayVisible: overlayVisible ?? this.overlayVisible,
      upiProtectionActive: upiProtectionActive ?? this.upiProtectionActive,
      secureAppActive: secureAppActive ?? this.secureAppActive,
      nativeAutoAcceptEnabled:
          nativeAutoAcceptEnabled ?? this.nativeAutoAcceptEnabled,
      complianceAuthorized: complianceAuthorized ?? this.complianceAuthorized,
      bridgeError: clearBridgeError ? null : (bridgeError ?? this.bridgeError),
      capability: capability ?? this.capability,
      capabilityReason: capabilityReason ?? this.capabilityReason,
    );
  }
}
