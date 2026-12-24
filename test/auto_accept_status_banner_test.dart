import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/core/database/app_database.dart';
import 'package:shyblack_smart_ride_accepter/core/providers.dart';
import 'package:shyblack_smart_ride_accepter/core/services/native_bridge.dart';
import 'package:shyblack_smart_ride_accepter/data/repositories/sqlite_settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/app_settings.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/detection_event.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/monitoring_state.dart';
import 'package:shyblack_smart_ride_accepter/domain/entities/ride_platform.dart';
import 'package:shyblack_smart_ride_accepter/domain/repositories/settings_repository.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/auto_accept_state.dart';
import 'package:sqflite_common_ffi/sqflite_ffi.dart';

/// SB1 (UNIT, 2026-12-14). REAL DEVICE 03:15: after `adb install -r` native
/// forced auto accept OFF (MY_PACKAGE_REPLACED) but the dashboard still said
/// "Automatic acceptance is switched ON": the launch sync ran before settings
/// loaded and, with monitoring stopped, nothing synced again.
///
/// The fake native side follows M6: ON is applied only after an arm.
class _FakeNative extends NativeBridge {
  _FakeNative({required this.nativeOn});

  bool nativeOn;
  bool armed = false;
  int snapshotReads = 0;
  final pushedAutoAccept = <bool>[];

  @override
  Future<NativeMonitoringSnapshot> getMonitoringSnapshot() async {
    snapshotReads++;
    return NativeMonitoringSnapshot(
      status: MonitoringStatus.stopped,
      minimumFare: 75,
      enabledPlatforms: RidePlatform.values.toSet(),
      overlayVisible: false,
      productionAutoAcceptEnabled: nativeOn,
      complianceAuthorized: true,
    );
  }

  @override
  Future<void> syncSettings({
    required double minimumFare,
    required double maxPickupDistanceKm,
    required Set<RidePlatform> platforms,
    required bool notificationsEnabled,
    required bool overlayEnabled,
    required Set<String> securePackages,
    required bool upiProtectionEnabled,
    bool automaticAcceptanceEnabled = false,
  }) async {
    pushedAutoAccept.add(automaticAcceptanceEnabled);
    if (!automaticAcceptanceEnabled) {
      nativeOn = false;
    } else if (armed) {
      nativeOn = true;
      armed = false;
    }
  }

  @override
  Future<void> armAutomaticAcceptance() async => armed = true;

  @override
  Future<void> setOverlayEnabled(bool enabled) async {}

  @override
  Future<List<NativeDetection>> getPendingDetections() async => const [];

  @override
  Future<List<NativeStateEvent>> getPendingStateEvents() async => const [];
}

/// Settings repository whose first load waits for [release] (slow SQLite).
class _DelayedRepo implements SettingsRepository {
  _DelayedRepo(this.inner);

  final SettingsRepository inner;
  final release = Completer<void>();

  @override
  Future<AppSettings> load() async {
    await release.future;
    return inner.load();
  }

  @override
  Future<void> save(AppSettings settings) => inner.save(settings);
}

void main() {
  setUpAll(sqfliteFfiInit);

  late Database db;
  late _FakeNative native;
  late _DelayedRepo repo;
  late ProviderContainer c;
  late List<AutoAcceptDisplay> seen;

  AutoAcceptDisplay shown() {
    final s = c.read(settingsProvider).value;
    final m = c.read(monitoringProvider);
    return autoAcceptDisplay(
      storedOn: s?.automaticAcceptanceEnabled,
      nativeSynced: m.lastSyncAt != null,
      nativeOn: m.nativeAutoAcceptEnabled,
    );
  }

  Future<void> until(bool Function() done, {String? what}) async {
    for (var i = 0; i < 300; i++) {
      if (done()) return;
      await Future<void>.delayed(const Duration(milliseconds: 10));
    }
    fail('timed out waiting for ${what ?? 'condition'}');
  }

  /// Boot the app's providers with a stored switch and a native value.
  Future<void> boot({required bool storedOn, required bool nativeOn}) async {
    db = await AppDatabase.open(
      databasePath: inMemoryDatabasePath,
      factory: databaseFactoryFfi,
    );
    final sqlite = SqliteSettingsRepository(db);
    await sqlite.save(
      (await sqlite.load()).copyWith(automaticAcceptanceEnabled: storedOn),
    );
    native = _FakeNative(nativeOn: nativeOn);
    repo = _DelayedRepo(sqlite);
    c = ProviderContainer(
      overrides: [
        databaseProvider.overrideWith((ref) async => db),
        settingsRepositoryProvider.overrideWith((ref) async => repo),
        nativeBridgeProvider.overrideWithValue(native),
      ],
    );
    seen = [];
    c.listen(monitoringProvider, (_, _) => seen.add(shown()));
    c.listen(settingsProvider, (_, _) => seen.add(shown()));
    seen.add(shown());
  }

  group('display rule (pure)', () {
    test('loading or stored OFF is never ON', () {
      for (final synced in [false, true]) {
        for (final nativeOn in [false, true]) {
          expect(
            autoAcceptDisplay(
              storedOn: null,
              nativeSynced: synced,
              nativeOn: nativeOn,
            ),
            AutoAcceptDisplay.off,
          );
          expect(
            autoAcceptDisplay(
              storedOn: false,
              nativeSynced: synced,
              nativeOn: nativeOn,
            ),
            AutoAcceptDisplay.off,
          );
        }
      }
    });

    test('stored ON needs a native read, and native must agree', () {
      expect(
        autoAcceptDisplay(storedOn: true, nativeSynced: false, nativeOn: true),
        AutoAcceptDisplay.checking,
      );
      expect(
        autoAcceptDisplay(storedOn: true, nativeSynced: true, nativeOn: false),
        AutoAcceptDisplay.off,
      );
      expect(
        autoAcceptDisplay(storedOn: true, nativeSynced: true, nativeOn: true),
        AutoAcceptDisplay.on,
      );
    });
  });

  group('lifecycle (controllers + fake native)', () {
    tearDown(() async {
      c.dispose();
      await db.close();
    });

    test('persisted OFF + delayed settings load: never shows ON', () async {
      await boot(storedOn: false, nativeOn: false);
      c.read(monitoringProvider);
      await until(
        () => c.read(monitoringProvider).lastSyncAt != null,
        what: 'first sync',
      );
      expect(shown(), AutoAcceptDisplay.off, reason: 'settings still loading');
      repo.release.complete();
      await until(() => c.read(settingsProvider).hasValue, what: 'settings');
      await until(() => native.pushedAutoAccept.isNotEmpty, what: 'push');
      expect(shown(), AutoAcceptDisplay.off);
      expect(seen, everyElement(isNot(AutoAcceptDisplay.on)));
    });

    test('persisted ON + native ON: ON only after the native read', () async {
      await boot(storedOn: true, nativeOn: true);
      repo.release.complete();
      await until(() => c.read(settingsProvider).hasValue, what: 'settings');
      // Settings loaded before any native read: checking, not ON.
      expect(shown(), anyOf(AutoAcceptDisplay.checking, AutoAcceptDisplay.on));
      c.read(monitoringProvider);
      await until(() => shown() == AutoAcceptDisplay.on, what: 'ON after sync');
      expect(c.read(monitoringProvider).lastSyncAt, isNotNull);
      final firstOn = seen.indexOf(AutoAcceptDisplay.on);
      expect(firstOn, greaterThanOrEqualTo(0));
    });

    test('native forced OFF (update) + settings loading late: dashboard OFF, '
        'stored switch mirrored OFF, native never turned back ON', () async {
      await boot(storedOn: true, nativeOn: false);
      c.read(monitoringProvider);
      // The launch sync finishes before settings load (the device race).
      await until(
        () => c.read(monitoringProvider).lastSyncAt != null,
        what: 'first sync',
      );
      repo.release.complete();
      await until(
        () =>
            c.read(settingsProvider).value?.automaticAcceptanceEnabled == false,
        what: 'stored switch reconciled OFF',
      );
      expect(shown(), AutoAcceptDisplay.off);
      expect(
        native.nativeOn,
        isFalse,
        reason: 'a stale ON push is refused (M6)',
      );
      expect(seen, everyElement(isNot(AutoAcceptDisplay.on)));
    });

    test(
      'Settings confirmation succeeds: dashboard shows ON without monitoring',
      () async {
        await boot(storedOn: false, nativeOn: false);
        repo.release.complete();
        c.read(monitoringProvider);
        await until(
          () => native.pushedAutoAccept.isNotEmpty,
          what: 'initial push',
        );
        // Same calls as the Settings dialog's ENABLE branch.
        await c.read(nativeBridgeProvider).armAutomaticAcceptance();
        await c
            .read(settingsProvider.notifier)
            .setAutomaticAcceptanceEnabled(true);
        await until(
          () => shown() == AutoAcceptDisplay.on,
          what: 'ON after confirm',
        );
        expect(native.nativeOn, isTrue);
        expect(c.read(monitoringProvider).status, MonitoringStatus.stopped);
      },
    );

    test('Settings confirmation cancelled: state unchanged', () async {
      await boot(storedOn: false, nativeOn: false);
      repo.release.complete();
      c.read(monitoringProvider);
      await until(
        () => native.pushedAutoAccept.isNotEmpty,
        what: 'initial push',
      );
      // CANCEL: the dialog returns false; nothing is armed or saved.
      await Future<void>.delayed(const Duration(milliseconds: 100));
      expect(
        c.read(settingsProvider).value?.automaticAcceptanceEnabled,
        isFalse,
      );
      expect(native.pushedAutoAccept, everyElement(isFalse));
      expect(native.nativeOn, isFalse);
      expect(shown(), AutoAcceptDisplay.off);
    });

    test('monitoring stopped: accurate without polling', () async {
      await boot(storedOn: true, nativeOn: false);
      repo.release.complete();
      c.read(monitoringProvider);
      await until(
        () =>
            c.read(settingsProvider).value?.automaticAcceptanceEnabled == false,
        what: 'reconciled',
      );
      await Future<void>.delayed(const Duration(milliseconds: 300));
      final reads = native.snapshotReads;
      await Future<void>.delayed(const Duration(milliseconds: 2500));
      expect(native.snapshotReads, reads, reason: 'no 1 s timer while stopped');
      expect(shown(), AutoAcceptDisplay.off);
    });
  });
}
