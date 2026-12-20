import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'action_capabilities.dart';

/// Settings → Action providers: capability diagnostics plus the provider
/// choice. Only a SUPPORTED provider can be chosen; Shizuku and privileged
/// input are shown with their real status and stay disabled.
class ActionCapabilitiesPage extends ConsumerWidget {
  const ActionCapabilitiesPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(actionCapabilitiesProvider);
    return Scaffold(
      appBar: AppBar(title: const Text('Action providers')),
      body: SafeArea(
        top: false,
        child: RefreshIndicator(
          onRefresh: () async {
            ref.invalidate(shizukuStatusProvider);
            ref.invalidate(actionCapabilitiesProvider);
            await ref.read(actionCapabilitiesProvider.future);
          },
          child: ListView(
            padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
            children: [
              const ScreenTitle(
                title: 'Action providers',
                subtitle:
                    'How ShyBlack may tap an accept control, and what this phone actually supports.',
              ),
              const SizedBox(height: 16),
              async.when(
                loading: () => const Padding(
                  padding: EdgeInsets.all(24),
                  child: Center(child: CircularProgressIndicator()),
                ),
                error: (e, _) => Text('Unavailable: $e'),
                data: (caps) => _Body(caps: caps),
              ),
            ],
          ),
        ),
      ),
    );
  }
}

class _Body extends ConsumerWidget {
  const _Body({required this.caps});
  final ActionCapabilities caps;

  bool _selectable(ActionProviderPreference p) {
    String? provider;
    switch (p) {
      case ActionProviderPreference.automatic:
      case ActionProviderPreference.manualOnly:
        return true;
      case ActionProviderPreference.accessibility:
        provider = 'accessibility';
      case ActionProviderPreference.shizuku:
        provider = 'shizuku';
      case ActionProviderPreference.privilegedInput:
        provider = 'privilegedInput';
    }
    return caps.providers.any(
      (c) => c.provider == provider && c.status == CapabilityStatus.supported,
    );
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    if (caps.error != null) {
      return InfoBanner(
        message: 'Capability check unavailable (${caps.error}).',
      );
    }
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        ShyCard(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              _kv('Android', '${caps.androidRelease} (API ${caps.sdkInt})'),
              _kv('Active provider', caps.activeProvider ?? 'none (manual)'),
              _kv('Selection reason', caps.activeReason),
              _kv('Last dispatch selection', caps.lastProvider ?? '—'),
              _kv('Last selection reason', caps.lastReason ?? '—'),
            ],
          ),
        ),
        const SizedBox(height: 12),
        const SectionHeader(title: 'Capabilities'),
        for (final c in caps.providers)
          Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: ShyCard(
              key: ValueKey('cap-${c.provider}'),
              child: Row(
                children: [
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          c.label,
                          style: const TextStyle(fontWeight: FontWeight.w700),
                        ),
                        const SizedBox(height: 4),
                        Text(
                          c.reason,
                          style: const TextStyle(
                            color: AppColors.textSecondary,
                            fontSize: 12,
                          ),
                        ),
                      ],
                    ),
                  ),
                  _StatusChip(status: c.status),
                ],
              ),
            ),
          ),
        const SizedBox(height: 12),
        const SectionHeader(title: 'Preferred provider'),
        ShyCard(
          padding: const EdgeInsets.symmetric(vertical: 6),
          child: RadioGroup<ActionProviderPreference>(
            groupValue: caps.preference,
            onChanged: (p) async {
              if (p == null || !_selectable(p)) return;
              await ref.read(actionCapabilitiesBridgeProvider).setPreference(p);
              ref.invalidate(actionCapabilitiesProvider);
            },
            child: Column(
              children: [
                for (final p in ActionProviderPreference.values)
                  RadioListTile<ActionProviderPreference>(
                    key: ValueKey('pref-${p.wire}'),
                    value: p,
                    enabled: _selectable(p),
                    title: Text(p.label),
                  ),
              ],
            ),
          ),
        ),
        const SizedBox(height: 8),
        const Text(
          'Shizuku and privileged input are never used to tap ride apps (Shizuku may still be connected, '
          'for status only): the only ways they could tap '
          'are hidden-API or shell input injection, which make a tap look like a real finger to apps '
          'that ignore accessibility input. Automatic selection uses the accessibility gesture only. '
          'A tap being sent is never shown as an accepted ride; only the ride app\'s own confirmation '
          'screen counts.',
          style: TextStyle(color: AppColors.textSecondary, fontSize: 12),
        ),
        const SizedBox(height: 16),
        const SectionHeader(title: 'Shizuku connection'),
        const ShizukuCard(),
        const SizedBox(height: 16),
        const SectionHeader(title: 'Platforms'),
        for (final p in caps.platforms)
          Padding(
            padding: const EdgeInsets.only(bottom: 8),
            child: ShyCard(
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.start,
                children: [
                  Text(
                    '${p.name} — ${p.level}',
                    style: const TextStyle(fontWeight: FontWeight.w700),
                  ),
                  const SizedBox(height: 4),
                  Text(
                    p.packages.isEmpty ? 'No package' : p.packages.join(', '),
                    style: const TextStyle(
                      color: AppColors.textSecondary,
                      fontSize: 12,
                    ),
                  ),
                  Text(
                    p.note,
                    style: const TextStyle(
                      color: AppColors.textMuted,
                      fontSize: 12,
                    ),
                  ),
                ],
              ),
            ),
          ),
      ],
    );
  }

  Widget _kv(String k, String v) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 3),
    child: Row(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        SizedBox(
          width: 160,
          child: Text(
            k,
            style: const TextStyle(color: AppColors.textSecondary),
          ),
        ),
        Expanded(child: Text(v)),
      ],
    ),
  );
}

class _StatusChip extends StatelessWidget {
  const _StatusChip({required this.status});
  final CapabilityStatus status;

  @override
  Widget build(BuildContext context) {
    final color = switch (status) {
      CapabilityStatus.supported => AppColors.neon,
      CapabilityStatus.notInstalled => AppColors.textMuted,
      CapabilityStatus.notVerified => AppColors.info,
      _ => AppColors.warning,
    };
    return Container(
      padding: const EdgeInsets.symmetric(horizontal: 10, vertical: 4),
      decoration: BoxDecoration(
        border: Border.all(color: color),
        borderRadius: BorderRadius.circular(12),
      ),
      child: Text(
        status.wire,
        style: TextStyle(
          color: color,
          fontSize: 11,
          fontWeight: FontWeight.w700,
        ),
      ),
    );
  }
}

/// Shizuku connection/authorization (official API). Shows the real state,
/// the Android-version compatibility label, and a permission button only
/// when Shizuku is running and asks for it. It never offers Shizuku as a
/// way to tap: the input route is stated as unsupported.
class ShizukuCard extends ConsumerWidget {
  const ShizukuCard({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final async = ref.watch(shizukuStatusProvider);
    return ShyCard(
      key: const ValueKey('shizuku-card'),
      child: async.when(
        loading: () => const Padding(
          padding: EdgeInsets.all(12),
          child: Center(child: CircularProgressIndicator()),
        ),
        error: (e, _) => Text('Unavailable: $e'),
        data: (s) => Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              s.headline,
              key: const ValueKey('shizuku-headline'),
              style: const TextStyle(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 6),
            _line('State', s.state),
            _line(
              'Android support',
              s.compatibility == 'DOCUMENTED'
                  ? 'Documented by the official Shizuku release'
                  : 'Not verified on this Android version (official Shizuku '
                        'documents up to Android 16 QPR1)',
            ),
            if (s.serverVersion != null)
              _line('Server', 'v${s.serverVersion} (${s.serverMode})'),
            _line('Permission', s.permissionGranted ? 'Granted' : 'Not granted'),
            _line(
              'Tapping ride apps',
              'Not supported — Shizuku can only tap through hidden-API or '
                  'shell input injection, which ShyBlack does not use.',
            ),
            if (s.error != null) _line('Error', s.error!),
            if (s.canRequestPermission) ...[
              const SizedBox(height: 8),
              FilledButton(
                key: const ValueKey('shizuku-request'),
                onPressed: () async {
                  await ref.read(shizukuBridgeProvider).requestPermission();
                  ref.invalidate(shizukuStatusProvider);
                  ref.invalidate(actionCapabilitiesProvider);
                },
                child: const Text('Request Shizuku permission'),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _line(String k, String v) => Padding(
    padding: const EdgeInsets.symmetric(vertical: 2),
    child: Text(
      '$k: $v',
      style: const TextStyle(color: AppColors.textSecondary, fontSize: 12),
    ),
  );
}
