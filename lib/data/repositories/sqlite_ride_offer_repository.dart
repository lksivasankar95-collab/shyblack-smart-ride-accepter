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
  Future<List<RideOffer>> query({
    RidePlatform? platform,
    DateTime? from,
    DateTime? to,
    int limit = 300,
  }) async {
    final where = <String>[];
    final args = <Object?>[];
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
      where = 'fingerprint = ? AND detected_at >= ?';
      args = [fingerprint, sinceMillis];
    } else if (fare != null) {
      where =
          'platform = ? AND fare IS NOT NULL AND ABS(fare - ?) < 0.01 '
          'AND detected_at >= ?';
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
    final state =
        acceptanceState ??
        (confirmation == DriverConfirmation.confirmed
            ? AcceptanceState.acceptedConfirmed
            : AcceptanceState.acceptanceFailed);
    await _db.update(
      'offers',
      {
        'driver_confirmation': confirmation.name,
        'acceptance_result': acceptanceResult.name,
        'acceptance_state': state.storageValue,
        'acceptance_method': 'driver-confirmation',
        'confirmation_at': DateTime.now().millisecondsSinceEpoch,
        if (state == AcceptanceState.acceptanceFailed)
          'failure_reason': 'Driver reported the offer was not accepted',
      },
      where: 'id = ?',
      whereArgs: [id],
    );
  }

  @override
  Future<void> clear() async {
    await _db.delete('offers');
  }

  @override
  Future<void> deleteOlderThan(DateTime cutoff) async {
    await _db.delete(
      'offers',
      where: 'detected_at < ?',
      whereArgs: [cutoff.millisecondsSinceEpoch],
    );
  }
}
