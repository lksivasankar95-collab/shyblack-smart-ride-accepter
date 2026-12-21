import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/ride_platform.dart';
import '../../core/compliance.dart';

class PlatformSelectionPage extends ConsumerWidget {
  const PlatformSelectionPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settingsAsync = ref.watch(settingsProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Platform selection')),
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
            padding: const EdgeInsets.fromLTRB(20, 10, 20, 32),
            children: [
              const ScreenTitle(
                title: 'Choose your apps',
                subtitle:
                    'Enable the platforms ShyBlack should watch. Each platform is independent.',
              ),
              const SizedBox(height: 20),
              for (final platform in RidePlatform.values) ...[
                _PlatformCard(
                  platform: platform,
                  enabled: settings.isPlatformEnabled(platform),
                  onChanged: (value) => ref
                      .read(settingsProvider.notifier)
                      .setPlatformEnabled(platform, value),
                ),
                const SizedBox(height: 10),
              ],
              if (!settings.hasEnabledPlatform) ...[
                const SizedBox(height: 4),
                const InfoBanner(
                  icon: Icons.warning_amber_rounded,
                  color: AppColors.warning,
                  message:
                      'No platform is enabled. Monitoring will not start until at least one is selected.',
                ),
              ],
              const SizedBox(height: 18),
              const InfoBanner(
                icon: Icons.policy_outlined,
                color: AppColors.info,
                message: Disclosures.platformPolicy,
              ),
              const SizedBox(height: 18),
              const ShyCard(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Why this is safe',
                      style: TextStyle(
                        fontSize: 13,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    SizedBox(height: 8),
                    _Bullet(
                      text:
                          'Unselected apps are ignored by the accessibility filter.',
                    ),
                    _Bullet(text: Disclosures.ocrBullet),
                    _Bullet(
                      text:
                          'Unknown packages and unreadable offers fail closed.',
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
}

class _PlatformCard extends StatelessWidget {
  const _PlatformCard({
    required this.platform,
    required this.enabled,
    required this.onChanged,
  });

  final RidePlatform platform;
  final bool enabled;
  final ValueChanged<bool> onChanged;

  String get _description => switch (platform) {
    RidePlatform.rapido =>
      'Detects Rapido ride request cards and extracts the displayed fare.',
    RidePlatform.uber =>
      'Detects Uber trip offers and extracts the displayed fare.',
    RidePlatform.ola =>
      'Detects Ola ride requests and extracts the displayed fare.',
    RidePlatform.porter =>
      'Prototype: detects Porter orders and applies your fare and pickup '
          'rules. Button labels are assumed; not yet seen on a live offer.',
    RidePlatform.nammayatri =>
      'Prototype: reads the Namma Yatri request card and taps Accept, never '
          '+10. Built from the app itself; not yet seen on a live offer.',
    RidePlatform.indrive =>
      'Prototype: taps only "Accept for ₹…" (the passenger\'s price), never '
          'Offer or a counter-bid. Not yet seen on a live offer.',
    RidePlatform.jugnoo =>
      'Prototype: reads Jugnoo requests and taps Accept, never Raise or a '
          'counter-bid. Built from the app itself; not yet seen on a live offer.',
    RidePlatform.redtaxi =>
      'Prototype: reads RedTaxi requests (English and Tamil) and taps Accept. '
          'Built from the app itself; not yet seen on a live offer.',
    RidePlatform.bharattaxi =>
      'Prototype: same request card as Namma Yatri; taps Accept, never +10. '
          'Not yet seen on a live offer.',
  };

  @override
  Widget build(BuildContext context) {
    return ShyCard(
      padding: const EdgeInsets.all(16),
      borderColor: enabled
          ? AppColors.neon.withValues(alpha: 0.32)
          : AppColors.border,
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(
              color: AppColors.cardElevated,
              borderRadius: BorderRadius.circular(13),
              border: Border.all(color: AppColors.border),
            ),
            child: Center(child: PlatformDot(platform: platform, size: 11)),
          ),
          const SizedBox(width: 13),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Row(
                  children: [
                    Text(
                      platform.label,
                      style: const TextStyle(
                        fontSize: 15,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    const SizedBox(width: 8),
                    if (enabled)
                      Container(
                        padding: const EdgeInsets.symmetric(
                          horizontal: 6,
                          vertical: 2,
                        ),
                        decoration: BoxDecoration(
                          color: AppColors.neon.withValues(alpha: 0.12),
                          borderRadius: BorderRadius.circular(5),
                        ),
                        child: const Text(
                          'WATCHING',
                          style: TextStyle(
                            fontSize: 7.5,
                            fontWeight: FontWeight.w800,
                            letterSpacing: 0.8,
                            color: AppColors.neon,
                          ),
                        ),
                      ),
                  ],
                ),
                const SizedBox(height: 4),
                Text(
                  _description,
                  style: const TextStyle(
                    fontSize: 11,
                    height: 1.4,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 6),
                Text(
                  platform.knownPackages.join('  ·  '),
                  maxLines: 1,
                  overflow: TextOverflow.ellipsis,
                  style: const TextStyle(
                    fontSize: 8.5,
                    color: AppColors.textMuted,
                    letterSpacing: 0.1,
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(width: 8),
          Switch(value: enabled, onChanged: onChanged),
        ],
      ),
    );
  }
}

class _Bullet extends StatelessWidget {
  const _Bullet({required this.text});

  final String text;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.only(bottom: 7),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Padding(
            padding: EdgeInsets.only(top: 5),
            child: Icon(Icons.circle, size: 4, color: AppColors.neon),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: Text(
              text,
              style: const TextStyle(
                fontSize: 11,
                height: 1.4,
                color: AppColors.textMuted,
              ),
            ),
          ),
        ],
      ),
    );
  }
}
