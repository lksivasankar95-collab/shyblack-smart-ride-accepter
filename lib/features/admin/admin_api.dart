import 'package:cloud_functions/cloud_functions.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../subscription/subscription_api.dart' show refreshIdToken;
import '../subscription/subscription_models.dart';

/// One row of the admin user list (from the server; no payment details).
class AdminUserRow {
  const AdminUserRow({
    required this.uid,
    required this.email,
    required this.role,
    required this.paymentMode,
    required this.status,
    required this.roleUpdatedAt,
    required this.roleUpdatedBy,
  });

  factory AdminUserRow.fromMap(Map<String, Object?> m) => AdminUserRow(
    uid: '${m['uid'] ?? ''}',
    email: m['email'] as String?,
    role: '${m['role'] ?? 'conflict'}',
    paymentMode: m['paymentMode'] as String?,
    status: '${m['status'] ?? 'active'}',
    roleUpdatedAt: (m['roleUpdatedAt'] as num?)?.toInt(),
    roleUpdatedBy: m['roleUpdatedBy'] as String?,
  );

  final String uid;
  final String? email;

  /// normal_user, admin_user, or conflict (role and claim disagree).
  final String role;
  final String? paymentMode;
  final String status;
  final int? roleUpdatedAt;
  final String? roleUpdatedBy;

  bool get isAdmin => role == 'admin_user';
}

class RoleAuditEntry {
  const RoleAuditEntry({
    required this.at,
    required this.by,
    required this.target,
    required this.from,
    required this.to,
  });

  factory RoleAuditEntry.fromMap(Map<String, Object?> m) => RoleAuditEntry(
    at: (m['at'] as num?)?.toInt() ?? 0,
    by: '${m['by'] ?? ''}',
    target: '${m['target'] ?? ''}',
    from: '${m['from'] ?? ''}',
    to: '${m['to'] ?? ''}',
  );

  final int at;
  final String by;
  final String target;
  final String from;
  final String to;
}

/// Admin-only backend calls. The server verifies the caller's role and claim
/// on every call; this client only displays results.
abstract class AdminApi {
  Future<List<AdminUserRow>> listUsers({String query = ''});
  Future<AdminUserRow?> setRole(String uid, String role);
  Future<List<RoleAuditEntry>> roleHistory({String? uid});
}

class FirebaseAdminApi implements AdminApi {
  FirebaseAdminApi({FirebaseFunctions? functions})
    : _functions =
          functions ?? FirebaseFunctions.instanceFor(region: 'asia-south1');

  final FirebaseFunctions _functions;

  Future<Map<String, Object?>> _call(
    String name,
    Map<String, Object?> data, {
    bool retried = false,
  }) async {
    try {
      final r = await _functions.httpsCallable(name).call<Object?>(data);
      return asStringMap(r.data);
    } on FirebaseFunctionsException catch (e) {
      final m = e.message;
      final code = m != null && RegExp(r'^[a-z_]+$').hasMatch(m) ? m : e.code;
      if (code == 'role_conflict' && !retried) {
        await refreshIdToken();
        return _call(name, data, retried: true);
      }
      throw SubscriptionFailure(code, subscriptionErrorMessage(code));
    }
  }

  @override
  Future<List<AdminUserRow>> listUsers({String query = ''}) async {
    final r = await _call('adminListUsers', {'query': query});
    final list = r['users'] is List ? r['users'] as List : const [];
    return [for (final u in list) AdminUserRow.fromMap(asStringMap(u))];
  }

  @override
  Future<AdminUserRow?> setRole(String uid, String role) async {
    await _call('adminSetRole', {'uid': uid, 'role': role});
    final found = await listUsers(query: uid);
    return found.isEmpty ? null : found.first;
  }

  @override
  Future<List<RoleAuditEntry>> roleHistory({String? uid}) async {
    final r = await _call('adminRoleHistory', {'uid': ?uid});
    final list = r['entries'] is List ? r['entries'] as List : const [];
    return [for (final e in list) RoleAuditEntry.fromMap(asStringMap(e))];
  }
}

final adminApiProvider = Provider<AdminApi>((ref) => FirebaseAdminApi());
