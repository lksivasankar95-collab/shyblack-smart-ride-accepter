import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'multi_clicker.dart';

/// Settings → Multi-clicker. Owner request 2026-12-17: one clicker per
/// platform. Turn the Multi-clicker on, pick a platform, and set that
/// platform's own points and tap count. A platform's points tap only while
/// that platform's offer card is on screen.
class MultiClickerPage extends ConsumerStatefulWidget {
  const MultiClickerPage({super.key});

  @override
  ConsumerState<MultiClickerPage> createState() => _MultiClickerPageState();
}

/// Shared polling, snackbars and writes for both clicker pages.
mixin _ClickerPageMixin<T extends ConsumerStatefulWidget> on ConsumerState<T>
    implements WidgetsBindingObserver {
  Timer? _poll;
  bool _busy = false;

  void _startPolling() {
    WidgetsBinding.instance.addObserver(this);
    // Live status, tap count and points saved from the drag marker.
    _poll = Timer.periodic(
      const Duration(seconds: 1),
      (_) => ref.invalidate(multiClickerStateProvider),
    );
  }

  void _stopPolling() {
    _poll?.cancel();
    WidgetsBinding.instance.removeObserver(this);
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      ref.invalidate(multiClickerStateProvider);
    }
  }

  void _show(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<bool> _apply(
    Future<MultiClickerResult> Function() write, {
    String? ok,
  }) async {
    setState(() => _busy = true);
    final result = await write();
    if (!mounted) return false;
    setState(() => _busy = false);
    ref.invalidate(multiClickerStateProvider);
    if (result.error != null) {
      _show(result.error!);
      return false;
    }
    if (ok != null) _show(ok);
    return true;
  }

  MultiClickerBridge get _bridge => ref.read(multiClickerBridgeProvider);
}

class _MultiClickerPageState extends ConsumerState<MultiClickerPage>
    with WidgetsBindingObserver, _ClickerPageMixin {
  final _interval = TextEditingController();
  bool _intervalSeeded = false;

  @override
  void initState() {
    super.initState();
    _startPolling();
  }

  @override
  void dispose() {
    _stopPolling();
    _interval.dispose();
    super.dispose();
  }

  Future<void> _toggle(bool enable) async {
    if (!enable) {
      await _apply(() => _bridge.setEnabled(false), ok: 'Multi-clicker off');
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
        title: const Text('Turn on multi-clicker?'),
        content: const Text(
          'While monitoring is running, each platform\'s points are tapped only '
          'while that platform\'s own offer card is on screen: Uber points only '
          'on Uber offers, Rapido points only on Rapido offers, Ola points only '
          'on Ola offers. With no offer on screen it does not tap. It does not '
          'read the fare, so it can accept any ride or press any button that '
          'appears under a point.\n\n'
          'It pauses during phone calls, in payment apps, with the screen off, '
          'and skips points over any other app. Press Stop monitoring or turn '
          'this off to stop.',
          style: TextStyle(color: AppColors.textSecondary, height: 1.4),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('Cancel'),
          ),
          FilledButton(
            key: const Key('multiclicker-confirm'),
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('Turn on'),
          ),
        ],
      ),
    );
    if (confirmed != true) return;
    await _apply(() => _bridge.setEnabled(true), ok: 'Multi-clicker on');
  }

  Future<void> _saveInterval(MultiClickerState state) async {
    final ms = int.tryParse(_interval.text.trim());
    if (ms == null || ms < state.minIntervalMs || ms > state.maxIntervalMs) {
      _show(
        'Interval must be ${state.minIntervalMs}–${state.maxIntervalMs} ms',
      );
      return;
    }
    await _apply(() => _bridge.setInterval(ms), ok: 'Interval saved: $ms ms');
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(multiClickerStateProvider).value;
    if (state != null && state.available && !_intervalSeeded) {
      _intervalSeeded = true;
      _interval.text = state.intervalMs.toString();
    }
    return Scaffold(
      appBar: AppBar(title: const Text('Multi-clicker')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
          children: [
            const ScreenTitle(
              title: 'Multi-clicker',
              subtitle:
                  'Each platform has its own clicker. Its points tap only on that platform\'s offers.',
            ),
            const SizedBox(height: 16),
            if (state == null)
              const Center(child: CircularProgressIndicator())
            else if (!state.available)
              const InfoBanner(
                message: 'Multi-clicker is not available on this device.',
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

  List<Widget> _content(MultiClickerState state) {
    final statusColor = state.status == 'tap' || state.status == 'tap_in_flight'
        ? AppColors.neon
        : state.enabled
        ? AppColors.warning
        : AppColors.textMuted;
    return [
      ShyCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            SwitchListTile(
              key: const Key('multiclicker-enabled'),
              contentPadding: EdgeInsets.zero,
              title: const Text('Multi-clicker'),
              secondary: const Icon(
                Icons.workspace_premium_rounded,
                color: AppColors.warning,
              ),
              subtitle: Text(
                !state.complianceAuthorized
                    ? 'Real taps are disabled in this build'
                    : !state.premium
                    ? 'Premium members only'
                    : 'Taps only while an offer is on screen, until you stop monitoring',
              ),
              value: state.enabled,
              // Turning off is always allowed; turning on needs Premium.
              onChanged:
                  _busy ||
                      !state.complianceAuthorized ||
                      (!state.premium && !state.enabled)
                  ? null
                  : (value) => _toggle(value),
            ),
            if (!state.premium)
              const Padding(
                padding: EdgeInsets.only(top: 4, bottom: 8),
                child: InfoBanner(
                  key: Key('multiclicker-premium-banner'),
                  message:
                      'Multi-clicker is for Premium members. Subscribe to turn it on.',
                  icon: Icons.workspace_premium_rounded,
                  color: AppColors.warning,
                ),
              ),
            SwitchListTile(
              key: const Key('multiclicker-show-ui'),
              contentPadding: EdgeInsets.zero,
              title: const Text('Show clicker on screen'),
              secondary: Icon(
                state.showUi
                    ? Icons.visibility_rounded
                    : Icons.visibility_off_rounded,
                color: AppColors.neon,
              ),
              subtitle: Text(
                state.showUi
                    ? 'Green rings, and a flash on every tap: green = tap sent, red = tap cancelled'
                    : 'Hidden. The clicker still taps the same way.',
              ),
              value: state.showUi,
              onChanged: _busy
                  ? null
                  : (value) => _apply(
                      () => _bridge.setShowUi(value),
                      ok: value ? 'Clicker shown on screen' : 'Clicker hidden',
                    ),
            ),
            const Divider(color: AppColors.border),
            Text(
              key: const Key('multiclicker-status'),
              !state.serviceRunning
                  ? 'Accessibility service is not running'
                  : state.statusText ?? 'Starting…',
              style: TextStyle(color: statusColor, fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 4),
            Text(
              'Taps since the service started: ${state.taps}',
              style: const TextStyle(color: AppColors.textSecondary),
            ),
          ],
        ),
      ),
      const SizedBox(height: 16),
      ShyCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text(
              'Platforms',
              style: TextStyle(fontWeight: FontWeight.w700),
            ),
            if (!state.enabled)
              const Padding(
                key: Key('multiclicker-platforms-hint'),
                padding: EdgeInsets.symmetric(vertical: 8),
                child: Text(
                  'Turn on the Multi-clicker to choose a platform and set its clicker.',
                  style: TextStyle(color: AppColors.textSecondary),
                ),
              )
            else
              for (final p in state.platforms)
                ListTile(
                  key: Key('multiclicker-platform-${p.platform}'),
                  contentPadding: EdgeInsets.zero,
                  enabled: p.supported,
                  leading: CircleAvatar(
                    radius: 16,
                    backgroundColor: p.supported && p.enabled
                        ? AppColors.neonSoft
                        : AppColors.border,
                    child: Text(
                      p.label.isEmpty ? '?' : p.label[0],
                      style: TextStyle(
                        color: p.supported && p.enabled
                            ? AppColors.neon
                            : AppColors.textMuted,
                      ),
                    ),
                  ),
                  title: Text(p.label),
                  subtitle: Text(p.summary),
                  trailing: p.supported
                      ? const Icon(Icons.chevron_right_rounded)
                      : null,
                  onTap: p.supported
                      ? () => Navigator.of(context).push(
                          MaterialPageRoute<void>(
                            builder: (_) =>
                                ClickerPlatformPage(platform: p.platform),
                          ),
                        )
                      : null,
                ),
          ],
        ),
      ),
      const SizedBox(height: 16),
      ShyCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text(
              'Time between taps',
              style: TextStyle(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 8),
            _numberField(
              _interval,
              'Milliseconds (${state.minIntervalMs}–${state.maxIntervalMs})',
              'multiclicker-interval',
            ),
            const SizedBox(height: 12),
            SecondaryButton(
              key: const Key('multiclicker-save-interval'),
              label: 'Save interval',
              onPressed: _busy ? null : () => _saveInterval(state),
            ),
          ],
        ),
      ),
      const SizedBox(height: 16),
      const InfoBanner(
        icon: Icons.shield_outlined,
        color: AppColors.warning,
        message:
            'Never taps in payment apps, during calls, with the screen off, over '
            'ShyBlack or any non-ride app, or while ShyBlack is handling an offer. '
            'Turns itself off after a phone restart or app update. Uber and Ola '
            'have ignored accessibility taps on this phone before.',
      ),
    ];
  }
}

/// One platform's own clicker: its points, and Unlimited or a tap count.
class ClickerPlatformPage extends ConsumerStatefulWidget {
  const ClickerPlatformPage({super.key, required this.platform});

  /// Wire name, e.g. "uber".
  final String platform;

  @override
  ConsumerState<ClickerPlatformPage> createState() =>
      _ClickerPlatformPageState();
}

class _ClickerPlatformPageState extends ConsumerState<ClickerPlatformPage>
    with WidgetsBindingObserver, _ClickerPageMixin {
  final _x = TextEditingController();
  final _y = TextEditingController();
  final _count = TextEditingController();
  bool _countSeeded = false;

  String get _wire => widget.platform;

  @override
  void initState() {
    super.initState();
    _startPolling();
  }

  @override
  void dispose() {
    _stopPolling();
    _x.dispose();
    _y.dispose();
    _count.dispose();
    super.dispose();
  }

  Future<void> _addManual(MultiClickerState state, ClickerPlatform p) async {
    final x = int.tryParse(_x.text.trim());
    final y = int.tryParse(_y.text.trim());
    if (x == null || y == null) {
      _show('Enter whole numbers for X and Y');
      return;
    }
    final w = state.displayWidth;
    final h = state.displayHeight;
    if (w != null && h != null && (x < 0 || y < 0 || x >= w || y >= h)) {
      _show('X must be 0–${w - 1} and Y 0–${h - 1}');
      return;
    }
    final saved = await _apply(
      () => _bridge.addPoint(_wire, x, y),
      ok: '${p.label} point ${p.points.length + 1} added: X $x, Y $y',
    );
    if (saved) {
      _x.clear();
      _y.clear();
    }
  }

  Future<void> _setUnlimited(MultiClickerState state, bool unlimited) async {
    if (unlimited) {
      await _apply(
        () => _bridge.setPlatformMode(_wire, unlimited: true),
        ok: 'Unlimited taps',
      );
      return;
    }
    await _saveCount(state);
  }

  Future<void> _saveCount(MultiClickerState state) async {
    final count = int.tryParse(_count.text.trim());
    if (count == null || count < state.minCount || count > state.maxCount) {
      _show('Tap count must be ${state.minCount}–${state.maxCount}');
      return;
    }
    await _apply(
      () => _bridge.setPlatformMode(_wire, unlimited: false, count: count),
      ok: '$count taps per offer',
    );
  }

  Future<void> _drag(ClickerPlatform p, {int? index}) async {
    final error = await _bridge.startPositioning(_wire, index: index);
    if (error != null) {
      _show(error);
      return;
    }
    _show(
      'Drag the green circle onto the ${p.label} button, then press Save on '
      'the top bar. You can switch to ${p.label} first.',
    );
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(multiClickerStateProvider).value;
    final p = state?.platform(_wire);
    if (p != null && !_countSeeded) {
      _countSeeded = true;
      _count.text = p.count.toString();
    }
    return Scaffold(
      appBar: AppBar(title: Text('${p?.label ?? 'Platform'} clicker')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
          children: [
            if (state == null)
              const Center(child: CircularProgressIndicator())
            else if (p == null || !p.supported)
              const InfoBanner(
                message: 'This platform cannot have a clicker yet.',
                icon: Icons.error_outline,
                color: AppColors.danger,
              )
            else
              ..._content(state, p),
          ],
        ),
      ),
    );
  }

  List<Widget> _content(MultiClickerState state, ClickerPlatform p) {
    final canEdit = !_busy && state.serviceRunning;
    final full = p.points.length >= state.maxPoints;
    return [
      ShyCard(
        child: SwitchListTile(
          key: const Key('clicker-platform-enabled'),
          contentPadding: EdgeInsets.zero,
          title: Text('Use the clicker on ${p.label}'),
          subtitle: Text(
            'Taps only while a ${p.label} offer card is on screen, never on another app\'s offer.',
          ),
          value: p.enabled,
          onChanged: _busy
              ? null
              : (value) => _apply(
                  () => _bridge.setPlatformEnabled(_wire, value),
                  ok: value
                      ? '${p.label} clicker on'
                      : '${p.label} clicker off',
                ),
        ),
      ),
      const SizedBox(height: 16),
      ShyCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            const Text(
              'Taps per offer',
              style: TextStyle(fontWeight: FontWeight.w700),
            ),
            RadioGroup<bool>(
              groupValue: p.unlimited,
              onChanged: (value) {
                if (_busy || value == null) return;
                _setUnlimited(state, value);
              },
              child: const Column(
                children: [
                  RadioListTile<bool>(
                    key: Key('clicker-unlimited'),
                    contentPadding: EdgeInsets.zero,
                    value: true,
                    title: Text('Unlimited'),
                    subtitle: Text(
                      'Keeps tapping until the offer is gone. The count is not used.',
                    ),
                  ),
                  RadioListTile<bool>(
                    key: Key('clicker-count-mode'),
                    contentPadding: EdgeInsets.zero,
                    value: false,
                    title: Text('Set tap count'),
                    subtitle: Text('Stops after this many taps on each offer.'),
                  ),
                ],
              ),
            ),
            const SizedBox(height: 8),
            TextField(
              key: const Key('clicker-count'),
              controller: _count,
              enabled: !p.unlimited,
              keyboardType: TextInputType.number,
              inputFormatters: [FilteringTextInputFormatter.digitsOnly],
              decoration: InputDecoration(
                labelText:
                    'Taps per offer (${state.minCount}–${state.maxCount})',
              ),
            ),
            const SizedBox(height: 12),
            SecondaryButton(
              key: const Key('clicker-save-count'),
              label: 'Save tap count',
              onPressed: _busy || p.unlimited ? null : () => _saveCount(state),
            ),
          ],
        ),
      ),
      const SizedBox(height: 16),
      ShyCard(
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            Text(
              '${p.label} tap points (${p.points.length} of ${state.maxPoints})',
              key: const Key('multiclicker-count'),
              style: const TextStyle(fontWeight: FontWeight.w700),
            ),
            if (state.displayWidth != null)
              Text(
                'Screen: ${state.displayWidth} × ${state.displayHeight} px · tapped in order 1, 2, 3 …',
                style: const TextStyle(color: AppColors.textMuted),
              ),
            Text(
              state.showUi
                  ? 'After Start monitoring, each point shows as a green ring marked ${p.label[0]}1, ${p.label[0]}2 … that flashes on every tap.'
                  : 'Points are hidden on screen (Show clicker on screen is off).',
              key: const Key('multiclicker-green-hint'),
              style: const TextStyle(color: AppColors.neon),
            ),
            const SizedBox(height: 8),
            if (p.points.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 8),
                child: Text(
                  'No points yet. Add one by dragging or by typing X and Y.',
                  style: TextStyle(color: AppColors.textSecondary),
                ),
              ),
            for (var i = 0; i < p.points.length; i++)
              ListTile(
                key: Key('multiclicker-point-$i'),
                contentPadding: EdgeInsets.zero,
                dense: true,
                leading: CircleAvatar(
                  radius: 14,
                  backgroundColor: AppColors.neonSoft,
                  child: Text(
                    '${p.label[0]}${i + 1}',
                    style: const TextStyle(color: AppColors.neon, fontSize: 11),
                  ),
                ),
                title: Text('X ${p.points[i].x}, Y ${p.points[i].y}'),
                trailing: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    IconButton(
                      key: Key('multiclicker-move-$i'),
                      tooltip: 'Move by dragging',
                      icon: const Icon(Icons.open_with_rounded),
                      onPressed: canEdit ? () => _drag(p, index: i) : null,
                    ),
                    IconButton(
                      key: Key('multiclicker-delete-$i'),
                      tooltip: 'Delete',
                      icon: const Icon(
                        Icons.delete_outline,
                        color: AppColors.danger,
                      ),
                      onPressed: _busy
                          ? null
                          : () => _apply(
                              () => _bridge.removePoint(_wire, i),
                              ok: '${p.label} point ${i + 1} deleted',
                            ),
                    ),
                  ],
                ),
              ),
            const SizedBox(height: 12),
            PrimaryButton(
              key: const Key('multiclicker-drag'),
              label: full
                  ? 'All ${state.maxPoints} points used'
                  : 'Add point by dragging',
              icon: Icons.add_location_alt_outlined,
              onPressed: canEdit && !full ? () => _drag(p) : null,
            ),
            const SizedBox(height: 16),
            const Text('Or add one by typing (pixels)'),
            const SizedBox(height: 8),
            Row(
              children: [
                Expanded(child: _numberField(_x, 'X', 'multiclicker-x')),
                const SizedBox(width: 12),
                Expanded(child: _numberField(_y, 'Y', 'multiclicker-y')),
              ],
            ),
            const SizedBox(height: 12),
            SecondaryButton(
              key: const Key('multiclicker-add-point'),
              label: 'Add point',
              onPressed: canEdit && !full ? () => _addManual(state, p) : null,
            ),
          ],
        ),
      ),
    ];
  }
}

Widget _numberField(TextEditingController c, String label, String key) {
  return TextField(
    key: Key(key),
    controller: c,
    keyboardType: TextInputType.number,
    inputFormatters: [FilteringTextInputFormatter.digitsOnly],
    decoration: InputDecoration(labelText: label),
  );
}
