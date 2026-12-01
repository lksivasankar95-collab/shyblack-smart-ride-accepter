import '../entities/monitoring_state.dart';

class MonitoringSession {
  MonitoringSession({MonitoringStatus initial = MonitoringStatus.stopped})
      : _status = initial;

  MonitoringStatus _status;
  String _message = 'Monitoring is stopped.';

  MonitoringStatus get status => _status;
  String get message => _message;
  bool get isRunning => _status == MonitoringStatus.running;
  bool get isPaused => _status == MonitoringStatus.paused;

  void start({bool permissionsReady = true}) {
    if (!permissionsReady) {
      _status = MonitoringStatus.error;
      _message = 'Accessibility permission is required before monitoring.';
      return;
    }
    _status = MonitoringStatus.running;
    _message = 'Monitoring enabled. Offers are filtered on device.';
  }

  void pause() {
    if (_status != MonitoringStatus.running) return;
    _status = MonitoringStatus.paused;
    _message = 'Monitoring paused.';
  }

  void resume() {
    if (_status != MonitoringStatus.paused) return;
    _status = MonitoringStatus.running;
    _message = 'Monitoring resumed.';
  }

  void emergencyStop() {
    _status = MonitoringStatus.stopped;
    _message = 'Emergency stop activated. Monitoring is stopped.';
  }
}
