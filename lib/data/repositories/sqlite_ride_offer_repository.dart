import 'package:sqflite/sqflite.dart';

import '../../domain/entities/outcome_evidence.dart';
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

  /// Mirrors native `OfferDedupePolicy.PICKUP_TOLERANCE_KM`.
  static const double pickupToleranceKm = 0.3;

  /// Unknown pickup on either side never splits an offer.
  static bool pickupCompatible(double? a, double? b) {
    if (a == null || b == null) return true;
    return (a - b).abs() <= pickupToleranceKm + 1e-9;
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
        final sameKey = await txn.query(
          'offers',
          columns: ['id', 'pickup_distance_km'],
          where: "dedupe_key = ? AND detected_at >= ? AND validity = 'genuine'",
          whereArgs: [offer.dedupeKey, since],
        );
        // D1 (2026-12-12): same rule as native OfferDedupePolicy. The key
        // holds platform, fare and action label; two offers with the same
        // fare but clearly different pickups are different offers.
        final pickup = offer.evidence.pickupDistanceKm;
        final duplicate = sameKey.any(
          (row) => pickupCompatible(
            pickup,
            (row['pickup_distance_km'] as num?)?.toDouble(),
          ),
        );
        if (duplicate) return false;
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
    await _db.transaction((txn) async {
      final rows = await txn.query(
        'offers',
        columns: ['acceptance_state', 'eligibility'],
        where: 'id = ?',
        whereArgs: [id],
        limit: 1,
      );
      if (rows.isEmpty) return;
      final current = AcceptanceStateX.fromStorage(
        rows.first['acceptance_state'] as String?,
        eligible: rows.first['eligibility'] == 'eligible',
      );
      // S1: a driver report records what the driver said; it must not
      // overwrite what native code already recorded (a verified acceptance,
      // a delivered tap, a blocked or failed dispatch). Those rows keep their
      // native state and method; the report is stored beside them.
      final nativeOwned = preservesNativeState(current);
      await txn.update(
        'offers',
        {
          'driver_confirmation': confirmation.name,
          'acceptance_result': acceptanceResult.name,
          if (!nativeOwned) ...{
            'acceptance_state': state.storageValue,
            'acceptance_method': 'driver-reported',
            'confirmation_at': DateTime.now().millisecondsSinceEpoch,
            if (state == AcceptanceState.dismissed)
              'failure_reason': 'Driver reported the offer was not accepted',
          },
        },
        where: 'id = ?',
        whereArgs: [id],
      );
    });
  }

  /// Native lifecycle states past "pending" are owned by native evidence.
  static bool preservesNativeState(AcceptanceState current) {
    final rank = current.lifecycleRank;
    return rank != null &&
        rank > AcceptanceState.acceptancePending.lifecycleRank!;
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
      await _deleteHistoryBefore(txn, deleteBefore.millisecondsSinceEpoch);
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
    OutcomeEvidence? detail,
    int? eventAt,
  }) async {
    return _db.transaction((txn) async {
      final rows = await txn.query(
        'offers',
        columns: ['acceptance_state', 'eligibility', ..._mergeColumns],
        where: 'id = ?',
        whereArgs: [id],
        limit: 1,
      );
      if (rows.isEmpty) return NativeStateApplyResult.missing;
      final current = AcceptanceStateX.fromStorage(
        rows.first['acceptance_state'] as String?,
        eligible: rows.first['eligibility'] == 'eligible',
      );
      if (!current.canAdvanceTo(state)) {
        final merge = lateDetailColumns(
          current: current,
          event: state,
          detail: detail,
          row: rows.first,
          eventAt: eventAt ?? DateTime.now().millisecondsSinceEpoch,
        );
        if (merge.isEmpty) return NativeStateApplyResult.ignored;
        await txn.update('offers', merge, where: 'id = ?', whereArgs: [id]);
        return NativeStateApplyResult.detailMerged;
      }
      final now = DateTime.now().millisecondsSinceEpoch;
      await txn.update(
        'offers',
        {
          'acceptance_state': state.storageValue,
          if (state == AcceptanceState.actionAttempted ||
              state == AcceptanceState.actionExecuted)
            'acceptance_attempted_at': now,
          if (state == AcceptanceState.acceptedConfirmed ||
              state == AcceptanceState.driverAcceptedConfirmed)
            'confirmation_at': now,
          if (state == AcceptanceState.acceptedConfirmed)
            'acceptance_method': 'native-verified',
          if (state == AcceptanceState.driverAcceptedConfirmed)
            'acceptance_method': 'driver-verified',
          // Phase 2: only reported fields are written, so a later
          // verification event does not erase the earlier action method.
          if (detail != null)
            for (final entry in detail.toColumns().entries)
              if (entry.value != null && _eventColumns.contains(entry.key))
                entry.key: entry.value,
          if (state == AcceptanceState.acceptanceFailed &&
              detail?.outcomeReason != null)
            'failure_reason': detail!.outcomeReason,
        },
        where: 'id = ?',
        whereArgs: [id],
      );
      // v9 history: every applied native transition, and every action
      // attempt/result, is appended (never updated in place).
      await txn.insert('acceptance_events', {
        'offer_id': id,
        'from_state': current.storageValue,
        'to_state': state.storageValue,
        'reason': detail?.outcomeReason,
        'source': 'native',
        'at': now,
      });
      if (state == AcceptanceState.actionAttempted ||
          state == AcceptanceState.actionExecuted ||
          state == AcceptanceState.actionBlocked ||
          state == AcceptanceState.driverAcceptedConfirmed) {
        await txn.insert('action_attempts', {
          'offer_id': id,
          // Accessibility is the only provider that can ever dispatch; a
          // driver-accepted offer was tapped by the driver's own finger.
          'provider': switch (state) {
            AcceptanceState.actionBlocked => 'none',
            AcceptanceState.driverAcceptedConfirmed => 'driver',
            _ => 'accessibility',
          },
          'method': detail?.actionMethod,
          'result': state.storageValue,
          'reason': detail?.outcomeReason,
          'at': now,
        });
      }
      return NativeStateApplyResult.applied;
    });
  }

  static const _mergeColumns = [
    'action_method',
    'outcome_stage',
    'outcome_reason',
    'verification_source',
    'verification_result',
    'verification_evidence',
    'acceptance_attempted_at',
    'failure_reason',
    'acceptance_method',
  ];

  /// Fix 1 (2026-12-14): the columns a refused event may still fill.
  ///
  /// A native event is refused when the row already holds that state or a
  /// later one, which happens when the offer reached Flutter after the native
  /// state had changed. Its detail (tap method, tap time, stage, reason,
  /// verification) used to be dropped, so History showed "No automatic tap"
  /// and no reason. Rules:
  ///  - the row's state never changes here;
  ///  - an earlier step (lower rank) only fills columns that are still NULL;
  ///  - the step that produced the row's state (same rank) records its own
  ///    stage, reason and verification, like a normal transition would;
  ///  - an event that is *ahead* of the row (an invalid jump), any event for
  ///    a row outside the native lifecycle (e.g. dismissed) and plain replays
  ///    with nothing new change nothing.
  /// Only values that differ from the row are returned, so replays are
  /// idempotent.
  static Map<String, Object?> lateDetailColumns({
    required AcceptanceState current,
    required AcceptanceState event,
    required OutcomeEvidence? detail,
    required Map<String, Object?> row,
    required int eventAt,
  }) {
    final currentRank = current.lifecycleRank;
    final eventRank = event.lifecycleRank;
    if (currentRank == null || eventRank == null || eventRank > currentRank) {
      return const {};
    }
    // Same rank but a different state (e.g. blocked vs executed) is not the
    // step that produced the row: it may only fill gaps.
    final sameStep = event == current;
    final candidate = <String, Object?>{};
    if (detail != null) {
      for (final entry in detail.toColumns().entries) {
        if (entry.value != null && _eventColumns.contains(entry.key)) {
          candidate[entry.key] = entry.value;
        }
      }
    }
    if (event == AcceptanceState.actionAttempted ||
        event == AcceptanceState.actionExecuted) {
      candidate['acceptance_attempted_at'] = eventAt;
    }
    if (sameStep &&
        event == AcceptanceState.acceptanceFailed &&
        detail?.outcomeReason != null) {
      candidate['failure_reason'] = detail!.outcomeReason;
    }
    if (sameStep && event == AcceptanceState.acceptedConfirmed) {
      candidate['acceptance_method'] = 'native-verified';
    }
    final result = <String, Object?>{};
    for (final entry in candidate.entries) {
      final existing = row[entry.key];
      // The tap method and the first tap time are never replaced.
      final fillOnly =
          !sameStep ||
          entry.key == 'action_method' ||
          entry.key == 'acceptance_attempted_at' ||
          entry.key == 'acceptance_method';
      if (fillOnly && existing != null) continue;
      if (existing == entry.value) continue;
      result[entry.key] = entry.value;
    }
    return result;
  }

  static const _eventColumns = {
    'action_method',
    'outcome_stage',
    'outcome_reason',
    'verification_source',
    'verification_result',
    'verification_evidence',
  };

  @override
  Future<void> clear() async {
    await _db.transaction((txn) async {
      await txn.delete('offers');
      // Clearing history clears every ride-related record (schema v9).
      for (final table in _historyTables.keys) {
        await txn.delete(table);
      }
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
      await _deleteHistoryBefore(txn, cutoffMillis);
      if (await _hasLegacyBackup(txn)) {
        await txn.delete(
          'offers_backup_v3',
          where: 'detected_at < ?',
          whereArgs: [cutoffMillis],
        );
      }
    });
  }

  /// v9 ride-related history tables and their time column. They follow the
  /// same on-device retention and clearing as `offers`.
  static const Map<String, String> _historyTables = {
    'acceptance_events': 'at',
    'action_attempts': 'at',
    'action_provider_diagnostics': 'checked_at',
  };

  static Future<void> _deleteHistoryBefore(
    DatabaseExecutor txn,
    int cutoffMillis,
  ) async {
    for (final entry in _historyTables.entries) {
      await txn.delete(
        entry.key,
        where: '${entry.value} < ?',
        whereArgs: [cutoffMillis],
      );
    }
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
