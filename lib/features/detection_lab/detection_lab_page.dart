import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/fare_decision.dart';
import '../../domain/entities/ride_platform.dart';
import '../fare_detection/fare_decision_engine.dart';

class _LabSample {
  const _LabSample({
    required this.title,
    required this.asset,
    required this.platform,
    required this.expected,
    required this.description,
  });

  final String title;
  final String asset;
  final RidePlatform platform;
  final String expected;
  final String description;
}

const _samples = <_LabSample>[
  _LabSample(
    title: 'Rapido offer — ₹58',
    asset: 'assets/test_screens/rapido_58.png',
    platform: RidePlatform.rapido,
    expected: 'Eligible at ₹50',
    description: 'New ride request card with a clear total fare.',
  ),
  _LabSample(
    title: 'Uber offer — ₹75.50',
    asset: 'assets/test_screens/uber_75.png',
    platform: RidePlatform.uber,
    expected: 'Eligible at ₹50',
    description: 'Trip offer with decimal fare and earnings label.',
  ),
  _LabSample(
    title: 'Ola offer — ₹42',
    asset: 'assets/test_screens/ola_42.png',
    platform: RidePlatform.ola,
    expected: 'Ignored at ₹50',
    description: 'Valid fare below the configured minimum.',
  ),
  _LabSample(
    title: 'Rapido offer — ₹35',
    asset: 'assets/test_screens/rapido_35.png',
    platform: RidePlatform.rapido,
    expected: 'Ignored at ₹50',
    description: 'Clear fare below the minimum floor.',
  ),
  _LabSample(
    title: 'Unreadable offer',
    asset: 'assets/test_screens/unreadable.png',
    platform: RidePlatform.uber,
    expected: 'Rejected',
    description: 'Offer screen without a currency-denominated fare.',
  ),
];

class DetectionLabPage extends StatelessWidget {
  const DetectionLabPage({super.key});

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(title: const Text('Detection lab')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 32),
          children: [
            const ScreenTitle(
              title: 'Validate the engine',
              subtitle:
                  'Run real on-device ML Kit OCR against synthetic ride offer screens, then review the fare decision.',
            ),
            const SizedBox(height: 18),
            const InfoBanner(
              icon: Icons.science_outlined,
              color: AppColors.info,
              message:
                  'Screens are bundled test images, not live platform data. OCR runs entirely on this phone using Google ML Kit. Nothing is uploaded.',
            ),
            const SizedBox(height: 16),
            for (final sample in _samples) ...[
              _SampleCard(sample: sample),
              const SizedBox(height: 12),
            ],
            const ShyCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    'Why this matters',
                    style: TextStyle(fontSize: 13, fontWeight: FontWeight.w800),
                  ),
                  SizedBox(height: 8),
                  Text(
                    'The live accessibility path and this OCR path share the same platform adapters and decision engine. If OCR cannot read a fare with enough confidence, the engine rejects the offer instead of marking it eligible.',
                    style: TextStyle(
                      fontSize: 11,
                      height: 1.5,
                      color: AppColors.textMuted,
                    ),
                  ),
                ],
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SampleCard extends ConsumerStatefulWidget {
  const _SampleCard({required this.sample});

  final _LabSample sample;

  @override
  ConsumerState<_SampleCard> createState() => _SampleCardState();
}

class _SampleCardState extends ConsumerState<_SampleCard> {
  bool _running = false;
  String? _error;
  String? _recognizedText;
  FareDecision? _decision;
  Map<String, Object?>? _production;

  Future<void> _runOcr() async {
    if (_running) return;
    setState(() {
      _running = true;
      _error = null;
      _decision = null;
      _recognizedText = null;
      _production = null;
    });
    try {
      final settings = await ref.read(settingsProvider.future);
      final ocr = await ref
          .read(ocrServiceProvider)
          .recognizeAsset(widget.sample.asset);
      final engine = FareDecisionEngine(
        confidenceThreshold: settings.confidenceThreshold,
      );
      final decision = engine.evaluateText(
        rawText: ocr.text,
        platform: widget.sample.platform,
        minimumFare: settings.minimumFare,
        maxPickupDistanceKm: settings.maxPickupDistanceKm,
      );
      // Phase 4 parity: the same text through the production Kotlin path.
      final production = await ref
          .read(nativeBridgeProvider)
          .evaluateOfferText(text: ocr.text, platform: widget.sample.platform);
      if (!mounted) return;
      setState(() {
        _recognizedText = ocr.text;
        _decision = decision;
        _production = production;
      });
    } catch (error) {
      if (!mounted) return;
      setState(() {
        _error =
            'OCR could not run on this device: $error\n\nML Kit text recognition requires an Android device.';
      });
    } finally {
      if (mounted) setState(() => _running = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final decision = _decision;
    return ShyCard(
      padding: EdgeInsets.zero,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          ClipRRect(
            borderRadius: const BorderRadius.vertical(top: Radius.circular(19)),
            child: Stack(
              children: [
                Image.asset(
                  widget.sample.asset,
                  height: 172,
                  width: double.infinity,
                  fit: BoxFit.cover,
                  errorBuilder: (_, _, _) => Container(
                    height: 172,
                    color: AppColors.cardElevated,
                    alignment: Alignment.center,
                    child: const Text(
                      'Sample screen missing',
                      style: TextStyle(color: AppColors.textMuted),
                    ),
                  ),
                ),
                Positioned(
                  left: 12,
                  top: 12,
                  child: Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 9,
                      vertical: 5,
                    ),
                    decoration: BoxDecoration(
                      color: AppColors.background.withValues(alpha: 0.78),
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: AppColors.border),
                    ),
                    child: Row(
                      children: [
                        PlatformDot(platform: widget.sample.platform, size: 6),
                        const SizedBox(width: 5),
                        Text(
                          widget.sample.platform.label,
                          style: const TextStyle(
                            fontSize: 9,
                            fontWeight: FontWeight.w800,
                          ),
                        ),
                      ],
                    ),
                  ),
                ),
                Positioned(
                  right: 12,
                  top: 12,
                  child: Container(
                    padding: const EdgeInsets.symmetric(
                      horizontal: 9,
                      vertical: 5,
                    ),
                    decoration: BoxDecoration(
                      color: AppColors.background.withValues(alpha: 0.78),
                      borderRadius: BorderRadius.circular(8),
                      border: Border.all(color: AppColors.border),
                    ),
                    child: Text(
                      widget.sample.expected,
                      style: const TextStyle(
                        fontSize: 8.5,
                        fontWeight: FontWeight.w700,
                        color: AppColors.neon,
                      ),
                    ),
                  ),
                ),
              ],
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(16),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  widget.sample.title,
                  style: const TextStyle(
                    fontSize: 14,
                    fontWeight: FontWeight.w800,
                  ),
                ),
                const SizedBox(height: 3),
                Text(
                  widget.sample.description,
                  style: const TextStyle(
                    fontSize: 10.5,
                    height: 1.4,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 12),
                SizedBox(
                  width: double.infinity,
                  height: 44,
                  child: OutlinedButton.icon(
                    onPressed: _running ? null : _runOcr,
                    style: OutlinedButton.styleFrom(
                      minimumSize: const Size(0, 44),
                      foregroundColor: AppColors.neon,
                      side: BorderSide(
                        color: AppColors.neon.withValues(alpha: 0.35),
                      ),
                    ),
                    icon: _running
                        ? const SizedBox(
                            width: 15,
                            height: 15,
                            child: CircularProgressIndicator(strokeWidth: 2),
                          )
                        : const Icon(Icons.document_scanner_outlined, size: 17),
                    label: Text(
                      _running ? 'Reading screen…' : 'Run on-device OCR',
                      style: const TextStyle(
                        fontSize: 12,
                        fontWeight: FontWeight.w700,
                      ),
                    ),
                  ),
                ),
                if (_error != null) ...[
                  const SizedBox(height: 12),
                  InfoBanner(
                    icon: Icons.error_outline_rounded,
                    color: AppColors.danger,
                    message: _error!,
                  ),
                ],
                if (_production != null) ...[
                  const SizedBox(height: 12),
                  InfoBanner(
                    icon: Icons.science_outlined,
                    color: AppColors.info,
                    message:
                        'Production engine (SIMULATED): '
                        '${_production!['eligibility']} · fare '
                        '${_production!['fare'] ?? 'unknown'} · pickup '
                        '${_production!['pickupDistanceKm'] ?? 'unknown'} km · '
                        'automatic acceptance disabled',
                  ),
                ],
                if (decision != null) ...[
                  const SizedBox(height: 12),
                  Container(
                    padding: const EdgeInsets.all(13),
                    decoration: BoxDecoration(
                      color: AppColors.background.withValues(alpha: 0.5),
                      borderRadius: BorderRadius.circular(13),
                      border: Border.all(color: AppColors.border),
                    ),
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Row(
                          children: [
                            Text(
                              decision.fareLabel,
                              style: TextStyle(
                                fontSize: 24,
                                height: 1,
                                fontWeight: FontWeight.w900,
                                color: decision.isEligible
                                    ? AppColors.neon
                                    : AppColors.textPrimary,
                              ),
                            ),
                            const Spacer(),
                            EligibilityPill(eligibility: decision.eligibility),
                          ],
                        ),
                        const SizedBox(height: 8),
                        Text(
                          '${(decision.confidence * 100).round()}% confidence — ${decision.reason}',
                          style: const TextStyle(
                            fontSize: 10,
                            height: 1.4,
                            color: AppColors.textMuted,
                          ),
                        ),
                        const SizedBox(height: 8),
                        ExpansionTile(
                          tilePadding: EdgeInsets.zero,
                          childrenPadding: EdgeInsets.zero,
                          dense: true,
                          title: const Text(
                            'Recognised text',
                            style: TextStyle(
                              fontSize: 10.5,
                              fontWeight: FontWeight.w700,
                              color: AppColors.textSecondary,
                            ),
                          ),
                          children: [
                            Container(
                              width: double.infinity,
                              padding: const EdgeInsets.all(10),
                              decoration: BoxDecoration(
                                color: AppColors.card,
                                borderRadius: BorderRadius.circular(9),
                              ),
                              child: SelectableText(
                                _recognizedText ?? '',
                                style: const TextStyle(
                                  fontSize: 9.5,
                                  height: 1.45,
                                  color: AppColors.textMuted,
                                  fontFamily: 'monospace',
                                ),
                              ),
                            ),
                          ],
                        ),
                      ],
                    ),
                  ),
                ],
              ],
            ),
          ),
        ],
      ),
    );
  }
}
