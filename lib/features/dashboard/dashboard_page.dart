import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/dashboard_stats.dart';
import '../../domain/entities/monitoring_state.dart';
import '../../domain/entities/permissions_state.dart';
import '../../domain/entities/ride_platform.dart';
import '../detection_lab/detection_lab_page.dart';
import '../diagnostics/diagnostics_page.dart';
import '../fare_settings/fare_settings_page.dart';
import '../fast_tap/fast_tap.dart';
import '../fast_tap/fast_tap_page.dart';
import '../monitoring/monitoring_controls.dart';
import '../monitoring/monitoring_page.dart';
import '../permissions/permissions_page.dart';
import '../platform_selection/platform_selection_page.dart';
import '../settings/settings_page.dart';
import '../subscription/auto_accept_state.dart';
import '../subscription/subscription_countdown.dart';
import '../upi_safety/upi_safety_page.dart';
import '../user_guide/guide_access.dart';
import '../user_guide/user_guide_page.dart';
import '../../core/compliance.dart';

class DashboardPage extends ConsumerWidget {
  const DashboardPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settings = ref.watch(settingsProvider).value;
    final monitoring = ref.watch(monitoringProvider);
    final stats = ref.watch(dashboardStatsProvider);
    final permissions =
        ref.watch(permissionsProvider).value ?? const PermissionsState();
    final minimumFare = settings?.minimumFare ?? 50;
    // Read the native gate only while the switch is ON (it polls).
    final autoAccept = autoAcceptState(
      platformAuthorized: kPlatformAcceptanceAuthorized,
      entitled:
          settings?.automaticAcceptanceEnabled == true &&
          ref.watch(nativeEntitlementProvider).value?.valid == true,
    );
    // SB1: fail closed — ON only after native confirms it this session.
    final display = autoAcceptDisplay(
      storedOn: settings?.automaticAcceptanceEnabled,
      nativeSynced: monitoring.lastSyncAt != null,
      nativeOn: monitoring.nativeAutoAcceptEnabled,
    );
    // Without platform authorization native is always OFF; the stored choice
    // still gets the existing "execution BLOCKED" banner (never claims ON).
    final showAutoAcceptBanner =
        settings?.automaticAcceptanceEnabled == true &&
        (!kPlatformAcceptanceAuthorized || display != AutoAcceptDisplay.off);
    final platforms = settings?.enabledPlatforms ?? {};
    final fastTapMessage =
        showAutoAcceptBanner && autoAccept == AutoAcceptState.active
        ? fastTapWarning(
            ref.watch(fastTapLinkProvider).value,
            usesOlaOrUber:
                platforms.contains(RidePlatform.ola) ||
                platforms.contains(RidePlatform.uber),
          )
        : null;

    return Scaffold(
      body: SafeArea(
        bottom: false,
        child: RefreshIndicator(
          onRefresh: () async {
            await ref.read(monitoringProvider.notifier).syncNow();
            await ref.read(offersProvider.notifier).refresh();
            await ref.read(permissionsProvider.notifier).refresh();
          },
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(20, 18, 20, 112),
            children: [
              Row(
                children: [
                  const BrandLockup(),
                  const Spacer(),
                  _RoundIconButton(
                    icon: Icons.tune_rounded,
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => const SettingsPage(),
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 22),
              _StatusHero(
                minimumFare: minimumFare,
                platforms: platforms,
                monitoringStatus: monitoring.status,
                capability: monitoring.capability,
                message: monitoring.message,
              ),
              // Owner request 2026-12-22: subscription time left, always visible.
              const SizedBox(height: 12),
              const SubscriptionDashboardCard(),
              if (monitoring.upiProtectionActive) ...[
                const SizedBox(height: 12),
                InfoBanner(
                  icon: Icons.verified_user_rounded,
                  color: AppColors.neon,
                  message:
                      'UPI protection is active. Overlay and offer capture are paused. Resume only when you are done with payments.',
                  actionLabel: 'MANAGE',
                  onAction: () => _open(context, const UpiSafetyPage()),
                ),
              ],
              if (showAutoAcceptBanner) ...[
                const SizedBox(height: 12),
                InfoBanner(
                  icon: Icons.bolt_rounded,
                  color:
                      autoAccept == AutoAcceptState.active &&
                          display == AutoAcceptDisplay.on
                      ? AppColors.danger
                      : AppColors.warning,
                  // Never claim acceptance while execution is blocked
                  // (platform authorization or no verified subscription).
                  message:
                      kPlatformAcceptanceAuthorized &&
                          display == AutoAcceptDisplay.checking
                      ? autoAcceptCheckingMessage
                      : autoAcceptBannerMessage(autoAccept),
                  actionLabel: 'TURN OFF',
                  onAction: () async {
                    await ref
                        .read(settingsProvider.notifier)
                        .setAutomaticAcceptanceEnabled(false);
                  },
                ),
              ],
              if (fastTapMessage != null) ...[
                const SizedBox(height: 12),
                InfoBanner(
                  key: const Key('dashboard-fast-tap-warning'),
                  icon: Icons.touch_app_outlined,
                  color: AppColors.warning,
                  message: fastTapMessage,
                  actionLabel: 'CONNECT',
                  onAction: () => _open(context, const FastTapPage()),
                ),
              ],
              if (!permissions.accessibilityEnabled) ...[
                const SizedBox(height: 12),
                InfoBanner(
                  icon: Icons.accessibility_new_rounded,
                  color: AppColors.warning,
                  message:
                      'Accessibility service is off. ShyBlack cannot read offer screens until it is enabled.',
                  actionLabel: 'SET UP',
                  onAction: () => _open(context, const PermissionsPage()),
                ),
              ],
              if (monitoring.status == MonitoringStatus.error) ...[
                const SizedBox(height: 12),
                InfoBanner(
                  icon: Icons.error_outline_rounded,
                  color: AppColors.danger,
                  message: monitoring.message,
                  actionLabel: 'FIX',
                  onAction: () => _open(context, const PermissionsPage()),
                ),
              ],
              const SizedBox(height: 22),
              const SectionHeader(
                title: 'Today at a glance',
                subtitle: 'All detections stay on this device',
              ),
              const SizedBox(height: 12),
              _StatsGrid(stats: stats),
              const SizedBox(height: 24),
              const SectionHeader(
                title: 'Control centre',
                subtitle: 'Configure once, then monitor from anywhere',
              ),
              const SizedBox(height: 12),
              ShyCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    _ActionTile(
                      icon: Icons.currency_rupee_rounded,
                      title: 'Fare settings',
                      subtitle:
                          'Minimum ${settings?.minimumFareLabel ?? '₹50'}',
                      onTap: () => _open(context, const FareSettingsPage()),
                    ),
                    const _TileDivider(),
                    _ActionTile(
                      icon: Icons.apps_rounded,
                      title: 'Platform selection',
                      subtitle: platforms.isEmpty
                          ? 'No platforms selected'
                          : platforms
                                .map((platform) => platform.label)
                                .join(' • '),
                      onTap: () =>
                          _open(context, const PlatformSelectionPage()),
                    ),
                    const _TileDivider(),
                    _ActionTile(
                      icon: Icons.verified_user_outlined,
                      title: 'Permissions',
                      subtitle: permissions.accessibilityEnabled
                          ? 'Accessibility ready'
                          : 'Action required',
                      trailingColor: permissions.accessibilityEnabled
                          ? AppColors.neon
                          : AppColors.warning,
                      onTap: () => _open(context, const PermissionsPage()),
                    ),
                    const _TileDivider(),
                    _ActionTile(
                      icon: Icons.sensors_rounded,
                      title: 'Monitoring',
                      subtitle: monitoring.status.label,
                      trailingColor: monitoring.isRunning
                          ? AppColors.neon
                          : AppColors.textMuted,
                      onTap: () => _open(context, const MonitoringPage()),
                    ),
                    const _TileDivider(),
                    if (ref.watch(guideVisibleProvider)) ...[
                      _ActionTile(
                        key: const Key('dashboard-user-guide'),
                        icon: Icons.menu_book_rounded,
                        title: 'User guide',
                        subtitle: 'How every option works, with pictures',
                        onTap: () => _open(context, const UserGuidePage()),
                      ),
                      const _TileDivider(),
                    ],
                    _ActionTile(
                      icon: Icons.science_outlined,
                      title: 'Detection lab',
                      subtitle: 'Validate OCR on sample offer screens',
                      onTap: () => _open(context, const DetectionLabPage()),
                    ),
                    const _TileDivider(),
                    _ActionTile(
                      icon: Icons.monitor_heart_outlined,
                      title: 'Diagnostics',
                      subtitle: 'Live events, timings and decision reasons',
                      onTap: () => _open(context, const DiagnosticsPage()),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 18),
              ShyCard(
                borderColor: AppColors.neon.withValues(alpha: 0.18),
                child: Row(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Container(
                      width: 40,
                      height: 40,
                      decoration: BoxDecoration(
                        color: AppColors.neon.withValues(alpha: 0.1),
                        borderRadius: BorderRadius.circular(12),
                      ),
                      child: const Icon(
                        Icons.shield_outlined,
                        color: AppColors.neon,
                        size: 20,
                      ),
                    ),
                    const SizedBox(width: 13),
                    const Expanded(
                      child: Column(
                        crossAxisAlignment: CrossAxisAlignment.start,
                        children: [
                          Text(
                            'Private by design',
                            style: TextStyle(
                              fontSize: 13,
                              fontWeight: FontWeight.w800,
                            ),
                          ),
                          SizedBox(height: 4),
                          Text(
                            Disclosures.dataHandling,
                            style: TextStyle(
                              fontSize: 11.5,
                              height: 1.45,
                              color: AppColors.textMuted,
                            ),
                          ),
                        ],
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 16),
              const Center(
                child: Text(
                  'SHYBLACK • SMART RIDE ACCEPTER • v1.0.0',
                  style: TextStyle(
                    fontSize: 9,
                    letterSpacing: 1.5,
                    fontWeight: FontWeight.w700,
                    color: AppColors.textMuted,
                  ),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  void _open(BuildContext context, Widget page) {
    Navigator.of(context).push(MaterialPageRoute<void>(builder: (_) => page));
  }
}

class _StatusHero extends StatelessWidget {
  const _StatusHero({
    required this.minimumFare,
    required this.platforms,
    required this.monitoringStatus,
    required this.message,
    this.capability = MonitoringCapability.unknown,
  });

  final double minimumFare;
  final Set<RidePlatform> platforms;
  final MonitoringStatus monitoringStatus;
  final MonitoringCapability capability;
  final String message;

  @override
  Widget build(BuildContext context) {
    final running = MonitoringState(
      status: monitoringStatus,
      capability: capability,
    ).isFullyActive;
    return ShyCard(
      padding: const EdgeInsets.all(20),
      gradient: const LinearGradient(
        begin: Alignment.topLeft,
        end: Alignment.bottomRight,
        colors: [Color(0xFF122018), AppColors.card],
      ),
      borderColor: running
          ? AppColors.neon.withValues(alpha: 0.4)
          : AppColors.border,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              StatusPill(status: monitoringStatus, capability: capability),
              const Spacer(),
              const Icon(
                Icons.lock_outline_rounded,
                size: 15,
                color: AppColors.textMuted,
              ),
              const SizedBox(width: 5),
              const Text(
                'ON-DEVICE',
                style: TextStyle(
                  fontSize: 9,
                  fontWeight: FontWeight.w800,
                  letterSpacing: 1,
                  color: AppColors.textMuted,
                ),
              ),
            ],
          ),
          const SizedBox(height: 18),
          Row(
            crossAxisAlignment: CrossAxisAlignment.end,
            children: [
              Text(
                minimumFare == minimumFare.roundToDouble()
                    ? '₹${minimumFare.toStringAsFixed(0)}'
                    : '₹${minimumFare.toStringAsFixed(2)}',
                style: const TextStyle(
                  fontSize: 46,
                  height: 0.95,
                  fontWeight: FontWeight.w900,
                  letterSpacing: -2.5,
                  color: AppColors.textPrimary,
                ),
              ),
              const Padding(
                padding: EdgeInsets.only(left: 9, bottom: 5),
                child: Text(
                  'MINIMUM FARE',
                  style: TextStyle(
                    fontSize: 9.5,
                    fontWeight: FontWeight.w800,
                    letterSpacing: 1.2,
                    color: AppColors.neon,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 7),
          Text(
            message,
            style: const TextStyle(
              fontSize: 11.5,
              height: 1.4,
              color: AppColors.textMuted,
            ),
          ),
          const SizedBox(height: 14),
          Wrap(
            spacing: 7,
            runSpacing: 7,
            children: [
              for (final platform in platforms)
                PlatformChip(platform: platform),
            ],
          ),
          const SizedBox(height: 18),
          const MonitoringControlBar(),
        ],
      ),
    );
  }
}

class _StatsGrid extends StatelessWidget {
  const _StatsGrid({required this.stats});

  final DashboardStats stats;

  @override
  Widget build(BuildContext context) {
    return GridView.count(
      crossAxisCount: 2,
      shrinkWrap: true,
      physics: const NeverScrollableScrollPhysics(),
      mainAxisSpacing: 10,
      crossAxisSpacing: 10,
      childAspectRatio: 1.45,
      children: [
        StatCard(
          label: 'Detected',
          value: '${stats.detected}',
          icon: Icons.radar_rounded,
          accent: AppColors.info,
          caption: '${stats.eligible} met your rules',
        ),
        StatCard(
          label: 'Rejected',
          value: '${stats.declined}',
          icon: Icons.block_rounded,
          accent: AppColors.textSecondary,
          caption:
              '${stats.ignored} below minimum • '
              '${stats.rejected} too far or unclear',
        ),
        StatCard(
          label: 'Eligible',
          value: '${stats.eligible}',
          icon: Icons.check_circle_outline_rounded,
          accent: AppColors.neon,
          // Phase 1: eligible means the fare checks passed, nothing more.
          caption:
              '${stats.notified} notified • '
              '${stats.notificationFailed} not delivered — not acceptance',
        ),
        StatCard(
          label: 'Tap sent',
          value: '${stats.tapSent}',
          icon: Icons.touch_app_outlined,
          accent: AppColors.textSecondary,
          caption: kPlatformAcceptanceAuthorized
              ? '${stats.actionBlocked} blocked • '
                    '${stats.resultUnknown} result unknown'
              : '${stats.complianceBlocked} withheld — auto-accept '
                    'unavailable, authorization required',
        ),
        StatCard(
          label: 'Accepted',
          value: '${stats.accepted}',
          icon: Icons.task_alt_rounded,
          accent: AppColors.warning,
          // L7: no platform-branded verification claim; only the ride
          // app's own screen, read by native verification, counts here.
          caption: 'Confirmed by the ride app',
        ),
        StatCard(
          label: 'Result unknown',
          value: '${stats.resultUnknown}',
          icon: Icons.help_outline_rounded,
          accent: AppColors.textSecondary,
          caption: 'Tapped, but the ride app did not confirm',
        ),
      ],
    );
  }
}

class _ActionTile extends StatelessWidget {
  const _ActionTile({
    super.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
    this.trailingColor = AppColors.textMuted,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;
  final Color trailingColor;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
        child: Row(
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
            const SizedBox(width: 13),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: const TextStyle(
                      fontSize: 13,
                      fontWeight: FontWeight.w700,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    subtitle,
                    maxLines: 1,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(
                      fontSize: 10.5,
                      color: AppColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
            const SizedBox(width: 8),
            Container(
              width: 7,
              height: 7,
              decoration: BoxDecoration(
                color: trailingColor,
                shape: BoxShape.circle,
              ),
            ),
            const SizedBox(width: 7),
            const Icon(
              Icons.chevron_right_rounded,
              size: 19,
              color: AppColors.textMuted,
            ),
          ],
        ),
      ),
    );
  }
}

class _TileDivider extends StatelessWidget {
  const _TileDivider();

  @override
  Widget build(BuildContext context) {
    return const Divider(height: 1, indent: 67, color: AppColors.border);
  }
}

class _RoundIconButton extends StatelessWidget {
  const _RoundIconButton({required this.icon, required this.onTap});

  final IconData icon;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return Material(
      color: AppColors.card,
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.circular(13),
        side: const BorderSide(color: AppColors.border),
      ),
      child: InkWell(
        onTap: onTap,
        borderRadius: BorderRadius.circular(13),
        child: Padding(
          padding: const EdgeInsets.all(10),
          child: Icon(icon, size: 20, color: AppColors.textSecondary),
        ),
      ),
    );
  }
}
