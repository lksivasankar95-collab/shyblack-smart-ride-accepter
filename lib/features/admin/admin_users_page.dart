import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../auth/auth_providers.dart';
import '../subscription/subscription_models.dart';
import 'admin_api.dart';

/// Admin-only user management. Reached only when the server reports the
/// caller as admin_user; every action is re-verified by the backend
/// (role + custom claim, recent sign-in, last-admin protection).
class AdminUsersPage extends ConsumerStatefulWidget {
  const AdminUsersPage({super.key});

  @override
  ConsumerState<AdminUsersPage> createState() => _AdminUsersPageState();
}

class _AdminUsersPageState extends ConsumerState<AdminUsersPage> {
  final _query = TextEditingController();
  List<AdminUserRow>? _users;
  List<RoleAuditEntry> _history = const [];
  String? _error;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _query.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      final api = ref.read(adminApiProvider);
      final users = await api.listUsers(query: _query.text.trim());
      final history = await api.roleHistory();
      if (!mounted) return;
      setState(() {
        _users = users;
        _history = history;
      });
    } on SubscriptionFailure catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) setState(() => _error = 'Could not load users.');
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _change(AdminUserRow user, String role) async {
    final promote = role == 'admin_user';
    final ok = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        key: const Key('admin-confirm-dialog'),
        title: Text(promote ? 'Make administrator?' : 'Remove administrator?'),
        content: Text(
          '${user.email ?? user.uid}\n\n'
          '${promote ? 'Admins pay in Razorpay TEST mode only and can change roles.' : 'This account will pay in LIVE mode as a normal user.'}\n\n'
          'Recorded in the audit log with your account and the time.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(c, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            key: const Key('admin-confirm'),
            onPressed: () => Navigator.pop(c, true),
            child: Text(promote ? 'Make admin' : 'Remove admin'),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    setState(() => _busy = true);
    try {
      await ref.read(adminApiProvider).setRole(user.uid, role);
      await _load();
    } on SubscriptionFailure catch (e) {
      if (!mounted) return;
      if (e.code == 'recent_sign_in_required') {
        await _reauthenticate();
      } else {
        _snack(e.message);
      }
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _reauthenticate() async {
    final again = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        title: const Text('Sign in again'),
        content: const Text(
          'Role changes need a sign-in from the last 5 minutes. '
          'Sign in with Google again, then repeat the change.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(c, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(c, true),
            child: const Text('Sign in'),
          ),
        ],
      ),
    );
    if (again != true) return;
    try {
      await ref.read(authRepositoryProvider).signInWithGoogle();
      _snack('Signed in again. Repeat the role change.');
    } catch (_) {
      _snack('Sign-in failed.');
    }
  }

  void _snack(String text) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(text)));
  }

  @override
  Widget build(BuildContext context) {
    final users = _users;
    return Scaffold(
      appBar: AppBar(title: const Text('User management')),
      body: RefreshIndicator(
        onRefresh: _load,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(16, 8, 16, 40),
          children: [
            TextField(
              key: const Key('admin-search'),
              controller: _query,
              textInputAction: TextInputAction.search,
              onSubmitted: (_) => _load(),
              decoration: InputDecoration(
                hintText: 'Search by exact email or UID',
                suffixIcon: IconButton(
                  icon: const Icon(Icons.search_rounded),
                  onPressed: _load,
                ),
              ),
            ),
            const SizedBox(height: 12),
            if (_busy) const LinearProgressIndicator(),
            if (_error != null)
              Padding(
                padding: const EdgeInsets.symmetric(vertical: 12),
                child: Text(
                  _error!,
                  key: const Key('admin-error'),
                  style: const TextStyle(color: AppColors.danger),
                ),
              ),
            if (users != null && users.isEmpty)
              const Padding(
                padding: EdgeInsets.all(16),
                child: Text('No users found.'),
              ),
            for (final u in users ?? const <AdminUserRow>[])
              Padding(
                padding: const EdgeInsets.only(bottom: 10),
                child: ShyCard(
                  child: _UserTile(
                    user: u,
                    busy: _busy,
                    onChange: (role) => _change(u, role),
                  ),
                ),
              ),
            const SizedBox(height: 18),
            const SectionHeader(title: 'Role change history'),
            const SizedBox(height: 8),
            if (_history.isEmpty)
              const Text(
                'No role changes yet.',
                style: TextStyle(color: AppColors.textMuted),
              ),
            for (final h in _history)
              Padding(
                key: const Key('admin-history-entry'),
                padding: const EdgeInsets.only(bottom: 6),
                child: Text(
                  '${DateTime.fromMillisecondsSinceEpoch(h.at).toLocal()}  '
                  '${h.target}: ${h.from} → ${h.to}  (by ${h.by})',
                  style: const TextStyle(fontSize: 11),
                ),
              ),
          ],
        ),
      ),
    );
  }
}

class _UserTile extends StatelessWidget {
  const _UserTile({
    required this.user,
    required this.busy,
    required this.onChange,
  });

  final AdminUserRow user;
  final bool busy;
  final ValueChanged<String> onChange;

  @override
  Widget build(BuildContext context) {
    final conflict = user.role == 'conflict';
    final updated = user.roleUpdatedAt == null
        ? ''
        : '\nRole changed ${DateTime.fromMillisecondsSinceEpoch(user.roleUpdatedAt!).toLocal()} by ${user.roleUpdatedBy}';
    return Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Text(
          user.email ?? '(no email)',
          style: const TextStyle(fontWeight: FontWeight.w700),
        ),
        const SizedBox(height: 2),
        Text(
          'UID ${user.uid}\n'
          'Role: ${conflict ? 'CONFLICT (no admin rights, payments blocked)' : user.role}'
          '  ·  Payments: ${user.paymentMode?.toUpperCase() ?? '-'}'
          '  ·  ${user.status}$updated',
          style: const TextStyle(fontSize: 11, color: AppColors.textMuted),
        ),
        const SizedBox(height: 8),
        Align(
          alignment: Alignment.centerRight,
          child: conflict
              ? Wrap(
                  spacing: 8,
                  children: [
                    OutlinedButton(
                      key: Key('repair-normal-${user.uid}'),
                      onPressed: busy ? null : () => onChange('normal_user'),
                      child: const Text('Set normal'),
                    ),
                    FilledButton(
                      key: Key('repair-admin-${user.uid}'),
                      onPressed: busy ? null : () => onChange('admin_user'),
                      child: const Text('Set admin'),
                    ),
                  ],
                )
              : user.isAdmin
              ? OutlinedButton(
                  key: Key('demote-${user.uid}'),
                  onPressed: busy ? null : () => onChange('normal_user'),
                  child: const Text('Remove admin'),
                )
              : FilledButton(
                  key: Key('promote-${user.uid}'),
                  onPressed: busy ? null : () => onChange('admin_user'),
                  child: const Text('Make admin'),
                ),
        ),
      ],
    );
  }
}
