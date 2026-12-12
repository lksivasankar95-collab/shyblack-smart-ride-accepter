import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/dependencies.dart';
import '../../domain/entities/app_settings.dart';
import '../../domain/entities/ride_platform.dart';

class SettingsController extends AsyncNotifier<AppSettings> {
  @override
  Future<AppSettings> build() async {
    final repository = await ref.watch(settingsRepositoryProvider.future);
    return repository.load();
  }

  Future<void> applyMinimumFare(double fare) async {
    final current = state.value;
    if (current == null) return;
    if (!fare.isFinite || fare <= 0) return;
    await _persist(current.copyWith(minimumFare: fare));
  }

  Future<void> applyPickupDistance(double km) async {
    final current = state.value;
    if (current == null) return;
    if (!AppSettings.isValidPickupDistance(km)) return;
    await _persist(current.copyWith(maxPickupDistanceKm: km));
  }

  Future<void> setPlatformEnabled(RidePlatform platform, bool enabled) async {
    final current = state.value;
    if (current == null) return;
    final next = {...current.enabledPlatforms};
    if (enabled) {
      next.add(platform);
    } else {
      next.remove(platform);
    }
    await _persist(current.copyWith(enabledPlatforms: next));
  }

  Future<void> setNotificationsEnabled(bool enabled) async {
    final current = state.value;
    if (current == null) return;
    await _persist(current.copyWith(notificationsEnabled: enabled));
  }

  Future<void> setOverlayEnabled(bool enabled) async {
    final current = state.value;
    if (current == null) return;
    await _persist(current.copyWith(overlayEnabled: enabled));
  }

  Future<void> setUpiProtectionEnabled(bool enabled) async {
    final current = state.value;
    if (current == null) return;
    await _persist(current.copyWith(upiProtectionEnabled: enabled));
  }

  /// Saves the master auto-accept PREFERENCE and publishes the value read
  /// back from storage, so the switch shows ON only after it persisted.
  /// Execution stays gated separately (AutoAcceptStatus, native gate).
  Future<void> setAutomaticAcceptanceEnabled(bool enabled) async {
    final current = state.value;
    if (current == null) return;
    await _persistAndReadBack(
      current.copyWith(automaticAcceptanceEnabled: enabled),
    );
  }

  /// Per-platform preference; never touches the other platforms.
  Future<void> setPlatformAutoAccept(
    RidePlatform platform,
    bool enabled,
  ) async {
    final current = state.value;
    if (current == null) return;
    final next = {...current.autoAcceptPlatforms};
    if (enabled) {
      next.add(platform);
    } else {
      next.remove(platform);
    }
    await _persistAndReadBack(current.copyWith(autoAcceptPlatforms: next));
  }

  Future<void> _persistAndReadBack(AppSettings next) async {
    final repository = await ref.read(settingsRepositoryProvider.future);
    await repository.save(next);
    state = AsyncData(await repository.load());
  }

  Future<void> setSecurePackages(Iterable<String> packages) async {
    final current = state.value;
    if (current == null) return;
    await _persist(
      current.copyWith(
        securePackages: AppSettings.normalizeSecurePackages(packages),
      ),
    );
  }

  Future<void> reload() async {
    state = const AsyncLoading();
    state = await AsyncValue.guard(() async {
      final repository = await ref.read(settingsRepositoryProvider.future);
      return repository.load();
    });
  }

  Future<void> _persist(AppSettings next) async {
    final repository = await ref.read(settingsRepositoryProvider.future);
    await repository.save(next);
    state = AsyncData(next);
  }
}

final settingsProvider = AsyncNotifierProvider<SettingsController, AppSettings>(
  SettingsController.new,
);
