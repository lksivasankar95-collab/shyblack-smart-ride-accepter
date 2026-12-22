import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/services/native_bridge.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../admin/admin_users_page.dart';
import '../auth/account_card.dart';
import '../action_capabilities/action_capabilities_page.dart';
import '../background_reliability/background_reliability_page.dart';
import '../auto_reject/auto_reject_page.dart';
import '../fast_tap/fast_tap_page.dart';
import '../multi_clicker/multi_clicker_page.dart';
import '../diagnostics/diagnostics_page.dart';
import '../fare_settings/fare_settings_page.dart';
import '../permissions/permissions_page.dart';
import '../pickup_distance/pickup_distance_settings_page.dart';
import '../platform_rules/platform_rules_page.dart';
import '../subscription/auto_accept_state.dart';
import '../subscription/entitlement_bridge.dart';
import '../subscription/policy_page.dart';
import '../subscription/subscription_page.dart';
import '../subscription/subscription_controller.dart';
import '../upi_safety/upi_safety_page.dart';
import '../user_guide/user_guide_page.dart';
import 'accept_delay_tile.dart';
import 'official_links_card.dart';
import '../../core/compliance.dart';

class SettingsPage extends ConsumerWidget {
  const SettingsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settingsAsync = ref.watch(settingsProvider);
    final permissions = ref.watch(permissionsProvider).value;
    final entitled = ref.watch(nativeEntitlementProvider).value?.valid == true;
    // Display only: the server re-checks role + claim on every admin call.
    final isAdmin =
        ref.watch(subscriptionStatusProvider).value?.isAdmin == true;

    return Scaffold(
      appBar: AppBar(title: const Text('Settings')),
      body: SafeArea(
        top: false,
        child: settingsAsync.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => EmptyState(
            icon: Icons.error_outline_rounded,
            title: 'Settings unavailable',
            message: '$error',
          ),
          data: (settings) => ListView(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
            children: [
              const ScreenTitle(
                title: 'App settings',
                subtitle:
                    'Control alerts, overlays and local data. Fare rules stay in ShyBlack.',
              ),
              const SizedBox(height: 20),
              const AccountCard(),
              ShyCard(
                padding: EdgeInsets.zero,
                child: _NavTile(
                  key: const Key('user-guide-entry'),
                  icon: Icons.menu_book_rounded,
                  title: 'User guide',
                  subtitle:
                      'Every option explained: setup, rules, statuses, troubleshooting',
                  accent: AppColors.neon,
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => const UserGuidePage(),
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 22),
              const SectionHeader(title: 'Preferences'),
              const SizedBox(height: 10),
              ShyCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    _SwitchTile(
                      icon: Icons.notifications_active_outlined,
                      title: 'Eligible offer alerts',
                      subtitle:
                          'One alert per eligible offer, with an Open-app '
                          'button. Delivery is shown in History.',
                      value: settings.notificationsEnabled,
                      onChanged: (value) => ref
                          .read(settingsProvider.notifier)
                          .setNotificationsEnabled(value),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _SwitchTile(
                      icon: Icons.picture_in_picture_alt_rounded,
                      title: 'Floating control panel',
                      subtitle: permissions?.overlayGranted == true
                          ? 'Draggable START / PAUSE / STOP controls'
                          : 'Requires “Display over other apps” permission',
                      value: settings.overlayEnabled,
                      onChanged: (value) => ref
                          .read(settingsProvider.notifier)
                          .setOverlayEnabled(value),
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 22),
              const SectionHeader(title: 'Subscription'),
              const SizedBox(height: 10),
              ShyCard(
                padding: EdgeInsets.zero,
                child: _NavTile(
                  icon: Icons.workspace_premium_rounded,
                  title: 'ShyBlack subscription',
                  subtitle: '₹69 for 24 hours · UPI AutoPay or pay once',
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => const SubscriptionPage(),
                    ),
                  ),
                ),
              ),
              if (isAdmin) ...[
                const SizedBox(height: 12),
                ShyCard(
                  padding: EdgeInsets.zero,
                  child: _NavTile(
                    key: const Key('admin-users-entry'),
                    icon: Icons.admin_panel_settings_rounded,
                    title: 'User management (admin)',
                    subtitle: 'Roles · admins pay in Razorpay TEST mode',
                    accent: AppColors.neon,
                    onTap: () => Navigator.of(context).push(
                      MaterialPageRoute<void>(
                        builder: (_) => const AdminUsersPage(),
                      ),
                    ),
                  ),
                ),
              ],
              const SizedBox(height: 22),
              const SectionHeader(title: 'Detection & safety'),
              const SizedBox(height: 10),
              ShyCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    _NavTile(
                      icon: Icons.currency_rupee_rounded,
                      title: 'Minimum fare',
                      subtitle: settings.minimumFareLabel,
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const FareSettingsPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.near_me_outlined,
                      title: 'Pickup distance',
                      subtitle: settings.maxPickupDistanceLabel,
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const PickupDistanceSettingsPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      key: const Key('platform-rules'),
                      icon: Icons.tune_rounded,
                      title: 'Rules per platform',
                      subtitle:
                          'Own minimum fare and pickup km for Rapido, Uber, Ola',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const PlatformRulesPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.monitor_heart_outlined,
                      title: 'Diagnostics',
                      subtitle:
                          'Last event, fare, decision, timings and errors',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const DiagnosticsPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.battery_charging_full_outlined,
                      title: 'Background reliability',
                      subtitle:
                          'Battery optimization, standby bucket and recent app exits',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const BackgroundReliabilityPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.verified_user_outlined,
                      title: 'Action providers',
                      subtitle:
                          'How ShyBlack taps on this phone; manual-only mode',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const ActionCapabilitiesPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.touch_app_outlined,
                      title: 'Multi-clicker',
                      subtitle:
                          'Tap one dragged or typed position repeatedly while monitoring runs',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const MultiClickerPage(),
                        ),
                      ),
                    ),
                    _NavTile(
                      icon: Icons.bolt_outlined,
                      title: 'Fast tap (Premium)',
                      subtitle:
                          'Fast tap helper and Wireless ADB, each with its own switch',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const FastTapPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.block_outlined,
                      title: 'Auto reject (Premium)',
                      subtitle:
                          'Reject offers that fail your fare or pickup filters',
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const AutoRejectPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    const _InfoTile(
                      icon: Icons.shield_outlined,
                      title: 'Fail-closed detection',
                      subtitle:
                          'Unreadable, missing or ambiguous fares are rejected',
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    _NavTile(
                      icon: Icons.account_balance_wallet_outlined,
                      title: 'UPI & banking safety',
                      subtitle: settings.upiProtectionEnabled
                          ? 'Safe pause for ${settings.securePackageCount} protected app(s)'
                          : 'Automatic safe pause is disabled',
                      accent: settings.upiProtectionEnabled
                          ? AppColors.neon
                          : AppColors.warning,
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => const UpiSafetyPage(),
                        ),
                      ),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    const _InfoTile(
                      icon: Icons.percent_rounded,
                      title: 'Confidence threshold',
                      subtitle: '60% minimum detection confidence',
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    // Production auto accept: OFF by default, enabled only
                    // through this confirmed dialog (safety invariant).
                    // The original flag (automatic_acceptance_enabled),
                    // editable. Without platform authorization execution
                    // stays BLOCKED natively and the subtitle says so.
                    _SwitchTile(
                      key: const Key('automatic-acceptance'),
                      icon: Icons.bolt_rounded,
                      title: 'Automatic acceptance',
                      subtitle: switch (autoAcceptState(
                        platformAuthorized: kPlatformAcceptanceAuthorized,
                        entitled: entitled,
                      )) {
                        AutoAcceptState.blockedByPlatform =>
                          'Switch ${settings.automaticAcceptanceEnabled ? 'ON' : 'OFF'} · '
                              'Execution BLOCKED: platform authorization required',
                        AutoAcceptState.blockedBySubscription
                            when settings.automaticAcceptanceEnabled =>
                          'Switch ON · Blocked — subscription verification required',
                        _ => 'Accept eligible offers automatically',
                      },
                      value: settings.automaticAcceptanceEnabled,
                      onChanged: (value) async {
                        if (!value) {
                          await ref
                              .read(settingsProvider.notifier)
                              .setAutomaticAcceptanceEnabled(false);
                          return;
                        }
                        // Turning ON needs a server-verified subscription,
                        // as checked by the native gate that also guards
                        // every tap. Turning OFF is always allowed.
                        // 2026-12-17: the signed token lives 60 s and is
                        // renewed in the background only while auto accept
                        // is ON, so fetch a fresh one before checking
                        // ("paid but not synced"). A failed fetch leaves
                        // the gate as it was (fail closed).
                        try {
                          await ref
                              .read(subscriptionStatusProvider.notifier)
                              .refresh();
                        } catch (_) {}
                        final entitlement = await ref
                            .read(entitlementBridgeProvider)
                            .getStatus();
                        if (!entitlement.valid) {
                          if (!context.mounted) return;
                          final open = await showDialog<bool>(
                            context: context,
                            builder: (dialogContext) => AlertDialog(
                              title: const Text('Subscription required'),
                              content: const Text(
                                'Automatic acceptance needs an active ₹69 / '
                                '24-hour ShyBlack subscription, verified by '
                                'our server. It stays off until then.',
                              ),
                              actions: [
                                TextButton(
                                  onPressed: () =>
                                      Navigator.of(dialogContext).pop(false),
                                  child: const Text('NOT NOW'),
                                ),
                                FilledButton(
                                  onPressed: () =>
                                      Navigator.of(dialogContext).pop(true),
                                  child: const Text('VIEW SUBSCRIPTION'),
                                ),
                              ],
                            ),
                          );
                          if (open == true && context.mounted) {
                            await Navigator.of(context).push(
                              MaterialPageRoute<void>(
                                builder: (_) => const SubscriptionPage(),
                              ),
                            );
                          }
                          return;
                        }
                        if (!context.mounted) return;
                        final confirmed = await showDialog<bool>(
                          context: context,
                          builder: (dialogContext) => AlertDialog(
                            title: const Text('Enable automatic acceptance?'),
                            content: const Text(
                              kPlatformAcceptanceAuthorized
                                  ? 'ShyBlack will tap Accept, Match or Confirm on '
                                        'eligible Rapido, Uber and Ola offers without '
                                        'asking you. Uber has ignored these taps so far, '
                                        'so check Uber offers yourself. Offers below your '
                                        'minimum fare, '
                                        'beyond your pickup limit, or with an unreadable '
                                        'pickup distance are never accepted. Ride '
                                        'platforms may not permit automated acceptance '
                                        'and could restrict your account. You can turn '
                                        'this off at any time.'
                                  : 'Your choice is saved, but no ride platform has '
                                        'authorized automated acceptance, so execution '
                                        'stays BLOCKED: ShyBlack will not tap Accept, '
                                        'Match or Confirm. Keep accepting offers '
                                        'yourself from the notification.',
                            ),
                            actions: [
                              TextButton(
                                onPressed: () =>
                                    Navigator.of(dialogContext).pop(false),
                                child: const Text('CANCEL'),
                              ),
                              FilledButton(
                                onPressed: () =>
                                    Navigator.of(dialogContext).pop(true),
                                child: const Text('ENABLE'),
                              ),
                            ],
                          ),
                        );
                        if (confirmed != true) return;
                        await ref
                            .read(nativeBridgeProvider)
                            .armAutomaticAcceptance();
                        await ref
                            .read(settingsProvider.notifier)
                            .setAutomaticAcceptanceEnabled(true);
                      },
                    ),
                    if (settings.automaticAcceptanceEnabled)
                      const AcceptDelayTile(key: Key('accept-delay-tile')),
                  ],
                ),
              ),
              const SizedBox(height: 22),
              const SectionHeader(title: 'Permissions'),
              const SizedBox(height: 10),
              ShyCard(
                padding: EdgeInsets.zero,
                child: _NavTile(
                  icon: Icons.verified_user_outlined,
                  title: 'Access, overlay & alerts',
                  subtitle: permissions?.readyForMonitoring == true
                      ? 'Accessibility ready'
                      : 'Action required',
                  accent: permissions?.readyForMonitoring == true
                      ? AppColors.neon
                      : AppColors.warning,
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => const PermissionsPage(),
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 22),
              const SectionHeader(title: 'Data & privacy'),
              const SizedBox(height: 10),
              ShyCard(
                padding: EdgeInsets.zero,
                child: Column(
                  children: [
                    _NavTile(
                      icon: Icons.delete_sweep_outlined,
                      title: 'Clear ride history',
                      subtitle:
                          'Remove all locally stored detections and confirmations',
                      accent: AppColors.danger,
                      onTap: () => _confirmClear(context, ref),
                    ),
                    const Divider(
                      height: 1,
                      indent: 62,
                      color: AppColors.border,
                    ),
                    const _InfoTile(
                      icon: Icons.cloud_off_outlined,
                      title: 'Local-only storage',
                      subtitle: Disclosures.localStorage,
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 22),
              const SectionHeader(title: 'About'),
              const SizedBox(height: 10),
              ShyCard(
                padding: EdgeInsets.zero,
                child: _NavTile(
                  key: const Key('official-telegram'),
                  icon: Icons.send_rounded,
                  title: 'Official Telegram',
                  subtitle: 'All new ShyBlack updates are posted here',
                  accent: AppColors.neon,
                  onTap: () async {
                    final opened = await ref
                        .read(nativeBridgeProvider)
                        .openOfficialTelegram();
                    if (!opened && context.mounted) {
                      ScaffoldMessenger.of(context).showSnackBar(
                        const SnackBar(
                          content: Text(
                            'Could not open Telegram: ${NativeBridge.officialTelegramUrl}',
                          ),
                        ),
                      );
                    }
                  },
                ),
              ),
              const SizedBox(height: 12),
              const OfficialLinksCard(),
              const SizedBox(height: 12),
              ShyCard(
                padding: EdgeInsets.zero,
                child: _NavTile(
                  key: const Key('third-party-disclaimer'),
                  icon: Icons.gavel_outlined,
                  title: 'Third-party platform disclaimer',
                  subtitle:
                      'Not affiliated with Uber, Ola or Rapido. Only the platform can confirm an acceptance.',
                  onTap: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) =>
                          const PolicyPage(policy: Policy.disclaimer),
                    ),
                  ),
                ),
              ),
              const SizedBox(height: 12),
              ShyCard(
                child: Column(
                  children: [
                    const Row(
                      children: [
                        BrandMark(size: 46),
                        SizedBox(width: 13),
                        Expanded(
                          child: Column(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              Text(
                                'SHYBLACK',
                                style: TextStyle(
                                  fontSize: 15,
                                  fontWeight: FontWeight.w900,
                                  letterSpacing: 2,
                                ),
                              ),
                              SizedBox(height: 2),
                              Text(
                                'SMART RIDE ACCEPTER',
                                style: TextStyle(
                                  fontSize: 8.5,
                                  fontWeight: FontWeight.w800,
                                  letterSpacing: 1.5,
                                  color: AppColors.neon,
                                ),
                              ),
                            ],
                          ),
                        ),
                        _VersionLabel(),
                      ],
                    ),
                    const SizedBox(height: 16),
                    const Divider(height: 1, color: AppColors.border),
                    const SizedBox(height: 14),
                    const Text(
                      Disclosures.about,
                      style: TextStyle(
                        fontSize: 11,
                        height: 1.5,
                        color: AppColors.textMuted,
                      ),
                    ),
                    const SizedBox(height: 12),
                    SizedBox(
                      width: double.infinity,
                      height: 42,
                      child: OutlinedButton(
                        onPressed: () => showLicensePage(
                          context: context,
                          applicationName: 'ShyBlack Smart Ride Accepter',
                          applicationVersion:
                              ref.read(installedVersionProvider).value ?? '',
                        ),
                        style: OutlinedButton.styleFrom(
                          minimumSize: const Size(0, 42),
                        ),
                        child: const Text(
                          'Open source licences',
                          style: TextStyle(
                            fontSize: 12,
                            fontWeight: FontWeight.w700,
                          ),
                        ),
                      ),
                    ),
                  ],
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }

  Future<void> _confirmClear(BuildContext context, WidgetRef ref) async {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: const BorderSide(color: AppColors.border),
        ),
        title: const Text('Clear ride history?'),
        content: const Text(
          'This permanently deletes all locally stored detections and driver confirmations. Your fare settings and platform selection are kept.',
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
            child: const Text('Clear'),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    await ref.read(offersProvider.notifier).clearHistory();
    if (!context.mounted) return;
    ScaffoldMessenger.of(
      context,
    ).showSnackBar(const SnackBar(content: Text('Ride history cleared.')));
  }
}

class _SwitchTile extends StatelessWidget {
  const _SwitchTile({
    super.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.value,
    required this.onChanged,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final bool value;

  /// Null disables the switch (e.g. automatic acceptance in this build).
  final ValueChanged<bool>? onChanged;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 11),
      child: Row(
        children: [
          Icon(icon, size: 20, color: AppColors.textSecondary),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    fontSize: 12.5,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  subtitle,
                  style: const TextStyle(
                    fontSize: 10,
                    color: AppColors.textMuted,
                    height: 1.3,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          Switch(value: value, onChanged: onChanged),
        ],
      ),
    );
  }
}

/// Installed version next to the brand mark (was a hard-coded "v1.0.0").
class _VersionLabel extends ConsumerWidget {
  const _VersionLabel();

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final v = ref.watch(installedVersionProvider).value;
    return Text(
      v == null ? '' : 'v$v',
      style: const TextStyle(
        fontSize: 11,
        fontWeight: FontWeight.w700,
        color: AppColors.textMuted,
      ),
    );
  }
}

class _NavTile extends StatelessWidget {
  const _NavTile({
    super.key,
    required this.icon,
    required this.title,
    required this.subtitle,
    required this.onTap,
    this.accent,
  });

  final IconData icon;
  final String title;
  final String subtitle;
  final VoidCallback onTap;
  final Color? accent;

  @override
  Widget build(BuildContext context) {
    return InkWell(
      onTap: onTap,
      child: Padding(
        padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
        child: Row(
          children: [
            Icon(icon, size: 20, color: accent ?? AppColors.textSecondary),
            const SizedBox(width: 14),
            Expanded(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    title,
                    style: TextStyle(
                      fontSize: 12.5,
                      fontWeight: FontWeight.w700,
                      color: accent == AppColors.danger
                          ? AppColors.danger
                          : AppColors.textPrimary,
                    ),
                  ),
                  const SizedBox(height: 2),
                  Text(
                    subtitle,
                    style: const TextStyle(
                      fontSize: 10,
                      color: AppColors.textMuted,
                      height: 1.3,
                    ),
                  ),
                ],
              ),
            ),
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

class _InfoTile extends StatelessWidget {
  const _InfoTile({
    required this.icon,
    required this.title,
    required this.subtitle,
  });

  final IconData icon;
  final String title;
  final String subtitle;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 14),
      child: Row(
        children: [
          Icon(icon, size: 20, color: AppColors.textSecondary),
          const SizedBox(width: 14),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    fontSize: 12.5,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 2),
                Text(
                  subtitle,
                  style: const TextStyle(
                    fontSize: 10,
                    color: AppColors.textMuted,
                    height: 1.3,
                  ),
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}
