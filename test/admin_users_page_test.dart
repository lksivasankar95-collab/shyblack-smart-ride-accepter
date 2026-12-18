import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:shyblack_smart_ride_accepter/features/admin/admin_api.dart';
import 'package:shyblack_smart_ride_accepter/features/admin/admin_users_page.dart';
import 'package:shyblack_smart_ride_accepter/features/subscription/subscription_models.dart';

/// UNIT (widget): the admin screen only displays server results; the server
/// decides. A refused call is shown, never treated as success.
class _FakeAdminApi implements AdminApi {
  _FakeAdminApi({this.refuse});

  final String? refuse;
  final calls = <String>[];
  var users = <AdminUserRow>[
    const AdminUserRow(
      uid: 'u1',
      email: 'driver@example.com',
      role: 'normal_user',
      paymentMode: 'live',
      status: 'active',
      roleUpdatedAt: null,
      roleUpdatedBy: null,
    ),
  ];

  @override
  Future<List<AdminUserRow>> listUsers({String query = ''}) async {
    calls.add('list:$query');
    if (refuse != null) {
      throw SubscriptionFailure(refuse!, subscriptionErrorMessage(refuse!));
    }
    return users;
  }

  @override
  Future<List<RoleAuditEntry>> roleHistory({String? uid}) async => const [];

  @override
  Future<AdminUserRow?> setRole(String uid, String role) async {
    calls.add('set:$uid:$role');
    return null;
  }
}

Widget _app(AdminApi api) => ProviderScope(
  overrides: [adminApiProvider.overrideWithValue(api)],
  child: const MaterialApp(home: AdminUsersPage()),
);

void main() {
  testWidgets('a role change happens only after confirmation', (t) async {
    final api = _FakeAdminApi();
    await t.pumpWidget(_app(api));
    await t.pumpAndSettle();
    expect(find.text('driver@example.com'), findsOneWidget);

    await t.tap(find.byKey(const Key('promote-u1')));
    await t.pumpAndSettle();
    expect(find.byKey(const Key('admin-confirm-dialog')), findsOneWidget);
    await t.tap(find.text('Cancel'));
    await t.pumpAndSettle();
    expect(api.calls.where((c) => c.startsWith('set:')), isEmpty);

    await t.tap(find.byKey(const Key('promote-u1')));
    await t.pumpAndSettle();
    await t.tap(find.byKey(const Key('admin-confirm')));
    await t.pumpAndSettle();
    expect(api.calls, contains('set:u1:admin_user'));
  });

  testWidgets('a non-admin refused by the server sees the error', (t) async {
    await t.pumpWidget(_app(_FakeAdminApi(refuse: 'admin_required')));
    await t.pumpAndSettle();
    expect(find.byKey(const Key('admin-error')), findsOneWidget);
    expect(find.text('Only an administrator can do this.'), findsOneWidget);
  });

  test('role is read from the server status only', () {
    expect(
      SubscriptionStatus.fromMap(const {'role': 'admin_user'}).isAdmin,
      isTrue,
    );
    expect(
      SubscriptionStatus.fromMap(const {'role': 'normal_user'}).isAdmin,
      isFalse,
    );
    expect(SubscriptionStatus.fromMap(const {}).isAdmin, isFalse);
  });
}
