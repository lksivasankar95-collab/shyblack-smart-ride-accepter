import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'auth_providers.dart';
import '../subscription/subscription_controller.dart';

/// Signed-in account summary with a Log out action, shown in Settings.
/// Renders nothing when no user is signed in (e.g. in widget tests).
class AccountCard extends ConsumerWidget {
  const AccountCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final user = ref.watch(authStateProvider).value;
    if (user == null) return const SizedBox.shrink();

    final name = (user.displayName?.trim().isNotEmpty ?? false)
        ? user.displayName!.trim()
        : 'ShyBlack driver';
    final initial = name.characters.first.toUpperCase();

    return Padding(
      padding: const EdgeInsets.only(bottom: 20),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          const SectionHeader(title: 'Account'),
          const SizedBox(height: 10),
          ShyCard(
            child: Row(
              children: [
                _Avatar(photoUrl: user.photoUrl, initial: initial),
                const SizedBox(width: 14),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        name,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                        style: const TextStyle(
                          fontSize: 15,
                          fontWeight: FontWeight.w700,
                          color: AppColors.textPrimary,
                        ),
                      ),
                      if (user.email != null) ...[
                        const SizedBox(height: 3),
                        Text(
                          user.email!,
                          maxLines: 1,
                          overflow: TextOverflow.ellipsis,
                          style: const TextStyle(
                            fontSize: 12.5,
                            color: AppColors.textSecondary,
                          ),
                        ),
                      ],
                    ],
                  ),
                ),
                const SizedBox(width: 8),
                TextButton.icon(
                  key: const Key('logout_button'),
                  onPressed: () => _confirmLogout(context, ref),
                  style: TextButton.styleFrom(
                    foregroundColor: AppColors.danger,
                  ),
                  icon: const Icon(Icons.logout_rounded, size: 18),
                  label: const Text('Log out'),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }

  Future<void> _confirmLogout(BuildContext context, WidgetRef ref) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        title: const Text('Log out of ShyBlack?'),
        content: const Text(
          'You will need to sign in with Google again to open the app. '
          'Your fare settings and ride history stay on this device.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(dialogContext).pop(false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            onPressed: () => Navigator.of(dialogContext).pop(true),
            style: FilledButton.styleFrom(
              backgroundColor: AppColors.danger,
              foregroundColor: Colors.white,
            ),
            child: const Text('Log out'),
          ),
        ],
      ),
    );
    if (confirmed != true || !context.mounted) return;

    // Settings can also be pushed from the Dashboard: return to the root
    // route (AuthGate) so the login screen is not hidden under it.
    Navigator.of(context).popUntil((route) => route.isFirst);
    final messenger = ScaffoldMessenger.maybeOf(context);
    try {
      // Ends the server session, clears the native entitlement, signs out.
      await ref.read(signOutProvider)();
    } catch (_) {
      messenger?.showSnackBar(
        const SnackBar(content: Text('Log out failed. Please try again.')),
      );
    }
  }
}

class _Avatar extends StatelessWidget {
  const _Avatar({required this.photoUrl, required this.initial});

  final String? photoUrl;
  final String initial;

  @override
  Widget build(BuildContext context) {
    final fallback = Text(
      initial,
      style: const TextStyle(
        color: Color(0xFF001B0D),
        fontWeight: FontWeight.w900,
        fontSize: 18,
      ),
    );
    return Container(
      width: 46,
      height: 46,
      clipBehavior: Clip.antiAlias,
      alignment: Alignment.center,
      decoration: BoxDecoration(
        shape: BoxShape.circle,
        color: AppColors.neon,
        border: Border.all(color: AppColors.neon, width: 1.5),
      ),
      child: photoUrl == null
          ? fallback
          : Image.network(
              photoUrl!,
              width: 46,
              height: 46,
              fit: BoxFit.cover,
              errorBuilder: (_, _, _) => fallback,
            ),
    );
  }
}
