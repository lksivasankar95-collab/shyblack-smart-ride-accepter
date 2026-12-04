import 'dart:async';

import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:sqflite/sqflite.dart';

import '../core/database/app_database.dart';
import '../core/services/native_bridge.dart';
import '../core/services/ocr_service.dart';
import '../data/repositories/sqlite_ride_offer_repository.dart';
import '../data/repositories/sqlite_settings_repository.dart';
import '../domain/repositories/ride_offer_repository.dart';
import '../domain/repositories/settings_repository.dart';

final databaseProvider = FutureProvider<Database>((ref) {
  return AppDatabase.open();
});

final settingsRepositoryProvider = FutureProvider<SettingsRepository>((
  ref,
) async {
  final database = await ref.watch(databaseProvider.future);
  return SqliteSettingsRepository(database);
});

final offersRepositoryProvider = FutureProvider<RideOfferRepository>((
  ref,
) async {
  final database = await ref.watch(databaseProvider.future);
  return SqliteRideOfferRepository(database);
});

final nativeBridgeProvider = Provider<NativeBridge>((ref) => NativeBridge());

final ocrServiceProvider = Provider<OcrService>((ref) {
  final service = OcrService();
  ref.onDispose(() => unawaited(service.dispose()));
  return service;
});
