import 'package:sqflite/sqflite.dart';

import '../../domain/entities/ride_offer.dart';
import '../../domain/entities/ride_platform.dart';
import '../../domain/repositories/ride_offer_repository.dart';

class SqliteRideOfferRepository implements RideOfferRepository {
  SqliteRideOfferRepository(this._db);

  final Database _db;

  @override
  Future<void> insert(RideOffer offer) async {
    await _db.insert(
      'offers',
      offer.toMap(),
      conflictAlgorithm: ConflictAlgorithm.ignore,
    );
  }

  @override
  Future<bool> insertIfNew(
    RideOffer offer, {
    // M7: native dedupe already suppresses a card while it stays visible;
    // this window only absorbs redelivery, so a legitimate identical offer
    // shown again later is kept.
    Duration window = const Duration(seconds: 30),
  }) async {
    return _db.transaction((txn) async {
      final since = offer.detectedAt.subtract(window).millisecondsSinceEpoch;
      if (offer.dedupeKey.isNotEmpty) {
        final duplicate = await txn.query(
          'offers',
          columns: ['id'],
          where: "dedupe_key = ? AND detected_at >= ? AND validity = 'genuine'",
          whereArgs: [offer.dedupeKey, since],
          limit: 1,
        );
        if (duplicate.isNotEmpty) return false;
      } else if (offer.fingerprint.isNotEmpty) {
        final duplicate = await txn.query(
          'offers',
          columns: ['id'],
          where:
              "fingerprint = ? AND detected_at >= ? AND validity = 'genuine'",
          whereArgs: [offer.fingerprint, since],
          limit: 1,
        );
        if (duplicate.isNotEmpty) return false;
      }

      final rowId = await txn.insert(
        'offers',
        offer.toMap(),
        conflictAlgorithm: ConflictAlgorithm.ignore,
      );
      return rowId > 0;
    });
  }

  @override
  Future<List<RideOffer>> query({
    RidePlatform? platform,
    DateTime? from,
    DateTime? to,
    int limit = 300,
    bool includeLegacy = false,
  }) async {
    final where = <String>[];
    final args = <Object?>[];
    if (!includeLegacy) {
      where.add('validity = ?');
      args.add('genuine');
    }
    if (platform != null) {
      where.add('platform = ?');
      args.add(platform.name);
    }
    if (from != null) {
      where.add('detected_at >= ?');
      args.add(from.millisecondsSinceEpoch);
    }
    if (to != null) {
      where.add('detected_at <= ?');
      args.add(to.millisecondsSinceEpoch);
    }
    final rows = await _db.query(
      'offers',
      where: where.isEmpty ? null : where.join(' AND '),
      whereArgs: args.isEmpty ? null : args,
      orderBy: 'detected_at DESC',
      limit: limit,
    );
    return rows.map(RideOffer.fromMap).toList();
  }

  @override
  Future<bool> existsRecent({
    required String fingerprint,
    required String platform,
    double? fare,
    required DateTime since,
  }) async {
    final sinceMillis = since.millisecondsSinceEpoch;
    final String where;
    final List<Object?> args;
    if (fingerprint.isNotEmpty) {
      where = "fingerprint = ? AND detected_at >= ? AND validity = 'genuine'";
      args = [fingerprint, sinceMillis];
    } else if (fare != null) {
      where =
          'platform = ? AND fare IS NOT NULL AND ABS(fare - ?) < 0.01 '
          "AND detected_at >= ? AND validity = 'genuine'";
      args = [platform, fare, sinceMillis];
    } else {
      return false;
    }

    final rows = await _db.query(
      'offers',
      columns: ['id'],
      where: where,
      whereArgs: args,
      limit: 1,
    );
    return rows.isNotEmpty;
  }

  @override
  Future<void> updateDriverConfirmation({
    required String id,
    required DriverConfirmation confirmation,
    required AcceptanceResult acceptanceResult,
    AcceptanceState? acceptanceState,
  }) async {
    // A driver-reported confirmation is not proof that Uber accepted the
    // order, so it is recorded as unverified rather than as ACCEPTED.
    // Never allow a caller to elevate a local driver report to a verified
    // platform acceptance. Only evidence produced by the native platform
    // verification path may write acceptedConfirmed.
    final state = confirmation == DriverConfirmation.confirmed
        ? AcceptanceState.acceptanceUnverified
        : (acceptanceState ?? AcceptanceState.dismissed);
    await _db.update(
      'offers',
      {
        'driver_confirmation': confirmation.name,
        'acceptance_result': acceptanceResult.name,
        'acceptance_state': state.storageValue,
        'acceptance_method': 'driver-reported',
        'confirmation_at': DateTime.now().millisecondsSinceEpoch,
        if (state == AcceptanceState.dismissed)
          'failure_reason': 'Driver reported the offer was not accepted',
      },
      where: 'id = ?',
      whereArgs: [id],
    );
  }

  @override
  Future<int> applyRetention({
    required DateTime deleteBefore,
    required DateTime redactBefore,
  }) async {
    return _db.transaction((txn) async {
      final deleted = await txn.delete(
        'offers',
        where: 'detected_at < ?',
        whereArgs: [deleteBefore.millisecondsSinceEpoch],
      );
      await txn.update(
        'offers',
        {'pickup_address': null, 'drop_address': null, 'dedupe_key': ''},
        where:
            'detected_at < ? AND (pickup_address IS NOT NULL OR '
            "drop_address IS NOT NULL OR dedupe_key != '')",
        whereArgs: [redactBefore.millisecondsSinceEpoch],
      );
      if (await _hasLegacyBackup(txn)) {
        await txn.delete(
          'offers_backup_v3',
          where: 'detected_at < ?',
          whereArgs: [deleteBefore.millisecondsSinceEpoch],
        );
      }
      return deleted;
    });
  }

  @override
  Future<NativeStateApplyResult> applyNativeState({
    required String id,
    required AcceptanceState state,
  }) async {
    return _db.transaction((txn) async {
      final rows = await txn.query(
        'offers',
        columns: ['acceptance_state', 'eligibility'],
        where: 'id = ?',
        whereArgs: [id],
        limit: 1,
      );
      if (rows.isEmpty) return NativeStateApplyResult.missing;
      final current = AcceptanceStateX.fromStorage(
        rows.first['acceptance_state'] as String?,
        eligible: rows.first['eligibility'] == 'eligible',
      );
      if (!current.canAdvanceTo(state)) return NativeStateApplyResult.ignored;
      final now = DateTime.now().millisecondsSinceEpoch;
      await txn.update(
        'offers',
        {
          'acceptance_state': state.storageValue,
          if (state == AcceptanceState.actionAttempted ||
              state == AcceptanceState.actionExecuted)
            'acceptance_attempted_at': now,
          if (state == AcceptanceState.acceptedConfirmed)
            'confirmation_at': now,
          if (state == AcceptanceState.acceptedConfirmed)
            'acceptance_method': 'native-verified',
        },
        where: 'id = ?',
        whereArgs: [id],
      );
      return NativeStateApplyResult.applied;
    });
  }

  @override
  Future<void> clear() async {
    await _db.transaction((txn) async {
      await txn.delete('offers');
      if (await _hasLegacyBackup(txn)) {
        await txn.delete('offers_backup_v3');
      }
    });
  }

  @override
  Future<void> deleteOlderThan(DateTime cutoff) async {
    final cutoffMillis = cutoff.millisecondsSinceEpoch;
    await _db.transaction((txn) async {
      await txn.delete(
        'offers',
        where: 'detected_at < ?',
        whereArgs: [cutoffMillis],
      );
      if (await _hasLegacyBackup(txn)) {
        await txn.delete(
          'offers_backup_v3',
          where: 'detected_at < ?',
          whereArgs: [cutoffMillis],
        );
      }
    });
  }

  Future<bool> _hasLegacyBackup(DatabaseExecutor executor) async {
    final rows = await executor.query(
      'sqlite_master',
      columns: const ['name'],
      where: 'type = ? AND name = ?',
      whereArgs: const ['table', 'offers_backup_v3'],
      limit: 1,
    );
    return rows.isNotEmpty;
  }
}
