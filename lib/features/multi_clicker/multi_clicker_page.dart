import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'multi_clicker.dart';

/// Settings â†’ Multi-clicker: taps up to 10 saved points in order (1, 2, â€¦,
/// 1, â€¦) while monitoring runs, until the driver stops monitoring or turns
/// it off.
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
  bool _intervalSeeded = false;
  bool _busy = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    // Live status, tap count and points saved from the drag marker.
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
          'While monitoring is running and an offer card is on screen, '
          'ShyBlack will tap your saved points in order, again and again, '
          'whenever Rapido, Uber or Ola is under a point. With no offer on '
          'screen it does not tap. It does not read the fare, so it can accept '
          'any ride or press any button that appears there.\n\n'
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

  Future<void> _addManual(MultiClickerState state) async {
    final x = int.tryParse(_x.text.trim());
    final y = int.tryParse(_y.text.trim());
    if (x == null || y == null) {
      _show('Enter whole numbers for X and Y');
      return;
    }
    final w = state.displayWidth;
    final h = state.displayHeight;
    if (w != null && h != null && (x < 0 || y < 0 || x >= w || y >= h)) {
      _show('X must be 0â€“${w - 1} and Y 0â€“${h - 1}');
      return;
    }
    final saved = await _apply(
      () => _bridge.addPoint(x, y),
      ok: 'Point ${state.points.length + 1} added: X $x, Y $y',
    );
    if (saved) {
      _x.clear();
      _y.clear();
    }
  }

  Future<void> _saveInterval(MultiClickerState state) async {
    final ms = int.tryParse(_interval.text.trim());
    if (ms == null || ms < state.minIntervalMs || ms > state.maxIntervalMs) {
      _show(
        'Interval must be ${state.minIntervalMs}â€“${state.maxIntervalMs} ms',
      );
      return;
    }
    await _apply(() => _bridge.setInterval(ms), ok: 'Interval saved: $ms ms');
  }

  Future<void> _drag({int? index}) async {
    final error = await _bridge.startPositioning(index: index);
    if (error != null) {
      _show(error);
      return;
    }
    _show(
      'Drag the green circle onto the button, then press Save on the top bar. '
      'You can switch to the ride app first.',
    );
  }

  Future<void> _remove(int index) async {
    await _apply(
      () => _bridge.removePoint(index),
      ok: 'Point ${index + 1} deleted',
    );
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
                  'Taps your saved points in order, again and again, while monitoring runs.',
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
    final canEdit = !_busy && state.serviceRunning;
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
            const Divider(color: AppColors.border),
            Text(
              key: const Key('multiclicker-status'),
              !state.serviceRunning
                  ? 'Accessibility service is not running'
                  : state.statusText ?? 'Startingâ€¦',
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
            Text(
              'Tap points (${state.points.length} of ${state.maxPoints})',
              key: const Key('multiclicker-count'),
              style: const TextStyle(fontWeight: FontWeight.w700),
            ),
            if (state.displayWidth != null)
              Text(
                'Screen: ${state.displayWidth} Ã— ${state.displayHeight} px Â· tapped in order 1, 2, 3 â€¦',
                style: const TextStyle(color: AppColors.textMuted),
              ),
            const Text(
              'After Start monitoring, each point shows on the screen as a numbered green ring.',
              key: Key('multiclicker-green-hint'),
              style: TextStyle(color: AppColors.neon),
            ),
            const SizedBox(height: 8),
            if (state.points.isEmpty)
              const Padding(
                padding: EdgeInsets.symmetric(vertical: 8),
                child: Text(
                  'No points yet. Add one by dragging or by typing X and Y.',
                  style: TextStyle(color: AppColors.textSecondary),
                ),
              ),
            for (var i = 0; i < state.points.length; i++)
              ListTile(
                key: Key('multiclicker-point-$i'),
                contentPadding: EdgeInsets.zero,
                dense: true,
                leading: CircleAvatar(
                  radius: 14,
                  backgroundColor: AppColors.neonSoft,
                  child: Text(
                    '${i + 1}',
                    style: const TextStyle(color: AppColors.neon),
                  ),
                ),
                title: Text('X ${state.points[i].x}, Y ${state.points[i].y}'),
                trailing: Row(
                  mainAxisSize: MainAxisSize.min,
                  children: [
                    IconButton(
                      key: Key('multiclicker-move-$i'),
                      tooltip: 'Move by dragging',
                      icon: const Icon(Icons.open_with_rounded),
                      onPressed: canEdit ? () => _drag(index: i) : null,
                    ),
                    IconButton(
                      key: Key('multiclicker-delete-$i'),
                      tooltip: 'Delete',
                      icon: const Icon(
                        Icons.delete_outline,
                        color: AppColors.danger,
                      ),
                      onPressed: _busy ? null : () => _remove(i),
                    ),
                  ],
                ),
              ),
            const SizedBox(height: 12),
            PrimaryButton(
              key: const Key('multiclicker-drag'),
              label: state.full
                  ? 'All ${state.maxPoints} points used'
                  : 'Add point by dragging',
              icon: Icons.add_location_alt_outlined,
              onPressed: canEdit && !state.full ? () => _drag() : null,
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
              onPressed: canEdit && !state.full
                  ? () => _addManual(state)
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
              'Milliseconds (${state.minIntervalMs}â€“${state.maxIntervalMs})',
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
