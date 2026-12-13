import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../dashboard/home_shell.dart';
import '../subscription/subscription_controller.dart';
import 'auth_providers.dart';
import 'login_page.dart';

/// Root route after the splash: shows [HomeShell] for a signed-in user and
/// [LoginPage] otherwise. Reacts to sign-in and logout automatically.
///
/// This gates only the Flutter UI. The native AccessibilityService and
/// foreground service are not started or stopped here.
class AuthGate extends ConsumerWidget {
  const AuthGate({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final auth = ref.watch(authStateProvider);
    // Signed in: register this phone as the account's one active device
    // (revokes any other device). A failure only keeps automatic
    // acceptance locked; the app itself stays usable.
    if (auth.value != null) ref.watch(deviceSessionProvider);
    return auth.when(
      // Keep the current screen while a new auth event is loading.
      skipLoadingOnReload: true,
      data: (user) => user == null ? const LoginPage() : const HomeShell(),
      // Fail closed: an auth stream error shows the login screen.
      error: (_, _) => const LoginPage(),
      loading: () => const Scaffold(
        body: Center(
          child: SizedBox(
            width: 26,
            height: 26,
            child: CircularProgressIndicator(
              strokeWidth: 2,
              color: AppColors.neon,
            ),
          ),
        ),
      ),
    );
  }
}
