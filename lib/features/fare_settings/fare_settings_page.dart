import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/app_settings.dart';
import '../../domain/entities/fare_decision.dart';
import 'decision_rule_examples.dart';

class FareSettingsPage extends ConsumerWidget {
  const FareSettingsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settingsAsync = ref.watch(settingsProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Fare settings')),
      body: SafeArea(
        top: false,
        child: settingsAsync.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => EmptyState(
            icon: Icons.error_outline_rounded,
            title: 'Settings unavailable',
            message: '$error',
          ),
          data: (settings) => _FareForm(settings: settings),
        ),
      ),
    );
  }
}

class _FareForm extends ConsumerStatefulWidget {
  const _FareForm({required this.settings});

  final AppSettings settings;

  @override
  ConsumerState<_FareForm> createState() => _FareFormState();
}

class _FareFormState extends ConsumerState<_FareForm> {
  static const _presets = <double>[30, 50, 75, 80, 100, 150];

  final _formKey = GlobalKey<FormState>();
  late final TextEditingController _controller;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(text: _formatFare(widget.settings.minimumFare));
  }

  @override
  void didUpdateWidget(covariant _FareForm oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.settings.minimumFare != widget.settings.minimumFare &&
        _parse(_controller.text) != widget.settings.minimumFare) {
      _controller.text = _formatFare(widget.settings.minimumFare);
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  String _formatFare(double fare) {
    return fare == fare.roundToDouble()
        ? fare.toStringAsFixed(0)
        : fare.toStringAsFixed(2);
  }

  double? _parse(String value) {
    final cleaned = value.trim().replaceAll(',', '');
    if (!RegExp(r'^\d+(\.\d{1,2})?$').hasMatch(cleaned)) return null;
    final parsed = double.tryParse(cleaned);
    if (parsed == null || !parsed.isFinite || parsed <= 0) return null;
    return parsed;
  }

  String? _validate(String? value) {
    final text = value?.trim() ?? '';
    if (text.isEmpty) return 'Enter a minimum fare.';
    final parsed = _parse(text);
    if (parsed == null) return 'Use a valid rupee amount (up to 2 decimals).';
    if (parsed > 100000) return 'Fare looks too high. Enter an amount below ₹1,00,000.';
    return null;
  }

  Future<void> _apply() async {
    if (!(_formKey.currentState?.validate() ?? false)) return;
    final fare = _parse(_controller.text);
    if (fare == null) return;
    setState(() => _saving = true);
    try {
      await ref.read(settingsProvider.notifier).applyMinimumFare(fare);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            'Minimum fare saved: ₹${_formatFare(fare)}. New detections use it immediately.',
          ),
        ),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final current = widget.settings.minimumFare;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 10, 20, 32),
      children: [
        const ScreenTitle(
          title: 'Your fare floor',
          subtitle:
              'Every detected offer is compared against this amount on device.',
        ),
        const SizedBox(height: 20),
        ShyCard(
          gradient: const LinearGradient(
            begin: Alignment.topLeft,
            end: Alignment.bottomRight,
            colors: [Color(0xFF122018), AppColors.card],
          ),
          borderColor: AppColors.neon.withValues(alpha: 0.25),
          child: Row(
            children: [
              Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  const Text(
                    'ACTIVE MINIMUM',
                    style: TextStyle(
                      fontSize: 9,
                      letterSpacing: 1.4,
                      fontWeight: FontWeight.w800,
                      color: AppColors.neon,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    '₹${_formatFare(current)}',
                    style: const TextStyle(
                      fontSize: 38,
                      height: 1,
                      fontWeight: FontWeight.w900,
                      letterSpacing: -1.8,
                    ),
                  ),
                ],
              ),
              const Spacer(),
              const Icon(
                Icons.gpp_good_outlined,
                color: AppColors.neon,
                size: 34,
              ),
            ],
          ),
        ),
        const SizedBox(height: 18),
        ShyCard(
          child: Form(
            key: _formKey,
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const Text(
                  'Set minimum fare',
                  style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800),
                ),
                const SizedBox(height: 4),
                const Text(
                  'Enter any positive rupee amount. Decimals are supported.',
                  style: TextStyle(
                    fontSize: 11.5,
                    color: AppColors.textMuted,
                    height: 1.4,
                  ),
                ),
                const SizedBox(height: 16),
                TextFormField(
                  controller: _controller,
                  keyboardType: const TextInputType.numberWithOptions(
                    decimal: true,
                  ),
                  textInputAction: TextInputAction.done,
                  inputFormatters: [
                    FilteringTextInputFormatter.allow(RegExp(r'[0-9.,]')),
                    LengthLimitingTextInputFormatter(10),
                  ],
                  style: const TextStyle(
                    fontSize: 22,
                    fontWeight: FontWeight.w800,
                    letterSpacing: -0.5,
                  ),
                  decoration: const InputDecoration(
                    prefixText: '₹ ',
                    hintText: '50',
                    helperText: 'Default is ₹50',
                  ),
                  validator: _validate,
                  onFieldSubmitted: (_) => _apply(),
                ),
                const SizedBox(height: 14),
                Wrap(
                  spacing: 8,
                  runSpacing: 8,
                  children: [
                    for (final preset in _presets)
                      ChoiceChip(
                        label: Text('₹${preset.toStringAsFixed(0)}'),
                        selected: _parse(_controller.text) == preset,
                        onSelected: (_) {
                          setState(() {
                            _controller.text = preset.toStringAsFixed(0);
                          });
                        },
                        selectedColor: AppColors.neon.withValues(alpha: 0.16),
                        backgroundColor: AppColors.cardElevated,
                        side: BorderSide(
                          color: _parse(_controller.text) == preset
                              ? AppColors.neon.withValues(alpha: 0.6)
                              : AppColors.border,
                        ),
                        labelStyle: TextStyle(
                          fontSize: 12,
                          fontWeight: FontWeight.w700,
                          color: _parse(_controller.text) == preset
                              ? AppColors.neon
                              : AppColors.textSecondary,
                        ),
                        showCheckmark: false,
                      ),
                  ],
                ),
                const SizedBox(height: 18),
                SizedBox(
                  width: double.infinity,
                  child: PrimaryButton(
                    label: 'Apply & save',
                    icon: Icons.check_rounded,
                    loading: _saving,
                    onPressed: _apply,
                  ),
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 18),
        const SectionHeader(title: 'Decision rules'),
        const SizedBox(height: 10),
        ShyCard(
          padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 14),
          child: Column(
            children: [
              for (final (index, rule) in buildDecisionRuleExamples(
                current,
              ).indexed) ...[
                if (index > 0) const _RuleDivider(),
                _RuleRow(
                  fare: rule.fareLabel,
                  result: rule.resultLabel,
                  color: switch (rule.eligibility) {
                    Eligibility.eligible => AppColors.neon,
                    Eligibility.ignored => AppColors.textMuted,
                    Eligibility.rejected ||
                    Eligibility.manualReview => AppColors.danger,
                  },
                  description: rule.description,
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 16),
        const InfoBanner(
          icon: Icons.storage_rounded,
          color: AppColors.neon,
          message:
              'The minimum is stored locally in SQLite and retained after restart. The Android service receives the same value for background filtering.',
        ),
      ],
    );
  }
}

class _RuleRow extends StatelessWidget {
  const _RuleRow({
    required this.fare,
    required this.result,
    required this.color,
    required this.description,
  });

  final String fare;
  final String result;
  final Color color;
  final String description;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(vertical: 10),
      child: Row(
        children: [
          SizedBox(
            width: 78,
            child: Text(
              fare,
              style: const TextStyle(
                fontSize: 13,
                fontWeight: FontWeight.w800,
              ),
            ),
          ),
          Expanded(
            child: Text(
              description,
              style: const TextStyle(
                fontSize: 11,
                color: AppColors.textMuted,
              ),
            ),
          ),
          Text(
            result.toUpperCase(),
            style: TextStyle(
              fontSize: 9.5,
              fontWeight: FontWeight.w800,
              letterSpacing: 0.8,
              color: color,
            ),
          ),
        ],
      ),
    );
  }
}

class _RuleDivider extends StatelessWidget {
  const _RuleDivider();

  @override
  Widget build(BuildContext context) {
    return const Divider(height: 1, color: AppColors.border);
  }
}
