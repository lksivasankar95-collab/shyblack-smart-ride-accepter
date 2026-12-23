import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import 'fast_tap.dart';

/// Settings → Fast tap (Premium only): two optional ways to send the accept
/// tap, each behind its own switch. Accessibility stays the default and takes
/// over whenever neither is connected.
class FastTapPage extends ConsumerStatefulWidget {
  const FastTapPage({super.key});

  /// Pairing and connecting finish in the background a few seconds after the
  /// driver comes back, so the status is read again while the page is open.
  static const refreshEvery = Duration(seconds: 2);

  @override
  ConsumerState<FastTapPage> createState() => _FastTapPageState();
}

class _FastTapPageState extends ConsumerState<FastTapPage>
    with WidgetsBindingObserver {
  bool _busy = false;

  Timer? _refresh;

  FastTapBridge get _bridge => ref.read(fastTapBridgeProvider);

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    _startRefresh();
  }

  void _startRefresh() {
    _refresh?.cancel();
    _refresh = Timer.periodic(FastTapPage.refreshEvery, (_) {
      if (mounted && !_busy) ref.invalidate(fastTapStateProvider);
    });
  }

  @override
  void dispose() {
    _refresh?.cancel();
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  /// The driver comes back here after pairing in Android's settings.
  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      ref.invalidate(fastTapStateProvider);
      _startRefresh();
    } else if (state == AppLifecycleState.paused) {
      _refresh?.cancel();
    }
  }

  Future<void> _run(Future<FastTapResult> Function() action) async {
    setState(() => _busy = true);
    final result = await action();
    if (!mounted) return;
    setState(() => _busy = false);
    ref.invalidate(fastTapStateProvider);
    if (result.error != null) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(result.error!)));
    }
  }

  Future<void> _toggle(FastTapMethod method, bool enable) async {
    if (enable) {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          backgroundColor: AppColors.cardElevated,
          title: Text('Turn on ${method.title}?'),
          content: const Text(
            'Ride apps may treat these taps as automation and restrict or '
            'block your driver account.\n\n'
            'Developer options and Wireless debugging must be on. Some '
            'banking apps do not open while they are. Never share the pairing '
            'code with anyone.\n\n'
            'While it is not connected, ShyBlack taps through accessibility '
            'as usual.',
            style: TextStyle(color: AppColors.textSecondary, height: 1.4),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: const Text('Cancel'),
            ),
            FilledButton(
              key: const Key('fasttap-confirm'),
              onPressed: () => Navigator.pop(dialogContext, true),
              child: const Text('Turn on'),
            ),
          ],
        ),
      );
      if (confirmed != true) return;
    }
    await _run(() => _bridge.setEnabled(method, enable));
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(fastTapStateProvider).value;
    return Scaffold(
      appBar: AppBar(title: const Text('Fast tap')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
          children: [
            const ScreenTitle(
              title: 'Fast tap',
              subtitle:
                  'More ways to send the accept tap. Premium only. You can turn on both.',
            ),
            const SizedBox(height: 16),
            if (state == null)
              const Center(child: CircularProgressIndicator())
            else if (!state.available)
              const InfoBanner(
                message: 'Fast tap is not available on this device.',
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

  List<Widget> _content(FastTapState state) => [
    if (!state.premium)
      const Padding(
        padding: EdgeInsets.only(bottom: 16),
        child: InfoBanner(
          key: Key('fasttap-premium-banner'),
          message: 'Fast tap is for Premium members. Subscribe to turn it on.',
          icon: Icons.workspace_premium_rounded,
          color: AppColors.warning,
        ),
      ),
    if (!state.supported)
      const Padding(
        padding: EdgeInsets.only(bottom: 16),
        child: InfoBanner(
          message: 'Fast tap needs Android 11 or newer.',
          icon: Icons.error_outline,
          color: AppColors.warning,
        ),
      ),
    ShyCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          for (final method in FastTapMethod.values)
            SwitchListTile(
              key: Key('fasttap-${method.wire}'),
              contentPadding: EdgeInsets.zero,
              title: Text(method.title),
              subtitle: Text('${method.subtitle}\n${state.statusOf(method)}'),
              isThreeLine: true,
              value: state.enabled.contains(method),
              // Turning off is always allowed.
              onChanged:
                  !_busy && (state.enabled.contains(method) || state.canTurnOn)
                  ? (value) => _toggle(method, value)
                  : null,
            ),
          const Divider(color: AppColors.border),
          Text(
            state.activeText,
            key: const Key('fasttap-status'),
            style: const TextStyle(color: AppColors.textSecondary),
          ),
        ],
      ),
    ),
    if (state.enabled.isNotEmpty && !state.allReady) ...[
      const SizedBox(height: 16),
      _setup(state),
    ],
  ];

  Widget _setup(FastTapState state) => ShyCard(
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        const Text(
          'Connect in 3 steps',
          style: TextStyle(fontWeight: FontWeight.w700),
        ),
        const SizedBox(height: 4),
        const Text(
          'Connect to Wi-Fi first. You pair only once. After a phone restart '
          'or app update, do step 2, then press Connect.',
          style: TextStyle(color: AppColors.textSecondary, height: 1.4),
        ),
        const SizedBox(height: 16),
        _Step(
          number: 1,
          title: 'Turn on Developer options',
          done: state.developerOptions == true,
          text:
              'Android lets only you turn this on. Open About phone and tap '
              '"Build number" 7 times. On some phones it is inside "Software '
              'information" or "Version".',
        ),
        if (state.developerOptions != true) ...[
          const _BuildNumberPicture(),
          const SizedBox(height: 8),
          FilledButton(
            key: const Key('fasttap-about'),
            onPressed: _busy ? null : () => _run(_bridge.openAboutPhone),
            child: const Text('Open About phone'),
          ),
        ],
        const SizedBox(height: 16),
        _Step(
          number: 2,
          title: 'Turn on Wireless debugging',
          done: state.wirelessDebugging == true,
          text: 'Turn on the "Wireless debugging" switch and allow this Wi-Fi.',
        ),
        OutlinedButton(
          key: const Key('fasttap-wireless'),
          onPressed: _busy ? null : () => _run(_bridge.openWirelessDebugging),
          child: const Text('Open Wireless debugging'),
        ),
        const SizedBox(height: 16),
        _Step(
          number: 3,
          title: state.paired ? 'Paired' : 'Pair this phone (first time only)',
          done: state.paired,
          text:
              'Press Pair. In Wireless debugging choose "Pair device with '
              'pairing code". Keep the code on screen, pull down the '
              'notifications and type it into the ShyBlack notification.',
        ),
        FilledButton(
          key: const Key('fasttap-pair'),
          onPressed: _busy ? null : () => _run(_bridge.startPairing),
          child: const Text('Pair'),
        ),
        const SizedBox(height: 8),
        OutlinedButton(
          key: const Key('fasttap-reconnect'),
          onPressed: _busy ? null : () => _run(_bridge.reconnect),
          child: const Text('Connect'),
        ),
        TextButton(
          onPressed: () => ref.invalidate(fastTapStateProvider),
          child: const Text('Refresh status'),
        ),
      ],
    ),
  );
}

class _Step extends StatelessWidget {
  const _Step({
    required this.number,
    required this.title,
    required this.text,
    required this.done,
  });
  final int number;
  final String title;
  final String text;
  final bool done;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(bottom: 8),
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [
        Row(
          children: [
            Expanded(
              child: Text(
                '$number. $title',
                style: const TextStyle(fontWeight: FontWeight.w700),
              ),
            ),
            if (done)
              const Icon(
                Icons.check_circle,
                color: AppColors.neon,
                semanticLabel: 'Done',
              ),
          ],
        ),
        const SizedBox(height: 4),
        Text(
          text,
          style: const TextStyle(color: AppColors.textSecondary, height: 1.4),
        ),
      ],
    ),
  );
}

/// Shows which row to tap; phones word the rows around it differently.
class _BuildNumberPicture extends StatelessWidget {
  const _BuildNumberPicture();

  Widget _row(String label, {bool target = false}) => Container(
    padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 10),
    decoration: BoxDecoration(
      border: Border.all(color: target ? AppColors.neon : AppColors.border),
      borderRadius: BorderRadius.circular(8),
    ),
    child: Row(
      children: [
        Expanded(
          child: Text(
            label,
            style: TextStyle(
              color: target ? null : AppColors.textMuted,
              fontWeight: target ? FontWeight.w700 : null,
            ),
          ),
        ),
        if (target) ...[
          const Icon(Icons.touch_app, color: AppColors.neon),
          const Text(' 7 times'),
        ],
      ],
    ),
  );

  @override
  Widget build(BuildContext context) => Column(
    crossAxisAlignment: CrossAxisAlignment.stretch,
    children: [
      _row('Model'),
      const SizedBox(height: 4),
      _row('Android version'),
      const SizedBox(height: 4),
      _row('Build number', target: true),
    ],
  );
}
