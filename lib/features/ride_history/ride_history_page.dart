import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/money.dart';
import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/fare_decision.dart';
import '../../domain/entities/offer_outcome.dart';
import '../../domain/entities/ride_offer.dart';
import '../../domain/entities/ride_platform.dart';
import '../../core/compliance.dart';
import 'history_action.dart';

enum HistoryRange { today, week, all }

extension HistoryRangeX on HistoryRange {
  String get label => switch (this) {
    HistoryRange.today => 'Today',
    HistoryRange.week => '7 days',
    HistoryRange.all => 'All',
  };
}

class RideHistoryPage extends ConsumerStatefulWidget {
  const RideHistoryPage({super.key});

  @override
  ConsumerState<RideHistoryPage> createState() => _RideHistoryPageState();
}

class _RideHistoryPageState extends ConsumerState<RideHistoryPage> {
  RidePlatform? _platform;
  HistoryRange _range = HistoryRange.today;

  /// Owner request 2026-12-16: show only what ShyBlack did (auto accepted,
  /// auto rejected, Multi-clicker) unless the driver asks for everything.
  bool _actionsOnly = true;

  DateTime get _cutoff {
    final now = DateTime.now();
    return switch (_range) {
      HistoryRange.today => DateTime(now.year, now.month, now.day),
      HistoryRange.week => now.subtract(const Duration(days: 7)),
      HistoryRange.all => DateTime.fromMillisecondsSinceEpoch(0),
    };
  }

  @override
  Widget build(BuildContext context) {
    final offersAsync = ref.watch(offersProvider);
    final offers = (offersAsync.value ?? const <RideOffer>[])
        .where(
          (offer) =>
              (_platform == null || offer.platform == _platform) &&
              !offer.detectedAt.isBefore(_cutoff) &&
              (!_actionsOnly ||
                  historyActionOf(offer) != HistoryAction.none),
        )
        .toList();

    return Scaffold(
      appBar: AppBar(
        title: const Text('Ride history'),
        actions: [
          IconButton(
            tooltip: 'Refresh history',
            onPressed: () => ref.read(offersProvider.notifier).refresh(),
            icon: const Icon(Icons.refresh_rounded),
          ),
          const SizedBox(width: 4),
        ],
      ),
      body: SafeArea(
        top: false,
        child: Column(
          children: [
            Padding(
              padding: const EdgeInsets.fromLTRB(20, 4, 20, 0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const ScreenTitle(
                    title: 'Detection log',
                    subtitle:
                        'Offers ShyBlack accepted, rejected or tapped. Stored locally.',
                  ),
                  const SizedBox(height: 14),
                  Row(
                    children: [
                      _FilterChip(
                        key: const Key('history-actions-only'),
                        label: 'ShyBlack actions',
                        selected: _actionsOnly,
                        onTap: () => setState(() => _actionsOnly = true),
                      ),
                      const SizedBox(width: 7),
                      _FilterChip(
                        key: const Key('history-all-detected'),
                        label: 'All detected',
                        selected: !_actionsOnly,
                        onTap: () => setState(() => _actionsOnly = false),
                      ),
                    ],
                  ),
                  const SizedBox(height: 8),
                  SingleChildScrollView(
                    scrollDirection: Axis.horizontal,
                    child: Row(
                      children: [
                        _FilterChip(
                          label: 'All apps',
                          selected: _platform == null,
                          onTap: () => setState(() => _platform = null),
                        ),
                        for (final platform in RidePlatform.values) ...[
                          const SizedBox(width: 7),
                          _FilterChip(
                            label: platform.label,
                            selected: _platform == platform,
                            onTap: () => setState(() => _platform = platform),
                          ),
                        ],
                      ],
                    ),
                  ),
                  const SizedBox(height: 8),
                  Row(
                    children: [
                      for (final range in HistoryRange.values) ...[
                        _RangeChip(
                          label: range.label,
                          selected: _range == range,
                          onTap: () => setState(() => _range = range),
                        ),
                        if (range != HistoryRange.values.last)
                          const SizedBox(width: 7),
                      ],
                      const Spacer(),
                      Text(
                        '${offers.length} offers',
                        style: const TextStyle(
                          fontSize: 10,
                          fontWeight: FontWeight.w700,
                          color: AppColors.textMuted,
                        ),
                      ),
                    ],
                  ),
                  const SizedBox(height: 12),
                ],
              ),
            ),
            Expanded(
              child: offersAsync.isLoading
                  ? const Center(child: CircularProgressIndicator())
                  : offers.isEmpty
                  ? EmptyState(
                      icon: Icons.receipt_long_outlined,
                      title: _actionsOnly
                          ? 'No accepted or rejected offers yet'
                          : 'No offers recorded',
                      message: _actionsOnly
                          ? 'Offers ShyBlack auto accepts, auto rejects or taps with the Multi-clicker appear here. Tap "All detected" to see every offer.'
                          : 'Detected ride offers will appear here with fare, eligibility, OCR confidence and driver confirmation.',
                    )
                  : RefreshIndicator(
                      onRefresh: () =>
                          ref.read(offersProvider.notifier).refresh(),
                      child: ListView.separated(
                        physics: const AlwaysScrollableScrollPhysics(),
                        padding: const EdgeInsets.fromLTRB(20, 0, 20, 110),
                        itemCount: offers.length,
                        separatorBuilder: (_, _) => const SizedBox(height: 8),
                        itemBuilder: (context, index) => _HistoryCard(
                          offer: offers[index],
                          onTap: () => _showDetails(offers[index]),
                        ),
                      ),
                    ),
            ),
          ],
        ),
      ),
    );
  }

  void _showDetails(RideOffer offer) {
    showModalBottomSheet<void>(
      context: context,
      backgroundColor: Colors.transparent,
      isScrollControlled: true,
      builder: (sheetContext) => _OfferDetailsSheet(
        offer: offer,
        onConfirm: (accepted) async {
          await ref
              .read(offersProvider.notifier)
              .setDriverConfirmation(offer, accepted: accepted);
          if (!sheetContext.mounted) return;
          Navigator.pop(sheetContext);
          if (!mounted) return;
          ScaffoldMessenger.of(context).showSnackBar(
            SnackBar(
              content: Text(
                accepted
                    ? 'Marked as accepted by you. This is a driver-reported status.'
                    : 'Offer dismissed. No action was sent to the platform.',
              ),
            ),
          );
        },
      ),
    );
  }
}

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.offer, required this.onTap});

  final RideOffer offer;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final time = DateFormat('dd MMM • hh:mm a').format(offer.detectedAt);
    final outcome = OfferOutcomeX.of(offer);
    final action = historyActionOf(offer);
    return ShyCard(
      padding: const EdgeInsets.all(14),
      onTap: onTap,
      child: Column(
        children: [
          Row(
            children: [
              Container(
                width: 36,
                height: 36,
                decoration: BoxDecoration(
                  color: AppColors.cardElevated,
                  borderRadius: BorderRadius.circular(10),
                  border: Border.all(color: AppColors.border),
                ),
                child: Center(child: PlatformDot(platform: offer.platform)),
              ),
              const SizedBox(width: 11),
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      offer.platform.label,
                      style: const TextStyle(
                        fontSize: 13,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(height: 2),
                    Text(
                      time,
                      style: const TextStyle(
                        fontSize: 10,
                        color: AppColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              Column(
                crossAxisAlignment: CrossAxisAlignment.end,
                children: [
                  Text(
                    offer.fareLabel,
                    style: TextStyle(
                      fontSize: 19,
                      height: 1,
                      fontWeight: FontWeight.w900,
                      letterSpacing: -0.6,
                      color: offer.isEligible
                          ? AppColors.neon
                          : AppColors.textPrimary,
                    ),
                  ),
                  const SizedBox(height: 5),
                  EligibilityPill(eligibility: offer.eligibility),
                ],
              ),
            ],
          ),
          if (_RouteView.hasRoute(offer)) ...[
            const SizedBox(height: 12),
            _RouteView(offer: offer),
          ],
          const SizedBox(height: 11),
          Row(
            children: [
              Icon(
                outcomeIcon(outcome),
                size: 13,
                color: outcome.isPlatformVerified
                    ? AppColors.neon
                    : AppColors.textMuted,
              ),
              const SizedBox(width: 5),
              Flexible(
                child: Text(
                  // Phase 1: what actually happened, from the canonical
                  // outcome; never the driver-report placeholder.
                  action == HistoryAction.none
                      ? OutcomeReasonText.outcomeLabel(outcome, offer.evidence)
                      : action.label,
                  key: const Key('history-action-label'),
                  overflow: TextOverflow.ellipsis,
                  style: TextStyle(
                    fontSize: 9.5,
                    color: switch (action) {
                      HistoryAction.autoAccepted ||
                      HistoryAction.multiClicker => AppColors.neon,
                      HistoryAction.autoRejected => AppColors.danger,
                      HistoryAction.none => AppColors.textMuted,
                    },
                    fontWeight: action == HistoryAction.none
                        ? FontWeight.w600
                        : FontWeight.w800,
                  ),
                ),
              ),
              const SizedBox(width: 6),
              Text(
                '${(offer.confidence * 100).round()}% confidence',
                style: const TextStyle(
                  fontSize: 9.5,
                  color: AppColors.textMuted,
                ),
              ),
              const SizedBox(width: 3),
              const Icon(
                Icons.chevron_right_rounded,
                size: 16,
                color: AppColors.textMuted,
              ),
            ],
          ),
        ],
      ),
    );
  }
}

/// Trip route like the ride apps' history cards: pickup (green) → drop (red).
class _RouteView extends StatelessWidget {
  const _RouteView({required this.offer});

  final RideOffer offer;

  /// Shown whenever the card gave any route detail (address or distance).
  static bool hasRoute(RideOffer offer) =>
      offer.pickupAddress != null ||
      offer.dropAddress != null ||
      offer.evidence.pickupDistanceKm != null ||
      offer.evidence.dropDistanceKm != null;

  @override
  Widget build(BuildContext context) {
    final pickupKm = offer.evidence.pickupDistanceKm;
    final dropKm = offer.evidence.dropDistanceKm;
    return Container(
      key: const Key('history-route'),
      padding: const EdgeInsets.fromLTRB(12, 10, 12, 10),
      decoration: BoxDecoration(
        color: AppColors.cardElevated,
        borderRadius: BorderRadius.circular(12),
        border: Border.all(color: AppColors.border),
      ),
      child: Column(
        children: [
          _RouteStop(
            color: AppColors.neon,
            label: pickupKm == null
                ? 'Pickup'
                : 'Pickup · ${pickupKm.toStringAsFixed(1)} km away',
            address: offer.pickupAddress ?? 'Not read',
            showLine: true,
          ),
          _RouteStop(
            color: AppColors.danger,
            label: dropKm == null
                ? 'Drop'
                : 'Drop · ${dropKm.toStringAsFixed(1)} km trip',
            address: offer.dropAddress ?? 'Not read',
            showLine: false,
          ),
        ],
      ),
    );
  }
}

class _RouteStop extends StatelessWidget {
  const _RouteStop({
    required this.color,
    required this.label,
    required this.address,
    required this.showLine,
  });

  final Color color;
  final String label;
  final String address;
  final bool showLine;

  @override
  Widget build(BuildContext context) {
    return IntrinsicHeight(
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          SizedBox(
            width: 14,
            child: Column(
              children: [
                const SizedBox(height: 3),
                Container(
                  width: 9,
                  height: 9,
                  decoration: BoxDecoration(
                    color: color,
                    shape: BoxShape.circle,
                  ),
                ),
                if (showLine)
                  Expanded(
                    child: Container(
                      width: 1.5,
                      margin: const EdgeInsets.symmetric(vertical: 3),
                      color: AppColors.border,
                    ),
                  ),
              ],
            ),
          ),
          const SizedBox(width: 9),
          Expanded(
            child: Padding(
              padding: EdgeInsets.only(bottom: showLine ? 9 : 0),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    label,
                    style: const TextStyle(
                      fontSize: 9.5,
                      color: AppColors.textMuted,
                      fontWeight: FontWeight.w600,
                    ),
                  ),
                  const SizedBox(height: 1),
                  Text(
                    address,
                    maxLines: 2,
                    overflow: TextOverflow.ellipsis,
                    style: const TextStyle(fontSize: 12, height: 1.25),
                  ),
                ],
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _OfferDetailsSheet extends StatelessWidget {
  const _OfferDetailsSheet({required this.offer, required this.onConfirm});

  final RideOffer offer;
  final Future<void> Function(bool accepted) onConfirm;

  @override
  Widget build(BuildContext context) {
    final now = DateTime.now();
    final outcome = OfferOutcomeX.of(offer, now: now);
    final evidence = offer.evidence;
    // S1: a platform-verified acceptance cannot be re-reported by hand.
    final canConfirm =
        offer.isEligible &&
        !outcome.isPlatformVerified &&
        offer.driverConfirmation == DriverConfirmation.pending &&
        !offer.isExpiredAt(now);
    final decisionText = OutcomeReasonText.describe(evidence.decisionCode);
    final actionText =
        OutcomeReasonText.describe(evidence.outcomeReason) ??
        (AcceptanceMethodText.evidenceMissingFor(offer)
            ? 'Not recorded — reason unavailable'
            : null);
    return Container(
      decoration: const BoxDecoration(
        color: AppColors.surface,
        borderRadius: BorderRadius.vertical(top: Radius.circular(26)),
        border: Border(top: BorderSide(color: AppColors.border)),
      ),
      padding: const EdgeInsets.fromLTRB(22, 12, 22, 28),
      child: SafeArea(
        top: false,
        child: Column(
          mainAxisSize: MainAxisSize.min,
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Center(
              child: Container(
                width: 38,
                height: 4,
                decoration: BoxDecoration(
                  color: AppColors.border,
                  borderRadius: BorderRadius.circular(4),
                ),
              ),
            ),
            const SizedBox(height: 20),
            Row(
              children: [
                PlatformDot(platform: offer.platform, size: 10),
                const SizedBox(width: 8),
                Text(
                  '${offer.platform.label} offer',
                  style: const TextStyle(
                    fontSize: 15,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const Spacer(),
                EligibilityPill(eligibility: offer.eligibility),
              ],
            ),
            const SizedBox(height: 14),
            Text(
              offer.fareLabel,
              style: const TextStyle(
                fontSize: 42,
                height: 1,
                fontWeight: FontWeight.w900,
                letterSpacing: -2,
              ),
            ),
            const SizedBox(height: 18),
            _DetailRow(
              label: 'Detected',
              value: DateFormat(
                'dd MMM yyyy • hh:mm:ss a',
              ).format(offer.detectedAt),
            ),
            _DetailRow(
              label: 'Outcome',
              value: OutcomeReasonText.outcomeLabel(outcome, evidence),
            ),
            if (actionText != null)
              _DetailRow(label: 'What happened', value: actionText),
            _DetailRow(
              label: 'Eligibility',
              value: offer.isEligible
                  ? 'Eligible (fare checks passed — not an acceptance)'
                  : offer.eligibility.label,
            ),
            if (decisionText != null)
              _DetailRow(label: 'Auto-accept decision', value: decisionText),
            if (offer.isEligible)
              _DetailRow(
                label: 'Automatic acceptance',
                value: kPlatformAcceptanceAuthorized
                    ? 'Follows your Settings'
                    : OutcomeReasonText.autoAcceptUnavailable,
              ),
            if (offer.isEligible)
              _DetailRow(
                label: 'Notification',
                value:
                    OutcomeReasonText.notification(
                      evidence.notificationStatus,
                    ) ??
                    'Not reported',
              ),
            if (offer.pickupAddress != null)
              _DetailRow(label: 'Pickup', value: offer.pickupAddress!),
            if (offer.dropAddress != null)
              _DetailRow(label: 'Drop', value: offer.dropAddress!),
            _DetailRow(
              label: 'Pickup distance',
              value: evidence.pickupDistanceKm != null
                  ? '${evidence.pickupDistanceKm!.toStringAsFixed(1)} km'
                  : (evidence.pickupStatus == null
                        ? 'Not reported'
                        : 'Not read (${evidence.pickupStatus})'),
            ),
            if (evidence.dropDistanceKm != null)
              _DetailRow(
                label: 'Drop distance',
                value: '${evidence.dropDistanceKm!.toStringAsFixed(1)} km',
              ),
            if (evidence.actionMethod != null)
              _DetailRow(
                label: 'Tap method',
                value: evidence.actionMethod == 'node'
                    ? 'Button click'
                    : 'Screen gesture',
              ),
            if (evidence.verificationResult != null)
              _DetailRow(
                label: 'Verification',
                value:
                    '${evidence.verificationResult}'
                    '${evidence.verificationSource == null ? '' : ' via ${evidence.verificationSource}'}',
              ),
            _DetailRow(
              label: 'Detection confidence',
              value: '${(offer.confidence * 100).round()}%',
            ),
            _DetailRow(label: 'Source', value: offer.source),
            if (offer.category != null)
              _DetailRow(label: 'Category', value: offer.category!),
            if (offer.actionLabel != null)
              _DetailRow(label: 'Action button', value: offer.actionLabel!),
            if (offer.paymentType != null)
              _DetailRow(label: 'Payment', value: offer.paymentType!),
            if (offer.riderRating != null)
              _DetailRow(
                label: 'Rider rating',
                value: offer.riderRating!.toStringAsFixed(2),
              ),
            if (offer.earningPerKm != null)
              _DetailRow(label: 'Rate', value: offer.earningPerKm!),
            if (offer.premiumAmount != null)
              _DetailRow(label: 'Extra / premium', value: offer.premiumAmount!),
            if (offer.minimumFarePaise != null)
              _DetailRow(
                label: 'Active minimum',
                value: formatPaise(offer.minimumFarePaise!),
              ),
            if (offer.decisionReason != null)
              _DetailRow(
                label: 'Decision reason',
                value: offer.decisionReason!,
              ),
            _DetailRow(
              label: 'Native state',
              value: offer.acceptanceState.label,
            ),
            _DetailRow(
              label: 'Acceptance method',
              value: AcceptanceMethodText.of(offer, now: now),
            ),
            _DetailRow(
              label: 'Your report',
              value: offer.driverConfirmation.label,
            ),
            _DetailRow(
              label: 'Acceptance result',
              value: offer.acceptanceResult.label,
            ),
            if (offer.fingerprint.isNotEmpty)
              _DetailRow(
                label: 'Offer fingerprint',
                value: offer.fingerprint.length > 26
                    ? '${offer.fingerprint.substring(0, 26)}…'
                    : offer.fingerprint,
              ),
            const SizedBox(height: 14),
            const InfoBanner(
              icon: Icons.pan_tool_alt_outlined,
              color: AppColors.info,
              message: Disclosures.historyConfirmation,
            ),
            if (canConfirm) ...[
              const SizedBox(height: 16),
              Row(
                children: [
                  Expanded(
                    child: OutlinedButton(
                      onPressed: () => onConfirm(false),
                      child: const Text('Not this one'),
                    ),
                  ),
                  const SizedBox(width: 10),
                  Expanded(
                    child: PrimaryButton(
                      label: 'I accepted in app',
                      icon: Icons.task_alt_rounded,
                      onPressed: () => onConfirm(true),
                    ),
                  ),
                ],
              ),
            ],
          ],
        ),
      ),
    );
  }
}

class _DetailRow extends StatelessWidget {
  const _DetailRow({required this.label, required this.value});

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 6),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 138,
            child: Text(
              label,
              style: const TextStyle(fontSize: 11, color: AppColors.textMuted),
            ),
          ),
          Expanded(
            child: Text(
              value,
              style: const TextStyle(
                fontSize: 11.5,
                fontWeight: FontWeight.w600,
                color: AppColors.textSecondary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _FilterChip extends StatelessWidget {
  const _FilterChip({
    super.key,
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 13, vertical: 7),
        decoration: BoxDecoration(
          color: selected
              ? AppColors.neon.withValues(alpha: 0.12)
              : AppColors.card,
          borderRadius: BorderRadius.circular(20),
          border: Border.all(
            color: selected
                ? AppColors.neon.withValues(alpha: 0.45)
                : AppColors.border,
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 10.5,
            fontWeight: FontWeight.w700,
            color: selected ? AppColors.neon : AppColors.textSecondary,
          ),
        ),
      ),
    );
  }
}

class _RangeChip extends StatelessWidget {
  const _RangeChip({
    required this.label,
    required this.selected,
    required this.onTap,
  });

  final String label;
  final bool selected;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    return GestureDetector(
      onTap: onTap,
      child: Container(
        padding: const EdgeInsets.symmetric(horizontal: 11, vertical: 5),
        decoration: BoxDecoration(
          color: selected ? AppColors.cardElevated : Colors.transparent,
          borderRadius: BorderRadius.circular(7),
          border: Border.all(
            color: selected ? AppColors.border : Colors.transparent,
          ),
        ),
        child: Text(
          label,
          style: TextStyle(
            fontSize: 10,
            fontWeight: FontWeight.w700,
            color: selected ? AppColors.textPrimary : AppColors.textMuted,
          ),
        ),
      ),
    );
  }
}

IconData outcomeIcon(OfferOutcome outcome) => switch (outcome) {
  OfferOutcome.acceptedConfirmed => Icons.check_circle_rounded,
  OfferOutcome.driverAcceptedConfirmed => Icons.how_to_reg_rounded,
  OfferOutcome.actionBlocked ||
  OfferOutcome.actionFailed ||
  OfferOutcome.notAccepted => Icons.block_rounded,
  OfferOutcome.actionDispatched ||
  OfferOutcome.platformResponsePending => Icons.touch_app_outlined,
  OfferOutcome.verificationUnknown => Icons.help_outline_rounded,
  OfferOutcome.driverDismissed => Icons.remove_circle_outline_rounded,
  OfferOutcome.driverReportedAccepted => Icons.person_outline_rounded,
  _ => Icons.schedule_rounded,
};
