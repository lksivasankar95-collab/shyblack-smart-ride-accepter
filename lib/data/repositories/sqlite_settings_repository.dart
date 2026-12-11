import 'package:sqflite/sqflite.dart';

import '../../domain/entities/app_settings.dart';
import '../../domain/entities/ride_platform.dart';
import '../../domain/repositories/settings_repository.dart';
import '../../core/compliance.dart';

class SqliteSettingsRepository implements SettingsRepository {
  SqliteSettingsRepository(this._db);

  final Database _db;

  @override
  Future<AppSettings> load() async {
    final rows = await _db.query('settings');
    final values = <String, String>{
      for (final row in rows) row['key'] as String: row['value'] as String,
    };

    final storedPaise = int.tryParse(values['minimum_fare_paise'] ?? '');
    final minimumFare = storedPaise != null && storedPaise > 0
        ? storedPaise / 100
        : double.tryParse(values['minimum_fare'] ?? '') ??
              AppSettings.defaultMinimumFare;
    final platforms = values.containsKey('enabled_platforms')
        ? PlatformRegistry.fromCsv(values['enabled_platforms'])
        : const {RidePlatform.rapido, RidePlatform.uber, RidePlatform.ola};
    final securePackages = values.containsKey('secure_packages')
        ? AppSettings.normalizeSecurePackages(
            (values['secure_packages'] ?? '').split(','),
          )
        : AppSettings.defaultSecurePackages;
    final storedPickupKm = double.tryParse(
      values['max_pickup_distance_km'] ?? '',
    );
    final maxPickupDistanceKm =
        storedPickupKm != null &&
            AppSettings.isValidPickupDistance(storedPickupKm)
        ? storedPickupKm
        : AppSettings.defaultMaxPickupDistanceKm;

    return AppSettings(
      minimumFare: minimumFare > 0
          ? minimumFare
          : AppSettings.defaultMinimumFare,
      maxPickupDistanceKm: maxPickupDistanceKm,
      enabledPlatforms: platforms,
      notificationsEnabled: values['notifications_enabled'] != 'false',
      overlayEnabled: values['overlay_enabled'] != 'false',
      securePackages: securePackages,
      upiProtectionEnabled: values['upi_protection_enabled'] != 'false',
      // Compliance: a stored 'true' from an older build is never honoured.
      automaticAcceptanceEnabled:
          kPlatformAcceptanceAuthorized &&
          values['automatic_acceptance_enabled'] == 'true',
    );
  }

  @override
  Future<void> save(AppSettings settings) async {
    await _db.transaction((txn) async {
      final batch = txn.batch();
      void put(String key, String value) {
        batch.insert('settings', {
          'key': key,
          'value': value,
        }, conflictAlgorithm: ConflictAlgorithm.replace);
      }

      put('minimum_fare', settings.minimumFare.toStringAsFixed(2));
      put('minimum_fare_paise', settings.minimumFarePaise.toString());
      put('max_pickup_distance_km', settings.maxPickupDistanceKm.toString());
      put('enabled_platforms', settings.enabledPlatforms.csv);
      put('notifications_enabled', settings.notificationsEnabled.toString());
      put('overlay_enabled', settings.overlayEnabled.toString());
      put(
        'secure_packages',
        (settings.securePackages.toList()..sort()).join(','),
      );
      put('upi_protection_enabled', settings.upiProtectionEnabled.toString());
      put(
        'automatic_acceptance_enabled',
        (kPlatformAcceptanceAuthorized && settings.automaticAcceptanceEnabled)
            .toString(),
      );
      await batch.commit(noResult: true);
    });
  }
}
