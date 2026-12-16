import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'multi_clicker.dart';

/// Settings → Multi-clicker: taps one chosen screen position repeatedly while
/// monitoring runs, until the driver presses Stop monitoring or turns it off.
class MultiClickerPage extends ConsumerStatefulWidget {
  const MultiClickerPage({super.key});

  @override
  ConsumerState<MultiClickerPage> createState() => _MultiClickerPageState();
}

class _MultiClickerPageState extends ConsumerState<MultiClickerPage>
    with WidgetsBindingObserver {
  final _x = TextEditingController();
  final _y = TextEditingController();
  final _interval = TextEditingController();
  Timer? _poll;
  bool _seeded = false;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    // Live status and tap count while the page is open.
    _poll = Timer.periodic(
      const Duration(seconds: 1),
      (_) => ref.invalidate(multiClickerStateProvider),
    );
  }

  @override
  void dispose() {
    _poll?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    _x.dispose();
    _y.dispose();
    _interval.dispose();
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      _seeded = false; // pick up a position saved by dragging
      ref.invalidate(multiClickerStateProvider);
    }
  }

  void _seed(MultiClickerState state) {
    if (_seeded || !state.available) return;
    _seeded = true;
    _x.text = state.x?.toString() ?? '';
    _y.text = state.y?.toString() ?? '';
    _interval.text = state.intervalMs.toString();
  }

  void _show(String message) {
    if (!mounted) return;
    ScaffoldMessenger.of(context)
      ..hideCurrentSnackBar()
      ..showSnackBar(SnackBar(content: Text(message)));
  }

  Future<void> _apply(Future<MultiClickerResult> Function() write,
      {String? ok}) async {
    setState(() => _busy = true);
    final result = await write();
    if (!mounted) return;
    setState(() => _busy = false);
    if (result.error != null) {
      _show(result.error!);
    } else if (ok != null) {
      _show(ok);
    }
    ref.invalidate(multiClickerStateProvider);
  }

  Future<void> _toggle(bool enable) async {
    final bridge = ref.read(multiClickerBridgeProvider);
    if (!enable) {
      await _apply(() => bridge.setEnabled(false), ok: 'Multi-clicker off');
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
          'While monitoring is running, ShyBlack will tap the saved position '
          'again and again, with no limit, whenever Rapido, Uber or Ola is under '
          'that point. It taps blindly: it does not read the fare, so it can '
          'accept any ride or press any button that appears there.\n\n'
          'It pauses during phone calls, in payment apps, with the screen off, '
          'and in any other app. Press Stop monitoring or turn this off to stop.',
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
    await _apply(() => bridge.setEnabled(true), ok: 'Multi-clicker on');
  }

  Future<void> _saveManual(MultiClickerState state) async {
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
    await _apply(
      () => ref.read(multiClickerBridgeProvider).setPosition(x, y),
      ok: 'Position saved: X $x, Y $y',
    );
  }

  Future<void> _saveInterval(MultiClickerState state) async {
    final ms = int.tryParse(_interval.text.trim());
    if (ms == null || ms < state.minIntervalMs || ms > state.maxIntervalMs) {
      _show(
        'Interval must be ${state.minIntervalMs}–${state.maxIntervalMs} ms',
      );
      return;
    }
    await _apply(
      () => ref.read(multiClickerBridgeProvider).setInterval(ms),
      ok: 'Interval saved: $ms ms',
    );
  }

  Future<void> _drag() async {
    final error = await ref.read(multiClickerBridgeProvider).startPositioning();
    if (error != null) {
      _show(error);
      return;
    }
    _show(
      'Drag the green circle to the button, then press Save on the top bar. '
      'You can switch to the ride app first.',
    );
  }

  @override
  Widget build(BuildContext context) {
    final stateAsync = ref.watch(multiClickerStateProvider);
    final state = stateAsync.value;
    if (state != null) _seed(state);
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
                  'Taps one position on the ride app again and again while monitoring runs.',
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
              subtitle: Text(
                state.complianceAuthorized
                    ? 'Unlimited taps until you stop monitoring'
                    : 'Real taps are disabled in this build',
              ),
              value: state.enabled,
              onChanged: _busy || !state.complianceAuthorized
                  ? null
                  : (value) => _toggle(value),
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
              'Tap position',
              style: TextStyle(fontWeight: FontWeight.w700),
            ),
            const SizedBox(height: 4),
            Text(
              state.hasPosition
                  ? 'Saved: X ${state.x}, Y ${state.y}'
                  : 'No position saved yet',
              key: const Key('multiclicker-position'),
              style: const TextStyle(color: AppColors.textSecondary),
            ),
            if (state.displayWidth != null)
              Text(
                'Screen: ${state.displayWidth} × ${state.displayHeight} px',
                style: const TextStyle(color: AppColors.textMuted),
              ),
            const SizedBox(height: 12),
            PrimaryButton(
              key: const Key('multiclicker-drag'),
              label: 'Drag to set position',
              icon: Icons.open_with_rounded,
              onPressed: _busy || !state.serviceRunning ? null : _drag,
            ),
            const SizedBox(height: 16),
            const Text('Or enter it by hand (pixels)'),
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
              key: const Key('multiclicker-save-position'),
              label: 'Save position',
              onPressed: _busy || !state.serviceRunning
                  ? null
                  : () => _saveManual(state),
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

  Widget _numberField(TextEditingController c, String label, String key) {
    return TextField(
      key: Key(key),
      controller: c,
      keyboardType: TextInputType.number,
      inputFormatters: [FilteringTextInputFormatter.digitsOnly],
      decoration: InputDecoration(labelText: label),
    );
  }
}
