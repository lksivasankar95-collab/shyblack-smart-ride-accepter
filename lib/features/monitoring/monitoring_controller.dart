import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/compliance.dart';
import '../../core/dependencies.dart';
import '../../core/services/native_bridge.dart';
import '../../domain/entities/app_settings.dart';
import '../../domain/entities/monitoring_state.dart';
import '../../domain/entities/ride_platform.dart';
import '../fare_settings/settings_controller.dart';
import '../permissions/permissions_controller.dart';
import '../ride_history/offers_controller.dart';

class MonitoringController extends Notifier<MonitoringState> {
  Timer? _timer;
  bool _syncing = false;
  bool _resyncRequested = false;
  int _generation = 0;
  // M6 reconciliation: native is authoritative for production auto accept
  // (it is forced OFF after reboot/update). These guard against reading a
  // snapshot that predates a push from this controller.
  int _pushSeq = 0;
  int _pushesInFlight = 0;

  @override
  MonitoringState build() {
    ref.onDispose(() {
      _timer?.cancel();
    });
    ref.listen(settingsProvider, (previous, next) {
      final settings = next.value;
      if (settings != null) {
        // SB1: read native back after every push. This runs the reconcile
        // once settings have loaded (a native forced-OFF after an update is
        // mirrored without monitoring running) and shows the confirmed state
        // right after the Settings dialog. Event-driven, no polling.
        unawaited(_pushSettings(settings).then((_) => syncNow()));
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
    final settingsApplied = await _pushSettings(settings);
    if (generation != _generation) return false;
    if (!settingsApplied) return false;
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
    await _guard(() => ref.read(nativeBridgeProvider).pauseMonitoring());
    await syncNow();
  }

  Future<void> resume() async {
    await _guard(() => ref.read(nativeBridgeProvider).resumeMonitoring());
    await syncNow();
  }

  Future<void> setUpiProtectionActive(bool active) async {
    await _guard(
      () => ref.read(nativeBridgeProvider).setUpiProtectionActive(active),
    );
    await syncNow();
  }

  /// M6: safety-relevant native calls surface failures in the UI instead of
  /// being swallowed. Returns false when Android rejected the call.
  Future<bool> _guard(Future<void> Function() call) async {
    try {
      await call();
      if (state.bridgeError != null) {
        state = state.copyWith(clearBridgeError: true);
      }
      return true;
    } on NativeBridgeException catch (error) {
      state = state.copyWith(
        bridgeError: 'Android did not apply the change: $error',
        message: 'Android did not apply the change: $error',
      );
      return false;
    }
  }

  Future<void> resumeFromUpiProtection() async {
    await setUpiProtectionActive(false);
    if (state.isPaused) await resume();
  }

  Future<void> stop() async {
    _generation++;
    _timer?.cancel();
    _timer = null;
    final stopped = await _guard(
      () => ref.read(nativeBridgeProvider).stopMonitoring(),
    );
    if (!stopped) {
      await syncNow();
      return;
    }
    state = state.copyWith(
      status: MonitoringStatus.stopped,
      message: 'Monitoring stopped. No offers will be processed.',
      lastSyncAt: DateTime.now(),
    );
  }

  Future<void> emergencyStop() => stop();

  Future<void> syncNow() async {
    if (_syncing) {
      // SB1: a sync already in flight may hold a snapshot read before the
      // latest push; run once more after it instead of dropping the request.
      _resyncRequested = true;
      return;
    }
    _syncing = true;
    final generation = _generation;
    final bridge = ref.read(nativeBridgeProvider);
    try {
      final pushSeqBefore = _pushSeq;
      final snapshot = await bridge.getMonitoringSnapshot();
      if (generation != _generation) return;
      await _reconcileAutoAccept(snapshot, pushSeqBefore);
      final pending = await bridge.getPendingDetections();
      if (generation != _generation) return;
      final offers = ref.read(offersProvider.notifier);
      if (pending.isNotEmpty) {
        // H4: acknowledge only after the SQLite transactions committed. If
        // insertion throws, nothing is acknowledged and Android redelivers.
        await offers.addDetections(pending);
        await bridge.acknowledgeDetections(
          pending.map((detection) => detection.id).toList(growable: false),
        );
      }
      // H4: acceptance-state changes arrive as durable native events, even
      // when the detection itself was acknowledged earlier.
      final stateEvents = await bridge.getPendingStateEvents();
      if (stateEvents.isNotEmpty) {
        final applied = await offers.applyStateEvents(stateEvents);
        await bridge.acknowledgeStateEvents(applied);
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
            : _capabilityMessage(snapshot) ?? _messageFor(status),
        lastSyncAt: DateTime.now(),
        minimumFare: snapshot.minimumFare,
        enabledPlatforms: snapshot.enabledPlatforms.isEmpty
            ? state.enabledPlatforms
            : snapshot.enabledPlatforms,
        overlayVisible: snapshot.overlayVisible,
        upiProtectionActive: snapshot.upiProtectionActive,
        secureAppActive: snapshot.secureAppActive,
        nativeAutoAcceptEnabled: snapshot.productionAutoAcceptEnabled,
        complianceAuthorized: snapshot.complianceAuthorized,
        bridgeError: state.bridgeError,
        capability: snapshot.capability,
        capabilityReason: snapshot.capabilityReason,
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
      if (_resyncRequested) {
        _resyncRequested = false;
        unawaited(syncNow());
      }
    }
  }

  /// Native turned production auto accept OFF (reboot/update restore, kill
  /// switch): mirror it in the stored setting so a later push can never turn
  /// it back ON silently. Never turns auto accept ON.
  Future<void> _reconcileAutoAccept(
    NativeMonitoringSnapshot snapshot,
    int pushSeqBefore,
  ) async {
    if (snapshot.productionAutoAcceptEnabled) return;
    // Without platform authorization native execution is always OFF; that
    // is the gate, not the driver switching off, so keep the stored choice.
    if (!kPlatformAcceptanceAuthorized) return;
    if (_pushesInFlight > 0 || _pushSeq != pushSeqBefore) return;
    final current = ref.read(settingsProvider).value;
    if (current == null || !current.automaticAcceptanceEnabled) return;
    await ref
        .read(settingsProvider.notifier)
        .setAutomaticAcceptanceEnabled(false);
  }

  Future<bool> _pushSettings(AppSettings settings) async {
    final bridge = ref.read(nativeBridgeProvider);
    _pushSeq++;
    _pushesInFlight++;
    try {
      return await _pushSettingsNow(bridge, settings);
    } finally {
      _pushesInFlight--;
    }
  }

  Future<bool> _pushSettingsNow(
    NativeBridge bridge,
    AppSettings settings,
  ) async {
    final applied = await _guard(
      () => bridge.syncSettings(
        minimumFare: settings.minimumFare,
        maxPickupDistanceKm: settings.maxPickupDistanceKm,
        platforms: settings.enabledPlatforms,
        notificationsEnabled: settings.notificationsEnabled,
        overlayEnabled: settings.overlayEnabled,
        securePackages: settings.securePackages,
        upiProtectionEnabled: settings.upiProtectionEnabled,
        automaticAcceptanceEnabled: settings.automaticAcceptanceEnabled,
      ),
    );
    await bridge.setOverlayEnabled(settings.overlayEnabled);
    return applied;
  }

  void _ensureTimer() {
    _timer ??= Timer.periodic(const Duration(seconds: 1), (_) {
      unawaited(syncNow());
    });
  }

  /// While RUNNING, explain any native state other than ACTIVE.
  String? _capabilityMessage(NativeMonitoringSnapshot snapshot) {
    if (snapshot.status != MonitoringStatus.running) return null;
    final capability = snapshot.capability;
    if (capability.isActive || capability == MonitoringCapability.unknown) {
      return null;
    }
    return capability.describe(snapshot.capabilityReason);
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
