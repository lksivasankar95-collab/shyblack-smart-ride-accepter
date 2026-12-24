import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/widgets/shy_widgets.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/diagnostics_snapshot.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/monitoring_state.dart';
import 'package:shyblack_smart_ride_accepter/features/diagnostics/diagnostics_export.dart';

/// All-app / background / screen-off project (UNIT, synthetic values).
void main() {
  const nativeNames = {
    'MONITORING_ACTIVE': MonitoringCapability.active,
    'MONITORING_PAUSED': MonitoringCapability.paused,
    'ACCESSIBILITY_DISABLED': MonitoringCapability.accessibilityDisabled,
    'PERMISSION_MISSING': MonitoringCapability.permissionMissing,
    'SERVICE_STOPPED': MonitoringCapability.serviceStopped,
    'PROCESS_RESTARTING': MonitoringCapability.processRestarting,
    'SCREEN_LOCKED': MonitoringCapability.screenLocked,
    'SCREEN_OFF': MonitoringCapability.screenOff,
    'CAPABILITY_RESTRICTED': MonitoringCapability.capabilityRestricted,
    'MONITORING_ERROR': MonitoringCapability.error,
  };

  test('every native monitoring state maps; unknown values stay unknown', () {
    nativeNames.forEach((wire, expected) {
      expect(MonitoringCapabilityX.fromNative(wire), expected, reason: wire);
    });
    expect(
      nativeNames.values.toSet(),
      MonitoringCapability.values.toSet()..remove(MonitoringCapability.unknown),
    );
    expect(
      MonitoringCapabilityX.fromNative(null),
      MonitoringCapability.unknown,
    );
    expect(
      MonitoringCapabilityX.fromNative('ACTIVE'),
      MonitoringCapability.unknown,
    );
  });

  test('fully active only when running and native state is ACTIVE', () {
    for (final capability in MonitoringCapability.values) {
      final state = MonitoringState(
        status: MonitoringStatus.running,
        capability: capability,
      );
      final expected =
          capability == MonitoringCapability.active ||
          capability == MonitoringCapability.unknown;
      expect(state.isFullyActive, expected, reason: capability.name);
    }
    expect(
      const MonitoringState(
        status: MonitoringStatus.paused,
        capability: MonitoringCapability.active,
      ).isFullyActive,
      isFalse,
    );
  });

  test('descriptions never promise detection for degraded states', () {
    for (final capability in MonitoringCapability.values) {
      if (capability.isActive || capability == MonitoringCapability.unknown) {
        continue;
      }
      final text = capability.describe(null).toLowerCase();
      expect(text, isNotEmpty, reason: capability.name);
      expect(text, isNot(contains('all monitoring components are running')));
    }
  });

  Future<String> pillText(
    WidgetTester tester,
    MonitoringStatus status,
    MonitoringCapability capability,
  ) async {
    await tester.pumpWidget(
      MaterialApp(
        home: Scaffold(
          body: StatusPill(status: status, capability: capability),
        ),
      ),
    );
    return tester.widget<Text>(find.byType(Text)).data!;
  }

  testWidgets('status pill never shows MONITORING unless ACTIVE', (
    tester,
  ) async {
    expect(
      await pillText(
        tester,
        MonitoringStatus.running,
        MonitoringCapability.active,
      ),
      'MONITORING',
    );
    expect(
      await pillText(
        tester,
        MonitoringStatus.running,
        MonitoringCapability.screenOff,
      ),
      'SCREEN OFF',
    );
    expect(
      await pillText(
        tester,
        MonitoringStatus.running,
        MonitoringCapability.processRestarting,
      ),
      'RECONNECTING',
    );
    // Older native build without the field keeps the previous label.
    expect(
      await pillText(
        tester,
        MonitoringStatus.running,
        MonitoringCapability.unknown,
      ),
      'MONITORING',
    );
    expect(
      await pillText(
        tester,
        MonitoringStatus.stopped,
        MonitoringCapability.serviceStopped,
      ),
      'STOPPED',
    );
  });

  test(
    'diagnostics export keeps screen context counts and drops hostile keys',
    () {
      final now = DateTime.utc(2026, 12, 12, 10, 7, 42);
      final export = DiagnosticsExport.encode(
        DiagnosticsExport.build(
          deviceReport: {
            'monitoringState': 'SCREEN_OFF',
            'monitoringStateReason': 'screen_off',
            'accessibilityBound': true,
            'screenContext': {
              'screen': 'off',
              'counts': {
                'off.ride_event': 14,
                'off.detection_node': 2,
                'locked.detection_ocr': 1,
                'off.com.whatsapp': 99,
                'on.Rider +91 98765 43210': 3,
                'off.ocr_capture_failed': 'many',
              },
              'transitions': [
                {'at': now.millisecondsSinceEpoch, 'screen': 'off'},
                {'at': now.millisecondsSinceEpoch, 'screen': 'com.whatsapp'},
                {'at': 'yesterday', 'screen': 'on'},
              ],
            },
          },
          settings: const AppSettings(),
          diagnostics: const DiagnosticsSnapshot(),
          offers: const [],
          now: now,
        ),
      );
      expect(export, contains('"monitoringState": "SCREEN_OFF"'));
      expect(export, contains('"off.ride_event": 14'));
      expect(export, contains('"off.detection_node": 2'));
      expect(export, contains('"locked.detection_ocr": 1'));
      expect(export, contains('"at": "2026-12-12T10:07:00.000Z"'));
      expect(export, isNot(contains('whatsapp')));
      expect(export, isNot(contains('98765')));
      expect(export, isNot(contains('many')));
      expect(export, isNot(contains('yesterday')));
      final leaks = DiagnosticsRedactor.findLeaks(
        export,
        known: const ['com.whatsapp', '98765 43210'],
      );
      expect(leaks, isEmpty, reason: leaks.join('\n'));
    },
  );
}
