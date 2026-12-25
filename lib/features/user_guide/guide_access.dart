import 'package:flutter/foundation.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:sqflite/sqflite.dart';

import '../../core/dependencies.dart';
import '../auth/auth_providers.dart';
import '../subscription/subscription_controller.dart';

/// Remembers on this phone which account paid the Implementation charges, so a
/// driver who paid can still open the guide without internet. The server's
/// answer always wins when there is one.
class GuideAccessStore {
  GuideAccessStore(this._ref);
  final Ref _ref;
  static const _key = 'user_guide_paid_uid';

  Future<void> remember(String uid, {required bool paid}) async {
    try {
      final db = await _ref.read(databaseProvider.future);
      if (paid) {
        await db.insert('settings', {
          'key': _key,
          'value': uid,
        }, conflictAlgorithm: ConflictAlgorithm.replace);
      } else {
        await db.delete('settings', where: 'key = ?', whereArgs: [_key]);
      }
      _ref.invalidate(guidePaidUidProvider);
    } catch (e) {
      debugPrint('ShyBlackGuide: could not remember (${e.runtimeType})');
    }
  }
}

final guideAccessStoreProvider = Provider<GuideAccessStore>(
  GuideAccessStore.new,
);

final guidePaidUidProvider = FutureProvider<String?>((ref) async {
  final db = await ref.watch(databaseProvider.future);
  final rows = await db.query(
    'settings',
    where: 'key = ?',
    whereArgs: [GuideAccessStore._key],
  );
  return rows.isEmpty ? null : rows.first['value'] as String?;
}, retry: (_, _) => null);

/// Owner rule 2026-12-24: the User guide shows only to drivers who paid the
/// Implementation charges. While the server does not offer that payment yet,
/// nobody could pay, so the guide stays visible.
final guideVisibleProvider = Provider<bool>((ref) {
  final status = ref.watch(subscriptionStatusProvider).value;
  if (status != null && !status.sessionRevoked) {
    return !status.implementationAvailable || status.implementationPaid;
  }
  final uid = ref.watch(authStateProvider).value?.uid;
  return uid != null && ref.watch(guidePaidUidProvider).value == uid;
});
