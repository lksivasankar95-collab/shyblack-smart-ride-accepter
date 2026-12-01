import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/monitoring_state.dart';
import 'package:shyblack_smart_ride_accepter/domain/usecases/monitoring_session.dart';

void main() {
  group('MonitoringSession', () {
    test('starts only when permissions are ready', () {
      final session = MonitoringSession()..start(permissionsReady: false);
      expect(session.status, MonitoringStatus.error);
      expect(session.isRunning, isFalse);

      session.start();
      expect(session.status, MonitoringStatus.running);
      expect(session.isRunning, isTrue);
    });

    test('pause and resume transition correctly', () {
      final session = MonitoringSession()..start();
      session.pause();
      expect(session.status, MonitoringStatus.paused);
      expect(session.isPaused, isTrue);

      session.resume();
      expect(session.status, MonitoringStatus.running);
    });

    test('emergency stop immediately halts monitoring', () {
      final session = MonitoringSession()..start();
      session.emergencyStop();
      expect(session.status, MonitoringStatus.stopped);
      expect(session.isRunning, isFalse);
      expect(session.message, contains('Emergency stop'));
    });

    test('pause is ignored when stopped', () {
      final session = MonitoringSession();
      session.pause();
      expect(session.status, MonitoringStatus.stopped);
    });

    test('emergency stop while running cannot be resumed', () {
      final session = MonitoringSession()..start();
      session.emergencyStop();
      session.resume();
      expect(session.status, MonitoringStatus.stopped);
      expect(session.isRunning, isFalse);
    });

    test('pause while running prevents processing until resume', () {
      final session = MonitoringSession()..start();
      session.pause();
      expect(session.isRunning, isFalse);
      expect(session.isPaused, isTrue);
      session.resume();
      expect(session.isRunning, isTrue);
    });
  });
}
