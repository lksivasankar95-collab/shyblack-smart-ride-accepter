import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/app_settings.dart';
import '../../domain/entities/monitoring_state.dart';

class UpiSafetyPage extends ConsumerWidget {
  const UpiSafetyPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final settingsAsync = ref.watch(settingsProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('UPI & banking safety')),
      body: SafeArea(
        top: false,
        child: settingsAsync.when(
          loading: () => const Center(child: CircularProgressIndicator()),
          error: (error, _) => EmptyState(
            icon: Icons.error_outline_rounded,
            title: 'Settings unavailable',
            message: '$error',
          ),
          data: (settings) => _UpiSafetyForm(settings: settings),
        ),
      ),
    );
  }
}

class _UpiSafetyForm extends ConsumerStatefulWidget {
  const _UpiSafetyForm({required this.settings});

  final AppSettings settings;

  @override
  ConsumerState<_UpiSafetyForm> createState() => _UpiSafetyFormState();
}

class _UpiSafetyFormState extends ConsumerState<_UpiSafetyForm> {
  final _formKey = GlobalKey<FormState>();
  late final TextEditingController _controller;
  bool _saving = false;
  bool _protectionBusy = false;

  @override
  void initState() {
    super.initState();
    _controller = TextEditingController(
      text: _join(widget.settings.securePackages),
    );
  }

  @override
  void didUpdateWidget(covariant _UpiSafetyForm oldWidget) {
    super.didUpdateWidget(oldWidget);
    final next = _join(widget.settings.securePackages);
    if (oldWidget.settings.securePackages != widget.settings.securePackages &&
        _normalizeText(_controller.text) != _normalizeText(next)) {
      _controller.text = next;
    }
  }

  @override
  void dispose() {
    _controller.dispose();
    super.dispose();
  }

  String _join(Iterable<String> packages) {
    final sorted = packages.toList()..sort();
    return sorted.join('\n');
  }

  String _normalizeText(String value) {
    final entries =
        value
            .split(RegExp(r'[\s,;]+'))
            .map((entry) => entry.trim().toLowerCase())
            .where((entry) => entry.isNotEmpty)
            .toSet()
            .toList()
          ..sort();
    return entries.join('\n');
  }

  String? _validate(String? value) {
    final tokens = (value ?? '').split(RegExp(r'[\s,;]+'));
    for (final token in tokens) {
      final trimmed = token.trim();
      if (trimmed.isEmpty) continue;
      if (AppSettings.normalizeSecurePackage(trimmed) == null) {
        return 'Invalid package name: $trimmed';
      }
    }
    return null;
  }

  Future<void> _apply() async {
    if (!(_formKey.currentState?.validate() ?? false)) return;
    final packages = AppSettings.normalizeSecurePackages(
      _controller.text.split(RegExp(r'[\s,;]+')),
    );
    setState(() => _saving = true);
    try {
      await ref.read(settingsProvider.notifier).setSecurePackages(packages);
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            'Protected package list saved (${packages.length} apps).',
          ),
        ),
      );
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  Future<void> _restoreDefaults() async {
    _controller.text = _join(AppSettings.defaultSecurePackages);
    await _apply();
  }

  Future<void> _toggleProtection() async {
    if (_protectionBusy) return;
    setState(() => _protectionBusy = true);
    try {
      final monitoring = ref.read(monitoringProvider);
      final notifier = ref.read(monitoringProvider.notifier);
      if (monitoring.upiProtectionActive) {
        await notifier.resumeFromUpiProtection();
      } else {
        await notifier.setUpiProtectionActive(true);
      }
      if (!mounted) return;
      ScaffoldMessenger.of(context).showSnackBar(
        SnackBar(
          content: Text(
            monitoring.upiProtectionActive
                ? 'UPI protection cleared. Monitoring resumed.'
                : 'UPI protection active. Overlay and offer capture are paused.',
          ),
        ),
      );
    } finally {
      if (mounted) setState(() => _protectionBusy = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final settings = widget.settings;
    final monitoring = ref.watch(monitoringProvider);
    final canProtect = monitoring.status != MonitoringStatus.stopped;
    return ListView(
      padding: const EdgeInsets.fromLTRB(20, 10, 20, 32),
      children: [
        const ScreenTitle(
          title: 'UPI protection',
          subtitle:
              'Pause ShyBlack before opening a payment app. Android and payment-app security warnings are controlled by those apps and are never suppressed by ShyBlack.',
        ),
        const SizedBox(height: 18),
        ShyCard(
          borderColor: monitoring.upiProtectionActive
              ? AppColors.neon.withValues(alpha: 0.5)
              : AppColors.border,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Row(
                children: [
                  Icon(
                    monitoring.upiProtectionActive
                        ? Icons.verified_user_rounded
                        : Icons.pause_circle_outline_rounded,
                    color: monitoring.upiProtectionActive
                        ? AppColors.neon
                        : AppColors.textMuted,
                    size: 26,
                  ),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Text(
                      monitoring.upiProtectionActive
                          ? 'UPI protection active'
                          : 'Pause for UPI payments',
                      style: const TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 8),
              Text(
                monitoring.upiProtectionActive
                    ? 'The floating panel is hidden and offer capture is paused. Monitoring resumes only when you tap Resume monitoring.'
                    : 'Hides the floating panel and suspends offer capture until you explicitly resume. Use this before opening Google Pay, PhonePe, Paytm or a banking app.',
                style: const TextStyle(
                  fontSize: 10.5,
                  height: 1.45,
                  color: AppColors.textMuted,
                ),
              ),
              const SizedBox(height: 14),
              SizedBox(
                width: double.infinity,
                child: FilledButton.icon(
                  onPressed: canProtect && !_protectionBusy
                      ? _toggleProtection
                      : null,
                  icon: Icon(
                    monitoring.upiProtectionActive
                        ? Icons.play_arrow_rounded
                        : Icons.shield_outlined,
                  ),
                  label: Text(
                    monitoring.upiProtectionActive
                        ? 'Resume monitoring'
                        : 'Activate UPI protection',
                  ),
                ),
              ),
              if (!canProtect) ...[
                const SizedBox(height: 8),
                const Text(
                  'Start monitoring before activating UPI protection.',
                  style: TextStyle(
                    fontSize: 10,
                    color: AppColors.textMuted,
                  ),
                ),
              ],
            ],
          ),
        ),
        const SizedBox(height: 12),
        ShyCard(
          borderColor: AppColors.warning.withValues(alpha: 0.35),
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Row(
                children: [
                  Icon(
                    Icons.warning_amber_rounded,
                    color: AppColors.warning,
                    size: 22,
                  ),
                  SizedBox(width: 10),
                  Expanded(
                    child: Text(
                      'Android security alerts',
                      style: TextStyle(
                        fontSize: 13,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                  ),
                ],
              ),
              const SizedBox(height: 8),
              const Text(
                'Google Pay or your device security software may warn about apps with Accessibility access. ShyBlack cannot hide, dismiss or bypass those warnings. If a payment app is blocked, disable ShyBlack Accessibility in Android Settings, restart the payment app and retry.',
                style: TextStyle(
                  fontSize: 10.5,
                  height: 1.45,
                  color: AppColors.textMuted,
                ),
              ),
              const SizedBox(height: 10),
              OutlinedButton.icon(
                onPressed: () =>
                    ref.read(nativeBridgeProvider).openAccessibilitySettings(),
                icon: const Icon(Icons.settings_accessibility_rounded, size: 18),
                label: const Text('Open Accessibility settings'),
              ),
            ],
          ),
        ),
        const SizedBox(height: 18),
        ShyCard(
          borderColor: AppColors.neon.withValues(alpha: 0.25),
          child: Row(
            children: [
              const Icon(
                Icons.shield_outlined,
                color: AppColors.neon,
                size: 30,
              ),
              const SizedBox(width: 14),
              const Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    Text(
                      'Automatic safe pause',
                      style: TextStyle(
                        fontSize: 14,
                        fontWeight: FontWeight.w800,
                      ),
                    ),
                    SizedBox(height: 4),
                    Text(
                      'The overlay disappears, pending captures are cancelled and offer processing is suspended. '
                      'Detection restores automatically after you leave the protected app.',
                      style: TextStyle(
                        fontSize: 10.5,
                        height: 1.4,
                        color: AppColors.textMuted,
                      ),
                    ),
                  ],
                ),
              ),
              const SizedBox(width: 8),
              Switch(
                value: settings.upiProtectionEnabled,
                onChanged: (value) => ref
                    .read(settingsProvider.notifier)
                    .setUpiProtectionEnabled(value),
              ),
            ],
          ),
        ),
        const SizedBox(height: 18),
        ShyCard(
          padding: EdgeInsets.zero,
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              const Padding(
                padding: EdgeInsets.fromLTRB(16, 16, 16, 6),
                child: Text(
                  'PROTECTED APPS',
                  style: TextStyle(
                    fontSize: 9,
                    letterSpacing: 1.4,
                    fontWeight: FontWeight.w800,
                    color: AppColors.neon,
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
                child: Text(
                  settings.upiProtectionEnabled
                      ? '${settings.securePackageCount} package(s) trigger safe pause.'
                      : 'Protection is off. The overlay can appear over payment apps.',
                  style: const TextStyle(
                    fontSize: 10.5,
                    height: 1.4,
                    color: AppColors.textMuted,
                  ),
                ),
              ),
              Padding(
                padding: const EdgeInsets.fromLTRB(16, 0, 16, 16),
                child: Wrap(
                  spacing: 6,
                  runSpacing: 6,
                  children: [
                    for (final package
                        in settings.securePackages.toList()..sort())
                      _PackageChip(label: package),
                  ],
                ),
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
                  'Package names',
                  style: TextStyle(fontSize: 14, fontWeight: FontWeight.w800),
                ),
                const SizedBox(height: 4),
                const Text(
                  'One Android package per line, or separate them with commas. Sub-packages are covered automatically.',
                  style: TextStyle(
                    fontSize: 10.5,
                    height: 1.4,
                    color: AppColors.textMuted,
                  ),
                ),
                const SizedBox(height: 12),
                TextFormField(
                  controller: _controller,
                  minLines: 4,
                  maxLines: 8,
                  autocorrect: false,
                  enableSuggestions: false,
                  keyboardType: TextInputType.multiline,
                  style: const TextStyle(fontSize: 12, height: 1.5),
                  decoration: const InputDecoration(
                    hintText:
                        'com.google.android.apps.nbu.paisa.user\ncom.phonepe.app\nnet.one97.paytm',
                  ),
                  validator: _validate,
                ),
                const SizedBox(height: 14),
                Row(
                  children: [
                    Expanded(
                      child: OutlinedButton(
                        onPressed: _saving ? null : _restoreDefaults,
                        child: const Text('Restore defaults'),
                      ),
                    ),
                    const SizedBox(width: 10),
                    Expanded(
                      child: FilledButton(
                        onPressed: _saving ? null : _apply,
                        child: Text(_saving ? 'Saving...' : 'Save list'),
                      ),
                    ),
                  ],
                ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 16),
        const ShyCard(
          child: Row(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Icon(Icons.lock_outline_rounded, color: AppColors.neon, size: 22),
              SizedBox(width: 12),
              Expanded(
                child: Text(
                  'ShyBlack does not read payment screens, OTPs, PINs, QR codes or account data. '
                  'Only the foreground package name is used to suspend the overlay. No payment is ever performed.',
                  style: TextStyle(
                    fontSize: 10.5,
                    height: 1.45,
                    color: AppColors.textMuted,
                  ),
                ),
              ),
            ],
          ),
        ),
      ],
    );
  }
}

class _PackageChip extends StatelessWidget {
  const _PackageChip({required this.label});

  final String label;

  @override
  Widget build(BuildContext context) {
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 5),
      decoration: BoxDecoration(
        color: AppColors.neon.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(8),
        border: Border.all(color: AppColors.neon.withValues(alpha: 0.22)),
      ),
      child: Text(
        label,
        style: const TextStyle(
          fontSize: 9.5,
          fontWeight: FontWeight.w600,
          color: AppColors.textSecondary,
        ),
      ),
    );
  }
}
