import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/app_settings.dart';

class PickupDistanceSettingsPage extends ConsumerWidget {
  const PickupDistanceSettingsPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settingsAsync = ref.watch(settingsProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Pickup distance')),
      body: SafeArea(
        top: false,
        child: settingsAsync.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => EmptyState(
            icon: Icons.error_outline_rounded,
            title: 'Settings unavailable',
            message: '$error',
          ),
          data: (settings) => _PickupDistanceForm(settings: settings),
        ),
      ),
    );
  }
}

class _PickupDistanceForm extends ConsumerStatefulWidget {
  const _PickupDistanceForm({required this.settings});

  final AppSettings settings;

  @override
  ConsumerState<_PickupDistanceForm> createState() =>
      _PickupDistanceFormState();
}

class _PickupDistanceFormState extends ConsumerState<_PickupDistanceForm> {
  static const _presets = <double>[1, 2, 3, 5, 10];

  final _formKey = GlobalKey<FormState>();
  late final TextEditingController _controller;
  bool _saving = false;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(
      text: _formatDistance(widget.settings.maxPickupDistanceKm),
    );
  }

  @override
  void didUpdateWidget(covariant _PickupDistanceForm oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (oldWidget.settings.maxPickupDistanceKm !=
            widget.settings.maxPickupDistanceKm &&
        _parse(_controller.text) != widget.settings.maxPickupDistanceKm) {
      _controller.text = _formatDistance(
        widget.settings.maxPickupDistanceKm,
      );
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  String _formatDistance(double km) {
    return km == km.roundToDouble()
        ? km.toStringAsFixed(0)
        : km.toStringAsFixed(2);
  }

  double? _parse(String value) {
    final cleaned = value.trim().replaceAll(',', '.');
    if (!RegExp(r'^\d+(\.\d{1,2})?$').hasMatch(cleaned)) return null;
    final parsed = double.tryParse(cleaned);
    if (parsed == null || !parsed.isFinite || parsed <= 0) return null;
    return parsed;
  }

  String? _validate(String? value) {
    final text = value?.trim() ?? '';
    if (text.isEmpty) return 'Enter a pickup distance.';
    final cleaned = text.replaceAll(',', '.');
    if (!RegExp(r'^\d+(\.\d{1,2})?$').hasMatch(cleaned)) {
      return 'Use a valid distance in kilometres (up to 2 decimals).';
    }
    final parsed = double.tryParse(cleaned);
    if (parsed == null || !parsed.isFinite) {
      return 'Use a valid distance in kilometres (up to 2 decimals).';
    }
    if (parsed <= 0) return 'Pickup distance must be greater than 0 km.';
    if (parsed > AppSettings.maxPickupDistanceLimitKm) {
      return 'Pickup distance cannot exceed '
          '${AppSettings.maxPickupDistanceLimitKm.toStringAsFixed(0)} km.';
    }
    return null;
  }

  Future<void> _apply() async {
    if (!(_formKey.currentState?.validate() ?? false)) return;
    final km = _parse(_controller.text);
    if (km == null) return;
    setState(() => _saving = true);
    try {
      await ref.read(settingsProvider.notifier).applyPickupDistance(km);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            'Pickup distance saved: ${_formatDistance(km)} km. '
            'New detections use it immediately.',
          ),
        ),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final current = widget.settings.maxPickupDistanceKm;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 10, 20, 32),
      children: [
        const ScreenTitle(
          title: 'Your pickup range',
          subtitle:
              'Offers farther than this distance from you are rejected on device.',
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
                    'ACTIVE PICKUP RANGE',
                    style: TextStyle(
                      fontSize: 9,
                      letterSpacing: 1.4,
                      fontWeight: FontWeight.w800,
                      color: AppColors.neon,
                    ),
                  ),
                  const SizedBox(height: 6),
                  Text(
                    '${_formatDistance(current)} km',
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
                Icons.near_me_outlined,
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
                  'Set pickup distance',
                  style: TextStyle(fontSize: 15, fontWeight: FontWeight.w800),
                ),
                const SizedBox(height: 4),
                const Text(
                  'Enter any positive distance in kilometres. Decimals are supported.',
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
                    LengthLimitingTextInputFormatter(6),
                  ],
                  style: const TextStyle(
                    fontSize: 22,
                    fontWeight: FontWeight.w800,
                    letterSpacing: -0.5,
                  ),
                  decoration: const InputDecoration(
                    suffixText: 'km',
                    hintText: '2',
                    helperText: 'Default is 2 km',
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
                        label: Text('${preset.toStringAsFixed(0)} km'),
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
        const SizedBox(height: 16),
        const InfoBanner(
          icon: Icons.storage_rounded,
          color: AppColors.neon,
          message:
              'The pickup range is stored locally in SQLite and retained after restart. The Android service receives the same value for background filtering.',
        ),
      ],
    );
  }
}
