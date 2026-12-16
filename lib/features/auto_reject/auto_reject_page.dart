import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'auto_reject.dart';

/// Settings → Auto reject (Premium only): taps the ride app's own Reject /
/// Decline / Skip button on offers that clearly fail the driver's filters.
class AutoRejectPage extends ConsumerStatefulWidget {
  const AutoRejectPage({super.key});

  @override
  ConsumerState<AutoRejectPage> createState() => _AutoRejectPageState();
}

class _AutoRejectPageState extends ConsumerState<AutoRejectPage> {
  bool _busy = false;

  AutoRejectBridge get _bridge => ref.read(autoRejectBridgeProvider);

  void _show(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _set(bool enabled) async {
    setState(() => _busy = true);
    final result = await _bridge.setEnabled(enabled);
    if (!mounted) return;
    setState(() => _busy = false);
    ref.invalidate(autoRejectStateProvider);
    _show(result.error ?? (enabled ? 'Auto reject on' : 'Auto reject off'));
  }

  Future<void> _toggle(bool enable) async {
    if (!enable) {
      await _set(false);
      return;
    }
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        shape: RoundedRectangleBorder(
          borderRadius: BorderRadius.circular(20),
          side: const BorderSide(color: AppColors.border),
        ),
        title: const Text('Turn on auto reject?'),
        content: const Text(
          'While monitoring is running, ShyBlack will press the ride app\'s '
          'own Reject, Decline or Skip button on offers that fail your '
          'filters: a fare below your minimum, or a pickup farther than your '
          'limit.\n\n'
          'Offers it cannot read clearly are left alone. Rejecting many '
          'offers can lower your acceptance rate in the ride app.',
          style: TextStyle(color: AppColors.textSecondary, height: 1.4),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            key: const Key('autoreject-confirm'),
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Turn on'),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    await _set(true);
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(autoRejectStateProvider).value;
    return Scaffold(
      appBar: AppBar(title: const Text('Auto reject')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
          children: [
            const ScreenTitle(
              title: 'Auto reject',
              subtitle:
                  'Rejects offers that fail your fare or pickup filters. Premium only.',
            ),
            const SizedBox(height: 16),
            if (state == null)
              const Center(child: CircularProgressIndicator())
            else if (!state.available)
              const InfoBanner(
                message: 'Auto reject is not available on this device.',
                icon: Icons.error_outline,
                color: AppColors.danger,
              )
            else
              ..._content(state),
          ],
        ),
      ),
    );
  }

  List<Widget> _content(AutoRejectState state) {
    final canTurnOn = state.premium && state.complianceAuthorized;
    // Turning off is always allowed, even after the subscription ends.
    final canChange = !_busy && (state.enabled || canTurnOn);
    return [
      if (!state.premium)
        const Padding(
          padding: EdgeInsets.only(bottom: 16),
          child: InfoBanner(
            key: Key('autoreject-premium-banner'),
            message:
                'Auto reject is for Premium members. Subscribe to turn it on.',
            icon: Icons.workspace_premium_rounded,
            color: AppColors.warning,
          ),
        ),
      ShyCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SwitchListTile(
              key: const Key('autoreject-enabled'),
              contentPadding: EdgeInsets.zero,
              secondary: const Icon(
                Icons.workspace_premium_rounded,
                color: AppColors.warning,
              ),
              title: const Text('Auto reject'),
              subtitle: Text(
                !state.complianceAuthorized
                    ? 'Real taps are disabled in this build'
                    : state.premium
                    ? 'Non-eligible offers are rejected automatically'
                    : 'Premium members only',
              ),
              value: state.enabled,
              onChanged: canChange ? (value) => _toggle(value) : null,
            ),
            const Divider(color: AppColors.border),
            Text(
              'Offers rejected: ${state.rejects}',
              key: const Key('autoreject-count'),
              style: const TextStyle(color: AppColors.textSecondary),
            ),
            if (state.lastResultText != null) ...[
              const SizedBox(height: 4),
              Text(
                state.lastResultText!,
                key: const Key('autoreject-last'),
                style: const TextStyle(color: AppColors.textMuted),
              ),
            ],
          ],
        ),
      ),
      const SizedBox(height: 16),
      const InfoBanner(
        message:
            'Only offers whose fare was read below your minimum, or whose pickup '
            'was read over your limit, are rejected. Unreadable, unclear or '
            'screenshot-only offers, test mode, calls and payment apps are '
            'always left alone. It turns off after a phone restart or app update.',
        icon: Icons.shield_outlined,
        color: AppColors.info,
      ),
    ];
  }
}
