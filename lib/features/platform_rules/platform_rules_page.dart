import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/services/native_bridge.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/app_settings.dart';

/// 2.299999952 (a stored float) shows as 2.3; at most two decimals.
String formatPickupKm(double km) => km
    .toStringAsFixed(2)
    .replaceFirst(RegExp(r'0+$'), '')
    .replaceFirst(RegExp(r'\.$'), '');

/// Owner request 2026-12-17: Rapido, Uber and Ola each get their own minimum
/// fare and pickup limit. An empty box uses the global setting. Stored
/// natively; the native evaluator applies it to every offer of that app
/// (accept, reject, notification and the biggest-fare comparison).
class PlatformRulesPage extends ConsumerStatefulWidget {
  const PlatformRulesPage({super.key});

  @override
  ConsumerState<PlatformRulesPage> createState() => _PlatformRulesPageState();
}

class _PlatformRulesPageState extends ConsumerState<PlatformRulesPage> {
  List<PlatformRuleState>? _rules;

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final rules = await ref.read(nativeBridgeProvider).getPlatformRules();
    if (!mounted) return;
    setState(() => _rules = rules);
  }

  @override
  Widget build(BuildContext context) {
    final rules = _rules;
    return Scaffold(
      appBar: AppBar(title: const Text('Rules per platform')),
      body: SafeArea(
        top: false,
        child: rules == null
            ? const Center(child: CircularProgressIndicator())
            : rules.isEmpty
            ? const EmptyState(
                icon: Icons.tune_rounded,
                title: 'Not available',
                message: 'Rules per platform need the Android app.',
              )
            : ListView(
                padding: const EdgeInsets.all(16),
                children: [
                  const Text(
                    'Give each app its own minimum fare and pickup limit. '
                    'Leave a box empty to use your main setting.',
                    style: TextStyle(color: AppColors.textSecondary),
                  ),
                  const SizedBox(height: 14),
                  for (final rule in rules) ...[
                    _RuleCard(
                      key: Key('platform-rule-${rule.platform}'),
                      rule: rule,
                      onSaved: _load,
                    ),
                    const SizedBox(height: 12),
                  ],
                ],
              ),
      ),
    );
  }
}

class _RuleCard extends ConsumerStatefulWidget {
  const _RuleCard({super.key, required this.rule, required this.onSaved});

  final PlatformRuleState rule;
  final Future<void> Function() onSaved;

  @override
  ConsumerState<_RuleCard> createState() => _RuleCardState();
}

class _RuleCardState extends ConsumerState<_RuleCard> {
  late final TextEditingController _fare;
  late final TextEditingController _km;
  String? _fareError;
  String? _kmError;


  @override
  void initState() {
    super.initState();
    final rule = widget.rule;
    _fare = TextEditingController(
      text: rule.minimumFarePaise == null
          ? ''
          : _rupees(rule.minimumFarePaise!),
    );
    _km = TextEditingController(
      text: rule.maxPickupDistanceKm == null
          ? ''
          : formatPickupKm(rule.maxPickupDistanceKm!),
    );
  }

  static String _rupees(int paise) =>
      paise % 100 == 0 ? '${paise ~/ 100}' : (paise / 100).toStringAsFixed(2);

  Future<void> _save({bool clear = false}) async {
    int? farePaise;
    double? km;
    String? fareError;
    String? kmError;
    if (!clear) {
      final fareText = _fare.text.trim();
      if (fareText.isNotEmpty) {
        final rupees = double.tryParse(fareText);
        fareError = rupees == null
            ? 'Enter ₹30 to ₹5,000.'
            : AppSettings.minimumFareInputError(rupees);
        if (fareError == null) {
          farePaise = (rupees! * 100).round();
        }
      }
      final kmText = _km.text.trim();
      if (kmText.isNotEmpty) {
        final value = double.tryParse(kmText);
        kmError = value == null
            ? 'Enter 0 to 10 km.'
            : AppSettings.pickupInputError(value);
        if (kmError == null) {
          km = value!;
        }
      }
    }
    setState(() {
      _fareError = fareError;
      _kmError = kmError;
    });
    if (fareError != null || kmError != null) return;
    try {
      final saved = await ref
          .read(nativeBridgeProvider)
          .setPlatformRule(
            platform: widget.rule.platform,
            minimumFarePaise: farePaise,
            maxPickupDistanceKm: km,
          );
      if (!mounted) return;
      if (clear) {
        _fare.clear();
        _km.clear();
      }
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            saved
                ? '${widget.rule.label}: ${clear ? 'using main settings' : 'rule saved'}'
                : '${widget.rule.label}: not saved',
          ),
        ),
      );
      await widget.onSaved();
    } on NativeBridgeException catch (error) {
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(content: Text('Not saved: ${error.message ?? 'error'}')),
      );
    }
  }

  @override
  void dispose() {
    _fare.dispose();
    _km.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final rule = widget.rule;
    final p = rule.platform;
    return ShyCard(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(rule.label, style: Theme.of(context).textTheme.titleMedium),
          const SizedBox(height: 2),
          Text(
            'Now: min ₹${_rupees(rule.effectiveMinimumFarePaise)} · '
            'pickup up to ${formatPickupKm(rule.effectiveMaxPickupDistanceKm)} km'
            '${rule.hasOwnRule ? '' : ' (main settings)'}',
            key: Key('platform-rule-$p-summary'),
            style: const TextStyle(color: AppColors.textSecondary),
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Expanded(
                child: TextField(
                  key: Key('platform-rule-$p-fare'),
                  controller: _fare,
                  keyboardType: const TextInputType.numberWithOptions(
                    decimal: true,
                  ),
                  inputFormatters: [
                    FilteringTextInputFormatter.allow(RegExp(r'[0-9.]')),
                  ],
                  decoration: InputDecoration(
                    labelText: 'Min fare',
                    prefixText: '₹',
                    hintText: 'main',
                    errorText: _fareError,
                    isDense: true,
                  ),
                ),
              ),
              const SizedBox(width: 10),
              Expanded(
                child: TextField(
                  key: Key('platform-rule-$p-km'),
                  controller: _km,
                  keyboardType: const TextInputType.numberWithOptions(
                    decimal: true,
                  ),
                  inputFormatters: [
                    FilteringTextInputFormatter.allow(RegExp(r'[0-9.]')),
                  ],
                  decoration: InputDecoration(
                    labelText: 'Max pickup',
                    suffixText: 'km',
                    hintText: 'main',
                    errorText: _kmError,
                    isDense: true,
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            mainAxisAlignment: MainAxisAlignment.end,
            children: [
              TextButton(
                key: Key('platform-rule-$p-clear'),
                onPressed: () => _save(clear: true),
                child: const Text('USE MAIN'),
              ),
              const SizedBox(width: 8),
              FilledButton(
                key: Key('platform-rule-$p-save'),
                onPressed: _save,
                child: const Text('SAVE'),
              ),
            ],
          ),
        ],
      ),
    );
  }
}
