import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'subscription_controller.dart';
import 'subscription_models.dart';
import 'subscription_page.dart';

/// `HH:MM:SS` for a time left; hours may exceed 24 (stacked passes).
String formatTimeLeft(Duration left) {
  String two(int n) => n.toString().padLeft(2, '0');
  return '${two(left.inHours)}:${two(left.inMinutes % 60)}:'
      '${two(left.inSeconds % 60)}';
}

/// Time left on the server clock, ticking every second. The clock offset is
/// the one measured when the status was fetched, so reopening a screen later
/// stays correct. [onElapsed] runs once when the time reaches zero.
class SubscriptionCountdown extends StatefulWidget {
  const SubscriptionCountdown({
    super.key,
    required this.status,
    this.style,
    this.suffix = ' left',
    this.onElapsed,
  });

  final SubscriptionStatus status;
  final TextStyle? style;
  final String suffix;
  final VoidCallback? onElapsed;

  @override
  State<SubscriptionCountdown> createState() => _SubscriptionCountdownState();
}

class _SubscriptionCountdownState extends State<SubscriptionCountdown> {
  Timer? _timer;
  bool _elapsedReported = false;

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted) setState(() {});
    });
  }

  @override
  void didUpdateWidget(covariant SubscriptionCountdown oldWidget) {
    super.didUpdateWidget(oldWidget);
    // Re-arm only for a new end time: a refresh that returns the same
    // (already passed) end must not trigger another refresh.
    if (oldWidget.status.expiresAt != widget.status.expiresAt) {
      _elapsedReported = false;
    }
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final left = widget.status.timeLeft(DateTime.now());
    if (left == Duration.zero && !_elapsedReported && widget.onElapsed != null) {
      _elapsedReported = true;
      scheduleMicrotask(widget.onElapsed!);
    }
    return Text(
      '${formatTimeLeft(left)}${widget.suffix}',
      style: (widget.style ?? const TextStyle()).copyWith(
        fontFeatures: const [FontFeature.tabularFigures()],
      ),
    );
  }
}

/// Owner request 2026-12-22: the Dashboard shows whether the subscription is
/// active and how long it has left, so drivers can tell when it has ended.
/// Display only: the server and the native gate still decide access.
class SubscriptionDashboardCard extends ConsumerStatefulWidget {
  const SubscriptionDashboardCard({super.key});

  @override
  ConsumerState<SubscriptionDashboardCard> createState() =>
      _SubscriptionDashboardCardState();
}

class _SubscriptionDashboardCardState
    extends ConsumerState<SubscriptionDashboardCard> {
  Timer? _timer;

  /// The end time a refresh was already asked for (no refresh loop when the
  /// server returns the same, already passed, end time).
  DateTime? _refreshedFor;

  @override
  void initState() {
    super.initState();
    // The whole card re-evaluates every second, so it switches from the
    // countdown to "ended" by itself at zero.
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (mounted) setState(() {});
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final async = ref.watch(subscriptionStatusProvider);
    final status = async.value;
    // Signed out (no session): nothing to show.
    if (status == null && !async.isLoading && !async.hasError) {
      return const SizedBox.shrink();
    }

    void open() => Navigator.of(context).push(
      MaterialPageRoute<void>(builder: (_) => const SubscriptionPage()),
    );

    final left = status?.timeLeft(DateTime.now()) ?? Duration.zero;
    final active =
        status != null &&
        status.entitled &&
        status.expiresAt != null &&
        left > Duration.zero;
    // The pass just ran out on this screen: ask the server once.
    if (status != null &&
        status.entitled &&
        status.expiresAt != null &&
        !active &&
        _refreshedFor != status.expiresAt) {
      _refreshedFor = status.expiresAt;
      scheduleMicrotask(
        () => ref.read(subscriptionStatusProvider.notifier).refresh(),
      );
    }

    final Color color;
    final String title;
    final Widget detail;
    if (status == null) {
      color = AppColors.textSecondary;
      title = async.hasError
          ? 'Subscription status unavailable'
          : 'Checking subscription…';
      detail = Text(
        async.hasError ? 'Tap to retry.' : 'Contacting the server.',
        style: const TextStyle(color: AppColors.textSecondary, fontSize: 12),
      );
    } else if (active) {
      color = AppColors.neon;
      title = 'Subscription active';
      detail = Text(
        '${formatTimeLeft(left)} left',
        key: const Key('dashboard-subscription-countdown'),
        style: const TextStyle(
          fontSize: 22,
          fontWeight: FontWeight.w900,
          color: AppColors.textPrimary,
          fontFeatures: [FontFeature.tabularFigures()],
        ),
      );
    } else {
      color = AppColors.warning;
      final ended =
          status.subscriptionStatus == 'expired' ||
          status.subscriptionStatus == 'revoked' ||
          (status.entitled && status.expiresAt != null);
      title = ended ? 'Subscription ended' : 'No active subscription';
      detail = Text(
        'Automatic acceptance needs an active pass '
        '(₹${status.priceInr} / 24 h). Tap to renew.',
        style: const TextStyle(color: AppColors.textSecondary, fontSize: 12),
      );
    }

    return ShyCard(
      key: const Key('dashboard-subscription'),
      padding: const EdgeInsets.all(14),
      borderColor: color.withValues(alpha: 0.5),
      onTap: () {
        if (status == null && async.hasError) {
          ref.invalidate(subscriptionStatusProvider);
        } else {
          open();
        }
      },
      child: Row(
        children: [
          Icon(Icons.workspace_premium_rounded, color: color),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  key: const Key('dashboard-subscription-title'),
                  style: TextStyle(
                    fontSize: 13,
                    fontWeight: FontWeight.w800,
                    color: color,
                  ),
                ),
                const SizedBox(height: 4),
                detail,
              ],
            ),
          ),
          const Icon(
            Icons.chevron_right_rounded,
            color: AppColors.textMuted,
          ),
        ],
      ),
    );
  }
}
