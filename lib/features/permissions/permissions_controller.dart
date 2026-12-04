import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/dependencies.dart';
import '../../domain/entities/permissions_state.dart';

class PermissionsController extends AsyncNotifier<PermissionsState> {
  @override
  Future<PermissionsState> build() {
    return ref.read(nativeBridgeProvider).getPermissions();
  }

  Future<PermissionsState> refresh() async {
    final permissions = await ref.read(nativeBridgeProvider).getPermissions();
    state = AsyncData(permissions);
    return permissions;
  }

  Future<void> openAccessibilitySettings() =>
      ref.read(nativeBridgeProvider).openAccessibilitySettings();

  Future<void> openOverlaySettings() =>
      ref.read(nativeBridgeProvider).openOverlaySettings();

  Future<void> requestNotificationPermission() =>
      ref.read(nativeBridgeProvider).requestNotificationPermission();

  Future<void> openNotificationSettings() =>
      ref.read(nativeBridgeProvider).openNotificationSettings();

  Future<void> openBatteryOptimizationSettings() =>
      ref.read(nativeBridgeProvider).openBatteryOptimizationSettings();
}

final permissionsProvider =
    AsyncNotifierProvider<PermissionsController, PermissionsState>(
      PermissionsController.new,
    );
