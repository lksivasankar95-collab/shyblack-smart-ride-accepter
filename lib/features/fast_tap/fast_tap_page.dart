import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/theme/app_colors.dart';
import '../../core/widgets/settings_switch_row.dart';
import '../../core/widgets/shy_widgets.dart';
import '../action_capabilities/action_capabilities.dart';
import '../action_capabilities/action_capabilities_page.dart';
import '../subscription/premium_state.dart';
import '../subscription/subscription_controller.dart';
import 'fast_tap.dart';

/// Settings → Tap method & Fast tap (Premium only): two optional ways to send the accept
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
    ref.invalidate(actionCapabilitiesProvider);
    if (result.error != null) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(result.error!)));
    }
  }

  Future<void> _toggle(FastTapMethod method, bool enable) async {
    setState(() => _busy = true);
    final result = await changeFastTap(
      context,
      ref,
      enable,
      methods: [method],
      name: method.title,
    );
    if (!mounted) return;
    setState(() => _busy = false);
    if (result?.error != null) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(result!.error!)));
    }
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(fastTapStateProvider).value;
    return Scaffold(
      appBar: AppBar(title: const Text('Tap method & Fast tap')),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 8, 20, 112),
          children: [
            const ScreenTitle(
              title: 'Tap method & Fast tap',
              subtitle:
                  'How ShyBlack sends the accept tap. Fast tap is Premium only; '
                  'you can turn on both methods.',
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
            const SizedBox(height: 24),
            const SectionHeader(title: 'How ShyBlack taps'),
            const SizedBox(height: 10),
            const ActionProvidersSection(),
          ],
        ),
      ),
    );
  }

  /// Server status first; the 1-minute native token only when it is unknown.
  PremiumState _premium() =>
      premiumStateOf(ref.watch(subscriptionStatusProvider), DateTime.now());

  List<Widget> _content(FastTapState state) => [
    if (!_premiumOk(_premium(), state))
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
              // Without Premium every switch shows off (owner 2026-12-24).
              value:
                  state.enabled.contains(method) &&
                  _premium() != PremiumState.inactive,
              // Turning off what is shown on is always allowed; a switch
              // shown off can only be turned on with Premium.
              onChanged:
                  !_busy &&
                      ((state.enabled.contains(method) &&
                              _premium() != PremiumState.inactive) ||
                          _canTurnOn(_premium(), state))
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
    if (state.enabled.isNotEmpty && state.usbDebugging == false)
      const Padding(
        padding: EdgeInsets.only(top: 16),
        child: InfoBanner(
          key: Key('fasttap-usb-banner'),
          message:
              'Turn on "USB debugging" too (Developer options, same page as '
              'Wireless debugging). Without it Fast tap may stop when Wi-Fi '
              'goes off.',
          icon: Icons.usb_rounded,
          color: AppColors.warning,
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
          'or app update, join Wi-Fi once and do step 2; ShyBlack then '
          'connects by itself in a few seconds.',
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
          title: 'Turn on USB debugging and Wireless debugging',
          done: state.wirelessDebugging == true && state.usbDebugging != false,
          text:
              'Turn on "USB debugging" (it keeps Fast tap alive when Wi-Fi '
              'goes off; no cable is needed). Then turn on "Wireless '
              'debugging" and allow this Wi-Fi.',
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
              'notifications and type it into the ShyBlack notification. '
              'Any Wi-Fi or a friend\'s hotspot is enough; no PC is needed. '
              'Once connected, ShyBlack switches debugging to a fixed port, '
              'so Fast tap keeps working after you turn Wi-Fi off. Keep '
              'Developer options on. After a phone restart, connect once '
              'more on Wi-Fi. If the phone asks "Allow debugging?", tick '
              '"Always allow" and tap Allow.',
        ),
        if (state.worksWithoutWifi)
          const Padding(
            padding: EdgeInsets.only(bottom: 8),
            child: Text(
              'Fixed port on: Fast tap works without Wi-Fi until the phone '
              'restarts.',
              key: Key('fasttap-fixed-port'),
            ),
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

/// Turns Fast tap [methods] on (after the driver confirms) or off. Used by the
/// page's own switches and by the one switch on the main Settings screen,
/// which turns both methods on or off. Null = the driver cancelled.
bool _premiumOk(PremiumState premium, FastTapState state) =>
    premium == PremiumState.active ||
    (premium == PremiumState.unknown && state.premium);

bool _canTurnOn(PremiumState premium, FastTapState state) =>
    _premiumOk(premium, state) && state.supported && state.complianceAuthorized;

Future<FastTapResult?> changeFastTap(
  BuildContext context,
  WidgetRef ref,
  bool enable, {
  Iterable<FastTapMethod> methods = FastTapMethod.values,
  String name = 'Fast tap',
  bool byDriver = true,
}) async {
  // Off closes the fixed port, and only Wi-Fi can open it again.
  if (!enable && byDriver) {
    final state = ref.read(fastTapStateProvider).value;
    final last =
        state != null && state.enabled.difference(methods.toSet()).isEmpty;
    if (last && state.fixedPort) {
      final confirmed = await showDialog<bool>(
        context: context,
        builder: (dialogContext) => AlertDialog(
          backgroundColor: AppColors.cardElevated,
          title: Text('Turn off $name?'),
          content: const Text(
            'Fast tap works without Wi-Fi now. If you turn it off, you need '
            'Wi-Fi or a hotspot once to connect it again.',
            style: TextStyle(color: AppColors.textSecondary, height: 1.4),
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.pop(dialogContext, false),
              child: const Text('Keep on'),
            ),
            FilledButton(
              key: const Key('fasttap-off-confirm'),
              onPressed: () => Navigator.pop(dialogContext, true),
              child: const Text('Turn off'),
            ),
          ],
        ),
      );
      if (confirmed != true) return null;
    }
  }
  if (!context.mounted) return null;
  if (enable) {
    final confirmed = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        title: Text('Turn on $name?'),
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
    if (confirmed != true) return null;
  }
  if (enable) {
    // Like automatic acceptance: the native token lives 1 minute, so fetch a
    // fresh one before the native side checks Premium. A failed fetch leaves
    // the check as it was (fail closed).
    try {
      await ref.read(subscriptionStatusProvider.notifier).refresh();
    } catch (_) {}
  }
  final bridge = ref.read(fastTapBridgeProvider);
  var result = const FastTapResult();
  for (final method in methods) {
    result = await bridge.setEnabled(method, enable);
    if (result.error != null) break;
  }
  ref.invalidate(fastTapStateProvider);
  ref.invalidate(actionCapabilitiesProvider);
  return result;
}

/// Settings main screen: Fast tap (Premium) with its own switch. On turns on
/// both methods; the page (tap the text) has one switch per method.
class FastTapSwitchRow extends ConsumerStatefulWidget {
  const FastTapSwitchRow({super.key});

  @override
  ConsumerState<FastTapSwitchRow> createState() => _FastTapSwitchRowState();
}

class _FastTapSwitchRowState extends ConsumerState<FastTapSwitchRow>
    with WidgetsBindingObserver {
  bool _busy = false;
  bool _turningOff = false;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
  }

  @override
  void dispose() {
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  void didChangeAppLifecycleState(AppLifecycleState state) {
    if (state == AppLifecycleState.resumed) {
      ref.invalidate(fastTapStateProvider);
    }
  }

  Future<void> _toggle(bool enable) async {
    setState(() => _busy = true);
    final result = await changeFastTap(context, ref, enable);
    if (!mounted) return;
    setState(() => _busy = false);
    if (result?.error != null) {
      ScaffoldMessenger.of(context)
        ..hideCurrentSnackBar()
        ..showSnackBar(SnackBar(content: Text(result!.error!)));
    }
  }

  @override
  Widget build(BuildContext context) {
    final state = ref.watch(fastTapStateProvider).value;
    final premium = premiumStateOf(
      ref.watch(subscriptionStatusProvider),
      DateTime.now(),
    );
    final stored = state != null && state.enabled.isNotEmpty;
    // Owner 2026-12-24: without an active subscription Fast tap is off, on
    // screen and in the saved setting; after renewing, turn it on again.
    if (premium == PremiumState.inactive && stored && !_turningOff) {
      _turningOff = true;
      scheduleMicrotask(() async {
        if (mounted) await changeFastTap(context, ref, false, byDriver: false);
        _turningOff = false;
      });
    }
    final on = stored && premium != PremiumState.inactive;
    return SettingsSwitchRow(
      key: const Key('settings-fasttap'),
      switchKey: const Key('settings-fasttap-switch'),
      icon: Icons.bolt_outlined,
      title: 'Tap method & Fast tap (Premium)',
      subtitle: premium == PremiumState.inactive
          ? 'Off · needs an active subscription'
          : state?.summary ?? 'Checking…',
      value: on,
      // Turning off is always allowed.
      onChanged: !_busy && state != null && (on || _canTurnOn(premium, state))
          ? _toggle
          : null,
      onOpen: () => Navigator.of(context)
          .push(MaterialPageRoute<void>(builder: (_) => const FastTapPage()))
          .then((_) => ref.invalidate(fastTapStateProvider)),
    );
  }
}
