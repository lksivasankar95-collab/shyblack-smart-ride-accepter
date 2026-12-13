import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'auth_providers.dart';
import 'auth_repository.dart';
import '../subscription/subscription_controller.dart';

/// Shown by [AuthGate] when no Firebase user is signed in. On success the
/// auth stream emits the user and the gate swaps to the app; this page does
/// not navigate itself.
class LoginPage extends ConsumerStatefulWidget {
  const LoginPage({super.key});

  @override
  ConsumerState<LoginPage> createState() => _LoginPageState();
}

class _LoginPageState extends ConsumerState<LoginPage> {
  bool _loading = false;
  String? _error;
  String? _notice;

  Future<void> _continueWithGoogle() async {
    if (_loading) return;
    setState(() {
      _loading = true;
      _error = null;
      _notice = null;
    });
    ref.read(sessionEndedMessageProvider.notifier).set(null);
    try {
      final user = await ref.read(authRepositoryProvider).signInWithGoogle();
      if (!mounted) return;
      if (user == null) {
        setState(() => _notice = 'Sign-in was cancelled.');
      }
    } on AuthFailure catch (e) {
      if (mounted) setState(() => _error = e.message);
    } catch (_) {
      if (mounted) {
        setState(() => _error = 'Sign-in failed. Please try again.');
      }
    } finally {
      if (mounted) setState(() => _loading = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    // Shown after a forced sign-out (account used on another device).
    final notice = _notice ?? ref.watch(sessionEndedMessageProvider);
    return Scaffold(
      body: Stack(
        children: [
          Positioned(
            top: -140,
            right: -110,
            child: _Glow(
              color: AppColors.neon.withValues(alpha: 0.14),
              size: 340,
            ),
          ),
          Positioned(
            bottom: -160,
            left: -130,
            child: _Glow(
              color: AppColors.neonDeep.withValues(alpha: 0.10),
              size: 380,
            ),
          ),
          SafeArea(
            child: LayoutBuilder(
              builder: (context, constraints) => SingleChildScrollView(
                padding: const EdgeInsets.symmetric(horizontal: 28),
                child: ConstrainedBox(
                  constraints: BoxConstraints(minHeight: constraints.maxHeight),
                  child: IntrinsicHeight(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        const Spacer(flex: 3),
                        const Center(child: BrandMark(size: 84)),
                        const SizedBox(height: 26),
                        const Text(
                          'SHYBLACK',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 32,
                            fontWeight: FontWeight.w900,
                            letterSpacing: 7,
                            height: 1,
                          ),
                        ),
                        const SizedBox(height: 10),
                        const Text(
                          'SMART RIDE ACCEPTER',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 11,
                            fontWeight: FontWeight.w800,
                            letterSpacing: 4.2,
                            color: AppColors.neon,
                          ),
                        ),
                        const Spacer(flex: 2),
                        const Text(
                          'Sign in to continue',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 22,
                            fontWeight: FontWeight.w800,
                            letterSpacing: -0.4,
                          ),
                        ),
                        const SizedBox(height: 10),
                        const Text(
                          'Use your Google account to secure your ShyBlack '
                          'profile. Ride filtering still runs entirely on '
                          'this device.',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 13,
                            height: 1.6,
                            color: AppColors.textSecondary,
                          ),
                        ),
                        const SizedBox(height: 30),
                        _GoogleButton(
                          loading: _loading,
                          onPressed: _continueWithGoogle,
                        ),
                        AnimatedSwitcher(
                          duration: const Duration(milliseconds: 220),
                          child: _error != null
                              ? Padding(
                                  key: const ValueKey('error'),
                                  padding: const EdgeInsets.only(top: 18),
                                  child: _Message(
                                    text: _error!,
                                    color: AppColors.danger,
                                    icon: Icons.error_outline_rounded,
                                  ),
                                )
                              : notice != null
                              ? Padding(
                                  key: const ValueKey('notice'),
                                  padding: const EdgeInsets.only(top: 18),
                                  child: _Message(
                                    text: notice,
                                    color: AppColors.textSecondary,
                                    icon: Icons.info_outline_rounded,
                                  ),
                                )
                              : const SizedBox(
                                  key: ValueKey('none'),
                                  height: 0,
                                ),
                        ),
                        const Spacer(flex: 3),
                        const Text(
                          'By continuing you agree to use ShyBlack only with '
                          'driver accounts you own.',
                          textAlign: TextAlign.center,
                          style: TextStyle(
                            fontSize: 11,
                            height: 1.5,
                            color: AppColors.textMuted,
                          ),
                        ),
                        const SizedBox(height: 20),
                      ],
                    ),
                  ),
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _GoogleButton extends StatelessWidget {
  const _GoogleButton({required this.loading, required this.onPressed});

  final bool loading;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) {
    return SizedBox(
      height: 56,
      child: DecoratedBox(
        decoration: BoxDecoration(
          borderRadius: BorderRadius.circular(16),
          boxShadow: [
            BoxShadow(
              color: AppColors.neon.withValues(alpha: loading ? 0.08 : 0.28),
              blurRadius: 24,
              spreadRadius: 0.5,
            ),
          ],
        ),
        child: FilledButton(
          key: const Key('continue_with_google'),
          onPressed: loading ? null : onPressed,
          style: FilledButton.styleFrom(
            backgroundColor: AppColors.neon,
            foregroundColor: const Color(0xFF001B0D),
            disabledBackgroundColor: AppColors.neon.withValues(alpha: 0.35),
            disabledForegroundColor: const Color(0xFF001B0D),
            shape: RoundedRectangleBorder(
              borderRadius: BorderRadius.circular(16),
            ),
            textStyle: const TextStyle(
              fontSize: 15.5,
              fontWeight: FontWeight.w800,
              letterSpacing: 0.2,
            ),
          ),
          child: loading
              ? const Row(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    SizedBox(
                      width: 18,
                      height: 18,
                      child: CircularProgressIndicator(
                        strokeWidth: 2.2,
                        color: Color(0xFF001B0D),
                      ),
                    ),
                    SizedBox(width: 12),
                    Text('Signing in…'),
                  ],
                )
              : Row(
                  mainAxisAlignment: MainAxisAlignment.center,
                  children: [
                    Container(
                      width: 26,
                      height: 26,
                      alignment: Alignment.center,
                      decoration: const BoxDecoration(
                        color: Color(0xFF001B0D),
                        shape: BoxShape.circle,
                      ),
                      child: const Text(
                        'G',
                        style: TextStyle(
                          color: AppColors.neon,
                          fontSize: 15,
                          fontWeight: FontWeight.w900,
                          height: 1,
                        ),
                      ),
                    ),
                    const SizedBox(width: 12),
                    const Text('Continue with Google'),
                  ],
                ),
        ),
      ),
    );
  }
}

class _Message extends StatelessWidget {
  const _Message({required this.text, required this.color, required this.icon});

  final String text;
  final Color color;
  final IconData icon;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      decoration: BoxDecoration(
        color: color.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(14),
        border: Border.all(color: color.withValues(alpha: 0.35)),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Icon(icon, color: color, size: 18),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              text,
              style: TextStyle(color: color, fontSize: 12.5, height: 1.45),
            ),
          ),
        ],
      ),
    );
  }
}

class _Glow extends StatelessWidget {
  const _Glow({required this.color, required this.size});

  final Color color;
  final double size;

  @override
  Widget build(BuildContext context) {
    return IgnorePointer(
      child: Container(
        width: size,
        height: size,
        decoration: BoxDecoration(
          shape: BoxShape.circle,
          gradient: RadialGradient(colors: [color, color.withValues(alpha: 0)]),
        ),
      ),
    );
  }
}
