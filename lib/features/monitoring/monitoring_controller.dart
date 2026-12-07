import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/dependencies.dart';
import '../../domain/entities/app_settings.dart';
import '../../domain/entities/monitoring_state.dart';
import '../../domain/entities/ride_platform.dart';
import '../fare_settings/settings_controller.dart';
import '../permissions/permissions_controller.dart';
import '../ride_history/offers_controller.dart';

class MonitoringController extends Notifier<MonitoringState> {
  Timer? _timer;
  bool _syncing = false;
  int _generation = 0;

  @override
  MonitoringState build() {
    ref.onDispose(() {
      _timer?.cancel();
    });
    ref.listen(settingsProvider, (previous, next) {
      final settings = next.value;
      if (settings != null) {
        unawaited(_pushSettings(settings));
      }
    });
    Future.microtask(syncNow);
    return const MonitoringState();
  }

  Future<bool> start() async {
    final generation = ++_generation;
    final settings = await ref.read(settingsProvider.future);
    if (generation != _generation) return false;
    if (!settings.hasEnabledPlatform) {
      state = state.copyWith(
        status: MonitoringStatus.error,
        message: 'Select at least one ride platform before starting.',
      );
      return false;
    }

    final permissions = await ref.read(permissionsProvider.notifier).refresh();
    if (generation != _generation) return false;
    if (!permissions.accessibilityEnabled) {
      state = state.copyWith(
        status: MonitoringStatus.error,
        message: 'Accessibility permission is required to detect ride offers.',
        minimumFare: settings.minimumFare,
        enabledPlatforms: settings.enabledPlatforms,
      );
      return false;
    }

    final bridge = ref.read(nativeBridgeProvider);
    await _pushSettings(settings);
    if (generation != _generation) return false;
    final started = await bridge.startMonitoring();
    if (generation != _generation) return false;
    if (!started) {
      state = state.copyWith(
        status: MonitoringStatus.error,
        message:
            'Android did not start the monitoring service. Check permissions.',
      );
      return false;
    }

    state = state.copyWith(
      status: MonitoringStatus.starting,
      message: 'Monitoring service is starting.',
      minimumFare: settings.minimumFare,
      enabledPlatforms: settings.enabledPlatforms,
    );
    _ensureTimer();

    for (var attempt = 0; attempt < 20; attempt++) {
      await Future<void>.delayed(const Duration(milliseconds: 100));
      if (generation != _generation) return true;
      await syncNow();
      if (generation != _generation) return true;
      if (state.status == MonitoringStatus.running ||
          state.status == MonitoringStatus.paused ||
          state.status == MonitoringStatus.error) {
        break;
      }
    }

    if (generation == _generation &&
        state.status != MonitoringStatus.running &&
        state.status != MonitoringStatus.paused &&
        state.status != MonitoringStatus.error) {
      state = state.copyWith(
        status: MonitoringStatus.starting,
        message: 'Monitoring service is starting.',
      );
      _ensureTimer();
    }
    return true;
  }

  Future<void> pause() async {
    await ref.read(nativeBridgeProvider).pauseMonitoring();
    await syncNow();
  }

  Future<void> resume() async {
    await ref.read(nativeBridgeProvider).resumeMonitoring();
    await syncNow();
  }

  Future<void> setUpiProtectionActive(bool active) async {
    await ref.read(nativeBridgeProvider).setUpiProtectionActive(active);
    await syncNow();
  }

  Future<void> resumeFromUpiProtection() async {
    await setUpiProtectionActive(false);
    if (state.isPaused) await resume();
  }

  Future<void> stop() async {
    _generation++;
    _timer?.cancel();
    _timer = null;
    await ref.read(nativeBridgeProvider).stopMonitoring();
    state = state.copyWith(
      status: MonitoringStatus.stopped,
      message: 'Monitoring stopped. No offers will be processed.',
      lastSyncAt: DateTime.now(),
    );
  }

  Future<void> emergencyStop() => stop();

  Future<void> syncNow() async {
    if (_syncing) return;
    _syncing = true;
    final generation = _generation;
    final bridge = ref.read(nativeBridgeProvider);
    try {
      final snapshot = await bridge.getMonitoringSnapshot();
      if (generation != _generation) return;
      final pending = await bridge.getPendingDetections();
      if (generation != _generation) return;
      if (pending.isNotEmpty) {
        await ref.read(offersProvider.notifier).addDetections(pending);
        await bridge.acknowledgeDetections(
          pending.map((detection) => detection.id).toList(growable: false),
        );
      }
      if (generation != _generation) return;

      final status = snapshot.status;
      state = MonitoringState(
        status: status,
        message: snapshot.upiProtectionActive
            ? 'UPI protection is active. Overlay and offer capture are paused '
                  'until you explicitly resume monitoring.'
            : snapshot.secureAppActive
            ? 'Safe pause while a payment or banking app is open. '
                  'Detection resumes automatically when you return.'
            : _messageFor(status),
        lastSyncAt: DateTime.now(),
        minimumFare: snapshot.minimumFare,
        enabledPlatforms: snapshot.enabledPlatforms.isEmpty
            ? state.enabledPlatforms
            : snapshot.enabledPlatforms,
        overlayVisible: snapshot.overlayVisible,
        upiProtectionActive: snapshot.upiProtectionActive,
        secureAppActive: snapshot.secureAppActive,
      );

      if (status == MonitoringStatus.running ||
          status == MonitoringStatus.paused ||
          status == MonitoringStatus.starting) {
        _ensureTimer();
      } else {
        _timer?.cancel();
        _timer = null;
      }
    } catch (error) {
      state = state.copyWith(
        status: MonitoringStatus.error,
        message: 'Unable to synchronise with Android service: $error',
      );
    } finally {
      _syncing = false;
    }
  }

  Future<void> _pushSettings(AppSettings settings) async {
    final bridge = ref.read(nativeBridgeProvider);
    await bridge.syncSettings(
      minimumFare: settings.minimumFare,
      maxPickupDistanceKm: settings.maxPickupDistanceKm,
      platforms: settings.enabledPlatforms,
      notificationsEnabled: settings.notificationsEnabled,
      overlayEnabled: settings.overlayEnabled,
      securePackages: settings.securePackages,
      upiProtectionEnabled: settings.upiProtectionEnabled,
      automaticAcceptanceEnabled: settings.automaticAcceptanceEnabled,
    );
    await bridge.setOverlayEnabled(settings.overlayEnabled);
  }

  void _ensureTimer() {
    _timer ??= Timer.periodic(const Duration(seconds: 1), (_) {
      unawaited(syncNow());
    });
  }

  String _messageFor(MonitoringStatus status) {
    return switch (status) {
      MonitoringStatus.running =>
        'Monitoring enabled. Eligible offers are highlighted on device.',
      MonitoringStatus.paused => 'Monitoring is paused.',
      MonitoringStatus.starting => 'Monitoring service is starting.',
      MonitoringStatus.error =>
        'Monitoring service reported an error. Review permissions.',
      MonitoringStatus.stopped => 'Monitoring is stopped.',
    };
  }
}

final monitoringProvider =
    NotifierProvider<MonitoringController, MonitoringState>(
      MonitoringController.new,
    );

extension MonitoringPlatforms on MonitoringState {
  bool isPlatformEnabled(RidePlatform platform) =>
      enabledPlatforms.contains(platform);
}
