import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'background_reliability.dart';

/// Settings → Background reliability (read-only diagnostics).
class BackgroundReliabilityPage extends ConsumerStatefulWidget {
  const BackgroundReliabilityPage({super.key});

  @override
  ConsumerState<BackgroundReliabilityPage> createState() =>
      _BackgroundReliabilityPageState();
}

class _BackgroundReliabilityPageState
    extends ConsumerState<BackgroundReliabilityPage>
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
    // The driver may have changed battery settings in Android Settings.
    if (state == AppLifecycleState.resumed) {
      ref.invalidate(backgroundReliabilityProvider);
    }
  }

  @override
  Widget build(BuildContext context) {
    final reliabilityAsync = ref.watch(backgroundReliabilityProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Background reliability')),
      body: SafeArea(
        top: false,
        child: RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(backgroundReliabilityProvider);
            await ref.read(backgroundReliabilityProvider.future);
          },
          child: ListView(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
            children: [
              const ScreenTitle(
                title: 'Background reliability',
                subtitle:
                    'Standard Android checks that affect detection while ShyBlack runs in the background.',
              ),
              const SizedBox(height: 16),
              reliabilityAsync.when(
                loading: () => const Padding(
                  padding: EdgeInsets.all(24),
                  child: Center(child: CircularProgressIndicator()),
                ),
                error: (error, _) => BackgroundReliabilityCard(
                  reliability: BackgroundReliability.unavailable(['$error']),
                ),
                data: (reliability) => BackgroundReliabilityCard(
                  reliability: reliability,
                  onOpenBatterySettings: reliability.batteryOptimizationIgnored
                      ? null
                      : () => ref
                            .read(permissionsProvider.notifier)
                            .openBatteryOptimizationSettings(),
                ),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class BackgroundReliabilityCard extends StatelessWidget {
  const BackgroundReliabilityCard({
    super.key,
    required this.reliability,
    this.onOpenBatterySettings,
  });

  final BackgroundReliability reliability;
  final VoidCallback? onOpenBatterySettings;

  @override
  Widget build(BuildContext context) {
    if (!reliability.available) {
      return InfoBanner(
        message: reliability.errors.isEmpty
            ? 'Diagnostics are not available in this build.'
            : 'Diagnostics unavailable: ${reliability.errors.join('; ')}',
        color: AppColors.textMuted,
      );
    }
    final time = DateFormat('dd MMM HH:mm');
    final exits = reliability.appExits;
    return ShyCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          _Row(
            'Battery optimization',
            reliability.batteryOptimizationIgnored
                ? 'Off for ShyBlack'
                : 'On (may delay detection)',
          ),
          _Row(
            'Background use',
            reliability.backgroundRestricted ? 'Restricted' : 'Allowed',
          ),
          _Row('Standby bucket', reliability.standbyBucket ?? 'unknown'),
          _Row(
            'Recent exits',
            exits.isEmpty
                ? 'None recorded'
                : exits
                      .map(
                        (exit) => exit.at > 0
                            ? '${exit.reason} (${time.format(DateTime.fromMillisecondsSinceEpoch(exit.at))})'
                            : exit.reason,
                      )
                      .join(', '),
          ),
          for (final warning in reliability.warnings)
            Padding(
              padding: const EdgeInsets.only(top: 6),
              child: Text(
                '• $warning',
                style: const TextStyle(
                  fontSize: 11.5,
                  color: AppColors.warning,
                ),
              ),
            ),
          if (reliability.warnings.isEmpty)
            const Padding(
              padding: EdgeInsets.only(top: 6),
              child: Text(
                'No background problems found.',
                key: Key('reliability-ok'),
                style: TextStyle(fontSize: 11.5, color: AppColors.neon),
              ),
            ),
          for (final error in reliability.errors)
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: Text(
                error,
                style: const TextStyle(
                  fontSize: 10.5,
                  color: AppColors.textMuted,
                ),
              ),
            ),
          if (onOpenBatterySettings != null) ...[
            const SizedBox(height: 14),
            SecondaryButton(
              key: const Key('reliability-battery'),
              label: 'Battery settings',
              icon: Icons.battery_saver_outlined,
              onPressed: onOpenBatterySettings,
            ),
          ],
        ],
      ),
    );
  }
}

class _Row extends StatelessWidget {
  const _Row(this.label, this.value);

  final String label;
  final String value;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 4),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SizedBox(
          width: 130,
          child: Text(
            label,
            style: const TextStyle(fontSize: 12, color: AppColors.textMuted),
          ),
        ),
        Expanded(
          child: Text(
            value,
            style: const TextStyle(
              fontSize: 12,
              fontWeight: FontWeight.w600,
              color: AppColors.textPrimary,
            ),
          ),
        ),
      ],
    ),
  );
}
