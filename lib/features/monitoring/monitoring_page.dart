import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/monitoring_state.dart';
import '../../domain/entities/permissions_state.dart';
import '../../domain/entities/ride_offer.dart';
import '../../domain/entities/ride_platform.dart';
import '../permissions/permissions_page.dart';
import '../ride_history/ride_history_page.dart';
import 'monitoring_controls.dart';
import '../../core/compliance.dart';
import '../../domain/entities/offer_outcome.dart';

class MonitoringPage extends ConsumerWidget {
  const MonitoringPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final monitoring = ref.watch(monitoringProvider);
    final permissions =
        ref.watch(permissionsProvider).value ?? const PermissionsState();
    final offers = ref.watch(offersProvider).value ?? const <RideOffer>[];
    final recent = offers.take(5).toList();

    return Scaffold(
      appBar: AppBar(
        title: const Text('Monitoring'),
        actions: [
          IconButton(
            tooltip: 'Permissions',
            onPressed: () => Navigator.of(context).push(
              MaterialPageRoute<void>(builder: (_) => const PermissionsPage()),
            ),
            icon: const Icon(Icons.verified_user_outlined),
          ),
          const SizedBox(width: 4),
        ],
      ),
      body: SafeArea(
        top: false,
        child: RefreshIndicator(
          onRefresh: () => ref.read(monitoringProvider.notifier).syncNow(),
          child: ListView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 32),
            children: [
              ShyCard(
                padding: const EdgeInsets.all(20),
                gradient: LinearGradient(
                  begin: Alignment.topLeft,
                  end: Alignment.bottomRight,
                  colors: monitoring.isRunning
                      ? const [Color(0xFF12241A), AppColors.card]
                      : const [Color(0xFF171711), AppColors.card],
                ),
                borderColor: monitoring.isRunning
                    ? AppColors.neon.withValues(alpha: 0.4)
                    : AppColors.border,
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Row(
                      children: [
                        StatusPill(
                          status: monitoring.status,
                          capability: monitoring.capability,
                        ),
                        const Spacer(),
                        if (monitoring.overlayVisible) ...[
                          const Icon(
                            Icons.picture_in_picture_alt_rounded,
                            size: 14,
                            color: AppColors.neon,
                          ),
                          const SizedBox(width: 5),
                          const Text(
                            'FLOATING PANEL',
                            style: TextStyle(
                              fontSize: 8,
                              letterSpacing: 0.8,
                              fontWeight: FontWeight.w800,
                              color: AppColors.neon,
                            ),
                          ),
                        ],
                      ],
                    ),
                    const SizedBox(height: 18),
                    Text(
                      monitoring.status.label,
                      style: const TextStyle(
                        fontSize: 32,
                        height: 1,
                        fontWeight: FontWeight.w900,
                        letterSpacing: -1.4,
                      ),
                    ),
                    const SizedBox(height: 7),
                    Text(
                      monitoring.message,
                      style: const TextStyle(
                        fontSize: 11.5,
                        height: 1.45,
                        color: AppColors.textMuted,
                      ),
                    ),
                    const SizedBox(height: 16),
                    Row(
                      children: [
                        Expanded(
                          child: _MiniStat(
                            label: 'MINIMUM',
                            value:
                                monitoring.minimumFare ==
                                    monitoring.minimumFare.roundToDouble()
                                ? '₹${monitoring.minimumFare.toStringAsFixed(0)}'
                                : '₹${monitoring.minimumFare.toStringAsFixed(2)}',
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: _MiniStat(
                            label: 'PLATFORMS',
                            value:
                                '${monitoring.enabledPlatforms.length} active',
                          ),
                        ),
                        const SizedBox(width: 10),
                        Expanded(
                          child: _MiniStat(
                            label: 'LAST SYNC',
                            value: monitoring.lastSyncAt == null
                                ? '—'
                                : DateFormat(
                                    'hh:mm:ss',
                                  ).format(monitoring.lastSyncAt!),
                          ),
                        ),
                      ],
                    ),
                    const SizedBox(height: 18),
                    const MonitoringControlBar(),
                  ],
                ),
              ),
              if (!permissions.accessibilityEnabled) ...[
                const SizedBox(height: 12),
                InfoBanner(
                  icon: Icons.accessibility_new_rounded,
                  color: AppColors.warning,
                  message:
                      'Accessibility service is off. Enable it to let ShyBlack read offer screens.',
                  actionLabel: 'OPEN',
                  onAction: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => const PermissionsPage(),
                    ),
                  ),
                ),
              ],
              const SizedBox(height: 14),
              const InfoBanner(
                icon: Icons.pan_tool_alt_outlined,
                color: AppColors.info,
                message: Disclosures.manualAcceptance,
              ),
              const SizedBox(height: 22),
              SectionHeader(
                title: 'Recent detections',
                subtitle: 'Latest offers processed on this device',
                trailing: TextButton(
                  onPressed: () => Navigator.of(context).push(
                    MaterialPageRoute<void>(
                      builder: (_) => const RideHistoryPage(),
                    ),
                  ),
                  child: const Text('View all'),
                ),
              ),
              const SizedBox(height: 8),
              if (recent.isEmpty)
                const ShyCard(
                  child: EmptyState(
                    icon: Icons.radar_rounded,
                    title: 'Waiting for offers',
                    message:
                        'Open an enabled ride app while monitoring is running. Detected offers will appear here.',
                  ),
                )
              else
                for (final offer in recent) ...[
                  _RecentOffer(offer: offer),
                  const SizedBox(height: 8),
                ],
              const SizedBox(height: 16),
              const SectionHeader(title: 'How monitoring works'),
              const SizedBox(height: 10),
              const ShyCard(
                padding: EdgeInsets.symmetric(horizontal: 16, vertical: 6),
                child: Column(
                  children: [
                    _Step(
                      number: '01',
                      title: 'Foreground app identified',
                      body:
                          'Android reports the active package. Only enabled ride apps pass the filter.',
                    ),
                    _StepDivider(),
                    _Step(
                      number: '02',
                      title: 'Visible text captured',
                      body: Disclosures.capturePipeline,
                    ),
                    _StepDivider(),
                    _Step(
                      number: '03',
                      title: 'Fare parsed and validated',
                      body:
                          'Currency, amount and context are checked. Ambiguous readings fail closed.',
                    ),
                    _StepDivider(),
                    _Step(
                      number: '04',
                      title: 'Decision stored + alert',
                      body:
                          'Below minimum is ignored. Eligible offers trigger a local notification for your review.',
                    ),
                  ],
                ),
              ),
              const SizedBox(height: 16),
              const InfoBanner(
                icon: Icons.stop_circle_outlined,
                color: AppColors.danger,
                message:
                    'Emergency STOP is always available here, in the floating panel, and from the persistent notification. It cancels monitoring immediately.',
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _MiniStat extends StatelessWidget {
  const _MiniStat({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 9),
      decoration: BoxDecoration(
        color: AppColors.background.withValues(alpha: 0.45),
        borderRadius: BorderRadius.circular(10),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            label,
            style: const TextStyle(
              fontSize: 7.5,
              letterSpacing: 0.9,
              fontWeight: FontWeight.w800,
              color: AppColors.textMuted,
            ),
          ),
          const SizedBox(height: 3),
          Text(
            value,
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
            style: const TextStyle(fontSize: 11.5, fontWeight: FontWeight.w800),
          ),
        ],
      ),
    );
  }
}

class _RecentOffer extends StatelessWidget {
  const _RecentOffer({required this.offer});

  final RideOffer offer;

  @override
  Widget build(BuildContext context) {
    return ShyCard(
      padding: const EdgeInsets.symmetric(horizontal: 14, vertical: 12),
      child: Row(
        children: [
          PlatformDot(platform: offer.platform, size: 9),
          const SizedBox(width: 10),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  '${offer.platform.label} • ${DateFormat('hh:mm:ss a').format(offer.detectedAt)}',
                  style: const TextStyle(
                    fontSize: 11,
                    fontWeight: FontWeight.w600,
                    color: AppColors.textSecondary,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  '${(offer.confidence * 100).round()}% confidence • ${OfferOutcomeX.of(offer).label}',
                  style: const TextStyle(
                    fontSize: 9,
                    color: AppColors.textMuted,
                  ),
                ),
              ],
            ),
          ),
          Text(
            offer.fareLabel,
            style: TextStyle(
              fontSize: 17,
              fontWeight: FontWeight.w900,
              color: offer.isEligible
                  ? AppColors.neon
                  : AppColors.textSecondary,
            ),
          ),
          const SizedBox(width: 9),
          EligibilityPill(eligibility: offer.eligibility),
        ],
      ),
    );
  }
}

class _Step extends StatelessWidget {
  const _Step({required this.number, required this.title, required this.body});

  final String number;
  final String title;
  final String body;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 12),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            number,
            style: const TextStyle(
              fontSize: 11,
              fontWeight: FontWeight.w900,
              color: AppColors.neon,
              letterSpacing: 0.4,
            ),
          ),
          const SizedBox(width: 13),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  title,
                  style: const TextStyle(
                    fontSize: 12,
                    fontWeight: FontWeight.w700,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  body,
                  style: const TextStyle(
                    fontSize: 10.5,
                    height: 1.45,
                    color: AppColors.textMuted,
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

class _StepDivider extends StatelessWidget {
  const _StepDivider();

  @override
  Widget build(BuildContext context) {
    return const Divider(height: 1, indent: 30, color: AppColors.border);
  }
}
