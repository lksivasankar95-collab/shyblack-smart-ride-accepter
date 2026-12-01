import 'ride_platform.dart';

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
  });

  final MonitoringStatus status;
  final String message;
  final DateTime? lastSyncAt;
  final double minimumFare;
  final Set<RidePlatform> enabledPlatforms;
  final bool overlayVisible;
  final bool upiProtectionActive;
  final bool secureAppActive;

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
    );
  }
}
