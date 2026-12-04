import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/monitoring_state.dart';
import '../permissions/permissions_page.dart';

class MonitoringControlBar extends ConsumerStatefulWidget {
  const MonitoringControlBar({
    super.key,
    this.compact = false,
    this.showEmergencyLabel = true,
  });

  final bool compact;
  final bool showEmergencyLabel;

  @override
  ConsumerState<MonitoringControlBar> createState() =>
      _MonitoringControlBarState();
}

class _MonitoringControlBarState extends ConsumerState<MonitoringControlBar> {
  bool _busy = false;

  Future<void> _run(Future<void> Function() action) async {
    if (_busy) return;
    setState(() => _busy = true);
    try {
      await action();
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _start() async {
    if (_busy) return;
    setState(() => _busy = true);
    bool started;
    try {
      started = await ref.read(monitoringProvider.notifier).start();
    } catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Monitoring could not start: $error')),
      );
      return;
    } finally {
      if (mounted) setState(() => _busy = false);
    }
    if (!mounted) return;
    if (started) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('Monitoring started on this device.')),
      );
      return;
    }
    final state = ref.read(monitoringProvider);
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: const BorderSide(color: AppColors.border),
        ),
        title: const Text('Monitoring could not start'),
        content: Text(
          state.message,
          style: const TextStyle(color: AppColors.textSecondary, height: 1.4),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext),
            child: const Text('Close'),
          ),
          FilledButton(
            onPressed: () {
              Navigator.pop(dialogContext);
              Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => const PermissionsPage(),
                ),
              );
            },
            child: const Text('Open permissions'),
          ),
        ],
      ),
    );
  }

  Future<void> _confirmEmergencyStop() async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: const BorderSide(color: AppColors.border),
        ),
        title: const Text('Emergency stop?'),
        content: const Text(
          'This immediately stops accessibility monitoring and removes the floating controls. No further offers will be processed.',
          style: TextStyle(color: AppColors.textSecondary, height: 1.4),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            style: FilledButton.styleFrom(
              backgroundColor: AppColors.danger,
              foregroundColor: Colors.white,
            ),
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Stop now'),
          ),
        ],
      ),
    );
    if (confirmed == true) {
      await _run(() async {
        await ref.read(monitoringProvider.notifier).emergencyStop();
        if (mounted) {
          ScaffoldMessenger.of(context).showSnackBar(
            const SnackBar(content: Text('Emergency stop activated.')),
          );
        }
      });
    }
  }

  @override
  Widget build(BuildContext context) {
    final monitoring = ref.watch(monitoringProvider);
    final running = monitoring.isRunning;
    final paused = monitoring.isPaused;

    if (monitoring.upiProtectionActive) {
      return Row(
        children: [
          Expanded(
            child: PrimaryButton(
              label: 'Resume monitoring',
              icon: Icons.play_arrow_rounded,
              loading: _busy,
              color: AppColors.neon,
              foreground: const Color(0xFF001B0D),
              onPressed: () => _run(() async {
                final messenger = ScaffoldMessenger.of(context);
                await ref
                    .read(monitoringProvider.notifier)
                    .resumeFromUpiProtection();
                if (!mounted) return;
                messenger.showSnackBar(
                  const SnackBar(
                    content: Text(
                      'UPI protection cleared. Monitoring resumed.',
                    ),
                  ),
                );
              }),
            ),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: SecondaryButton(
              label: 'STOP',
              icon: Icons.stop_rounded,
              foreground: AppColors.danger,
              borderColor: AppColors.danger.withValues(alpha: 0.4),
              onPressed: _confirmEmergencyStop,
            ),
          ),
        ],
      );
    }

    if (running || paused) {
      return Row(
        children: [
          Expanded(
            child: PrimaryButton(
              label: paused ? 'Resume' : 'Pause',
              icon: paused ? Icons.play_arrow_rounded : Icons.pause_rounded,
              loading: _busy,
              color: paused ? AppColors.neon : AppColors.cardElevated,
              foreground: paused
                  ? const Color(0xFF001B0D)
                  : AppColors.textPrimary,
              onPressed: () => _run(() async {
                if (paused) {
                  await ref.read(monitoringProvider.notifier).resume();
                } else {
                  await ref.read(monitoringProvider.notifier).pause();
                }
              }),
            ),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: SecondaryButton(
              label: 'STOP',
              icon: Icons.stop_rounded,
              foreground: AppColors.danger,
              borderColor: AppColors.danger.withValues(alpha: 0.4),
              onPressed: _confirmEmergencyStop,
            ),
          ),
        ],
      );
    }

    return PrimaryButton(
      label: monitoring.status == MonitoringStatus.error
          ? 'Retry start'
          : 'Start monitoring',
      icon: Icons.play_circle_fill_rounded,
      loading: _busy,
      onPressed: _start,
    );
  }
}
