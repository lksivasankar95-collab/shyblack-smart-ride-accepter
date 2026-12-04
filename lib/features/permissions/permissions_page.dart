import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/permissions_state.dart';
import '../monitoring/monitoring_page.dart';

class PermissionsPage extends ConsumerStatefulWidget {
  const PermissionsPage({super.key});

  @override
  ConsumerState<PermissionsPage> createState() => _PermissionsPageState();
}

class _PermissionsPageState extends ConsumerState<PermissionsPage>
    with WidgetsBindingObserver {
  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      unawaited(ref.read(permissionsProvider.notifier).refresh());
    }
  }

  @override
  Widget build(BuildContext context) {
    final permissionsAsync = ref.watch(permissionsProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Permissions')),
      body: SafeArea(
        top: false,
        child: permissionsAsync.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => EmptyState(
            icon: Icons.error_outline_rounded,
            title: 'Permission status unavailable',
            message: '$error',
          ),
          data: (permissions) => _buildBody(permissions),
        ),
      ),
    );
  }

  Widget _buildBody(PermissionsState permissions) {
    final notifier = ref.read(permissionsProvider.notifier);
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 10, 20, 32),
      children: [
        ScreenTitle(
          title: permissions.readyForMonitoring
              ? 'Core access ready'
              : 'Set up access',
          subtitle:
              'ShyBlack needs explicit Android permissions before it can read offer screens.',
        ),
        const SizedBox(height: 18),
        ShyCard(
          borderColor: permissions.readyForMonitoring
              ? AppColors.neon.withValues(alpha: 0.3)
              : AppColors.warning.withValues(alpha: 0.3),
          child: Row(
            children: [
              Container(
                width: 44,
                height: 44,
                decoration: BoxDecoration(
                  color:
                      (permissions.readyForMonitoring
                              ? AppColors.neon
                              : AppColors.warning)
                          .withValues(alpha: 0.1),
                  borderRadius: BorderRadius.circular(13),
                ),
                child: Icon(
                  permissions.readyForMonitoring
                      ? Icons.verified_user_rounded
                      : Icons.priority_high_rounded,
                  color: permissions.readyForMonitoring
                      ? AppColors.neon
                      : AppColors.warning,
                ),
              ),
              const SizedBox(width: 13),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      permissions.readyForMonitoring
                          ? 'Accessibility is enabled'
                          : 'Accessibility is required',
                      style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 3),
                    Text(
                      permissions.readyForMonitoring
                          ? 'Offer detection can run. Floating controls and alerts are optional.'
                          : 'Monitoring cannot start until the ShyBlack accessibility service is switched on.',
                      style: const TextStyle(
                        fontSize: 11,
                        height: 1.4,
                        color: AppColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 20),
        _PermissionCard(
          icon: Icons.accessibility_new_rounded,
          title: 'Accessibility service',
          description:
              'Reads visible text from enabled ride apps to identify offers and fares. Required for monitoring.',
          granted: permissions.accessibilityEnabled,
          actionLabel: permissions.accessibilityEnabled ? 'Manage' : 'Enable',
          onAction: notifier.openAccessibilitySettings,
        ),
        const SizedBox(height: 10),
        _PermissionCard(
          icon: Icons.picture_in_picture_alt_rounded,
          title: 'Display over other apps',
          description:
              'Shows the draggable ShyBlack panel with START, PAUSE and STOP while you drive. Optional.',
          granted: permissions.overlayGranted,
          actionLabel: permissions.overlayGranted ? 'Manage' : 'Grant',
          onAction: notifier.openOverlaySettings,
          optional: true,
        ),
        const SizedBox(height: 10),
        _PermissionCard(
          icon: Icons.notifications_active_outlined,
          title: 'Notifications',
          description:
              'Alerts you when an eligible offer is detected. No auto-accept is performed.',
          granted: permissions.notificationsEnabled,
          actionLabel: permissions.notificationsEnabled ? 'Manage' : 'Allow',
          onAction: () async {
            if (permissions.notificationsEnabled) {
              await notifier.openNotificationSettings();
            } else {
              await notifier.requestNotificationPermission();
              await Future<void>.delayed(const Duration(milliseconds: 600));
              await notifier.refresh();
            }
          },
          optional: true,
        ),
        const SizedBox(height: 10),
        _PermissionCard(
          icon: Icons.battery_saver_outlined,
          title: 'Battery optimisation',
          description:
              'Excluding ShyBlack helps Android keep the monitoring service alive during long shifts. Optional.',
          granted: permissions.batteryOptimizationIgnored,
          actionLabel: permissions.batteryOptimizationIgnored
              ? 'Manage'
              : 'Open settings',
          onAction: notifier.openBatteryOptimizationSettings,
          optional: true,
        ),
        const SizedBox(height: 20),
        const ShyCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Text(
                'What ShyBlack can see',
                style: TextStyle(fontSize: 13, fontWeight: FontWeight.w800),
              ),
              SizedBox(height: 8),
              Text(
                'The accessibility service filters events to the ride packages you enable. It reads visible labels to find fare text, then discards the screen text after local evaluation. Screenshots are never captured or stored. No screen content is sent to a server.',
                style: TextStyle(
                  fontSize: 11.5,
                  height: 1.5,
                  color: AppColors.textMuted,
                ),
              ),
            ],
          ),
        ),
        const SizedBox(height: 18),
        SizedBox(
          width: double.infinity,
          child: SecondaryButton(
            label: 'Open monitoring',
            icon: Icons.sensors_rounded,
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => const MonitoringPage()),
            ),
          ),
        ),
      ],
    );
  }
}

class _PermissionCard extends StatelessWidget {
  const _PermissionCard({
    required this.icon,
    required this.title,
    required this.description,
    required this.granted,
    required this.actionLabel,
    required this.onAction,
    this.optional = false,
  });

  final IconData icon;
  final String title;
  final String description;
  final bool granted;
  final String actionLabel;
  final Future<void> Function() onAction;
  final bool optional;

  @override
  Widget build(BuildContext context) {
    return ShyCard(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Container(
                width: 38,
                height: 38,
                decoration: BoxDecoration(
                  color: AppColors.cardElevated,
                  borderRadius: BorderRadius.circular(11),
                  border: Border.all(color: AppColors.border),
                ),
                child: Icon(icon, size: 19, color: AppColors.textSecondary),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        Flexible(
                          child: Text(
                            title,
                            style: const TextStyle(
                              fontSize: 13.5,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                        ),
                        if (optional) ...[
                          const SizedBox(width: 7),
                          const Text(
                            'OPTIONAL',
                            style: TextStyle(
                              fontSize: 7.5,
                              fontWeight: FontWeight.w800,
                              letterSpacing: 0.7,
                              color: AppColors.textMuted,
                            ),
                          ),
                        ],
                      ],
                    ),
                    const SizedBox(height: 2),
                    Row(
                      children: [
                        Container(
                          width: 6,
                          height: 6,
                          decoration: BoxDecoration(
                            color: granted ? AppColors.neon : AppColors.warning,
                            shape: BoxShape.circle,
                          ),
                        ),
                        const SizedBox(width: 5),
                        Text(
                          granted ? 'Granted' : 'Not granted',
                          style: TextStyle(
                            fontSize: 9.5,
                            fontWeight: FontWeight.w700,
                            color: granted ? AppColors.neon : AppColors.warning,
                          ),
                        ),
                      ],
                    ),
                  ],
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Text(
            description,
            style: const TextStyle(
              fontSize: 11,
              height: 1.45,
              color: AppColors.textMuted,
            ),
          ),
          const SizedBox(height: 12),
          SizedBox(
            width: double.infinity,
            height: 42,
            child: OutlinedButton(
              onPressed: () => onAction(),
              style: OutlinedButton.styleFrom(
                minimumSize: const Size(0, 42),
                side: BorderSide(
                  color: granted
                      ? AppColors.border
                      : AppColors.neon.withValues(alpha: 0.4),
                ),
                foregroundColor: granted
                    ? AppColors.textSecondary
                    : AppColors.neon,
              ),
              child: Text(
                actionLabel,
                style: const TextStyle(
                  fontSize: 12,
                  fontWeight: FontWeight.w800,
                ),
              ),
            ),
          ),
        ],
      ),
    );
  }
}
