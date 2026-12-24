import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/settings_switch_row.dart';
import '../../core/widgets/shy_widgets.dart';
import '../subscription/premium_state.dart';
import '../subscription/subscription_controller.dart';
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

  void _show(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _toggle(bool enable) async {
    setState(() => _busy = true);
    final result = await changeAutoReject(context, ref, enable);
    if (!mounted) return;
    setState(() => _busy = false);
    if (result != null) {
      _show(result.error ?? (enable ? 'Auto reject on' : 'Auto reject off'));
    }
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
    final premium = premiumStateOf(
      ref.watch(subscriptionStatusProvider),
      DateTime.now(),
    );
    final premiumOk = _autoRejectPremiumOk(premium, state);
    final canTurnOn = premiumOk && state.complianceAuthorized;
    // What is shown: without Premium the switch is off (owner 2026-12-24).
    final shownOn = state.enabled && premium != PremiumState.inactive;
    // Turning off what is shown on is always allowed.
    final canChange = !_busy && (shownOn || canTurnOn);
    return [
      if (!premiumOk)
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
                    : premiumOk
                    ? 'Non-eligible offers are rejected automatically'
                    : 'Premium members only',
              ),
              // Without Premium the switch shows off (owner 2026-12-24).
              value: shownOn,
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

/// Turns auto reject on (after the driver confirms) or off. Used by this page
/// and by the switch on the main Settings screen. Null = the driver cancelled.
bool _autoRejectPremiumOk(PremiumState premium, AutoRejectState state) =>
    premium == PremiumState.active ||
    (premium == PremiumState.unknown && state.premium);

Future<AutoRejectResult?> changeAutoReject(
  BuildContext context,
  WidgetRef ref,
  bool enable,
) async {
  if (enable) {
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
    if (confirmed != true) return null;
  }
  if (enable) {
    // The native token lives 1 minute: fetch a fresh one first (fail closed).
    try {
      await ref.read(subscriptionStatusProvider.notifier).refresh();
    } catch (_) {}
  }
  final result = await ref.read(autoRejectBridgeProvider).setEnabled(enable);
  ref.invalidate(autoRejectStateProvider);
  return result;
}

/// Settings main screen: Auto reject (Premium) with its own switch.
class AutoRejectSwitchRow extends ConsumerStatefulWidget {
  const AutoRejectSwitchRow({super.key});

  @override
  ConsumerState<AutoRejectSwitchRow> createState() =>
      _AutoRejectSwitchRowState();
}

class _AutoRejectSwitchRowState extends ConsumerState<AutoRejectSwitchRow> {
  bool _busy = false;
  bool _turningOff = false;

  Future<void> _toggle(bool enable) async {
    setState(() => _busy = true);
    final result = await changeAutoReject(context, ref, enable);
    if (!mounted) return;
    setState(() => _busy = false);
    if (result == null) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(
        SnackBar(
          content: Text(
            result.error ?? (enable ? 'Auto reject on' : 'Auto reject off'),
          ),
        ),
      );
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(autoRejectStateProvider).value;
    final premium = premiumStateOf(
      ref.watch(subscriptionStatusProvider),
      DateTime.now(),
    );
    final stored = state?.enabled ?? false;
    // Owner 2026-12-24: without an active subscription auto reject is off, on
    // screen and in the saved setting; after renewing, turn it on again.
    if (premium == PremiumState.inactive && stored && !_turningOff) {
      _turningOff = true;
      scheduleMicrotask(() async {
        if (mounted) await changeAutoReject(context, ref, false);
        _turningOff = false;
      });
    }
    final enabled = stored && premium != PremiumState.inactive;
    final canTurnOn =
        state != null &&
        _autoRejectPremiumOk(premium, state) &&
        state.complianceAuthorized;
    return SettingsSwitchRow(
      key: const Key('settings-autoreject'),
      switchKey: const Key('settings-autoreject-switch'),
      icon: Icons.block_outlined,
      title: 'Auto reject (Premium)',
      subtitle: state == null
          ? 'Checking…'
          : !state.complianceAuthorized
          ? 'Real taps are disabled in this build'
          : premium == PremiumState.inactive
          ? 'Off · needs an active subscription'
          : !_autoRejectPremiumOk(premium, state) && !enabled
          ? 'Premium members only'
          : enabled
          ? 'On · rejects offers that fail your fare or pickup filters'
          : 'Reject offers that fail your fare or pickup filters',
      value: enabled,
      // Turning off is always allowed, even after the subscription ends.
      onChanged: !_busy && (enabled || canTurnOn) ? _toggle : null,
      onOpen: () => Navigator.of(context)
          .push(MaterialPageRoute<void>(builder: (_) => const AutoRejectPage()))
          .then((_) => ref.invalidate(autoRejectStateProvider)),
    );
  }
}
