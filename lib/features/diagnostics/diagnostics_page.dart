import 'dart:async';

import 'package:flutter/foundation.dart';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../core/money.dart';
import '../../core/providers.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../../domain/entities/diagnostics_snapshot.dart';
import '../../domain/entities/monitoring_state.dart';
import '../../core/compliance.dart';
import 'diagnostics_export.dart';

class DiagnosticsPage extends ConsumerStatefulWidget {
  const DiagnosticsPage({super.key});

  @override
  ConsumerState<DiagnosticsPage> createState() => _DiagnosticsPageState();
}

class _DiagnosticsPageState extends ConsumerState<DiagnosticsPage> {
  Timer? _timer;
  DiagnosticsSnapshot _snapshot = const DiagnosticsSnapshot();
  bool _loading = true;
  Map<Object?, Object?> _device = const {};

  @override
  void initState() {
    super.initState();
    unawaited(_load());
    unawaited(_loadDevice());
    _timer = Timer.periodic(
      const Duration(seconds: 1),
      (_) => unawaited(_load()),
    );
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  Future<void> _load() async {
    final snapshot = await ref.read(nativeBridgeProvider).getDiagnostics();
    if (!mounted) return;
    setState(() {
      _snapshot = snapshot;
      _loading = false;
    });
  }

  Future<void> _loadDevice() async {
    final device = await ref.read(nativeBridgeProvider).getDeviceReport();
    if (!mounted) return;
    setState(() => _device = device);
  }

  /// Phase 3: builds the redacted export, checks it for leaks, and only then
  /// lets the user copy or share it. Nothing is sent automatically.
  Future<void> _export() async {
    final settings = ref.read(settingsProvider).value;
    if (settings == null) return;
    await _loadDevice();
    final offers = ref.read(offersProvider).value ?? const [];
    final text = DiagnosticsExport.encode(
      DiagnosticsExport.build(
        deviceReport: _device,
        settings: settings,
        diagnostics: _snapshot,
        offers: offers,
        now: DateTime.now(),
      ),
    );
    final leaks = DiagnosticsRedactor.findLeaks(text);
    if (!mounted) return;
    if (leaks.isNotEmpty) {
      ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(
          content: Text(
            'Export stopped: it contained data that looked personal.',
          ),
        ),
      );
      return;
    }
    await showDialog<void>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('Diagnostics export'),
        content: SizedBox(
          width: double.maxFinite,
          child: SingleChildScrollView(
            child: SelectableText(
              text,
              style: const TextStyle(fontSize: 10, fontFamily: 'monospace'),
            ),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () async {
              await Clipboard.setData(ClipboardData(text: text));
              if (dialogContext.mounted) Navigator.pop(dialogContext);
            },
            child: const Text('Copy'),
          ),
          FilledButton(
            onPressed: () async {
              await ref
                  .read(nativeBridgeProvider)
                  .shareText(text: text, subject: 'ShyBlack diagnostics');
              if (dialogContext.mounted) Navigator.pop(dialogContext);
            },
            child: const Text('Share'),
          ),
        ],
      ),
    );
  }

  List<Widget> _deviceSection() {
    final device = _device;
    String text(Object? value) => value == null ? '—' : '$value';
    String flag(Object? value) =>
        value == null ? '—' : (value == true ? 'Yes' : 'No');
    final platforms = device['platforms'];
    return [
      const SectionHeader(title: 'Device compatibility'),
      const SizedBox(height: 10),
      ShyCard(
        padding: EdgeInsets.zero,
        child: Column(
          children: [
            _DiagRow(
              label: 'Device',
              value: '${text(device['manufacturer'])} ${text(device['model'])}',
            ),
            const _DiagDivider(),
            _DiagRow(
              label: 'Android',
              value:
                  '${text(device['androidRelease'])} (API ${text(device['sdkInt'])})',
            ),
            const _DiagDivider(),
            _DiagRow(
              label: 'Accessibility on / bound',
              value:
                  '${flag(device['accessibilityEnabled'])} / '
                  '${flag(device['accessibilityConnected'])}',
            ),
            const _DiagDivider(),
            _DiagRow(
              label: 'Background restricted',
              value: flag(device['backgroundRestricted']),
            ),
            const _DiagDivider(),
            _DiagRow(
              label: 'Screenshot (OCR) API',
              value: flag(device['screenshotApiAvailable']),
            ),
            if (platforms is List)
              for (final entry in platforms.whereType<Map>()) ...[
                const _DiagDivider(),
                _DiagRow(
                  label: text(entry['platform']),
                  value: entry['installed'] == true
                      ? 'v${text(entry['appVersion'])} • '
                            '${text(entry['interactionMode'])} • '
                            '${text(entry['evidence'])}'
                      : 'Not installed',
                ),
              ],
          ],
        ),
      ),
      // Owner request 2026-12-18: export hidden in release builds; kept in
      // debug builds for development.
      if (kDebugMode) ...[
        const SizedBox(height: 10),
        OutlinedButton.icon(
          onPressed: () => unawaited(_export()),
          icon: const Icon(Icons.ios_share_rounded, size: 18),
          label: const Text('Export redacted diagnostics'),
        ),
      ],
      const SizedBox(height: 22),
    ];
  }

  @override
  Widget build(BuildContext context) {
    final monitoring = ref.watch(monitoringProvider);
    final settings = ref.watch(settingsProvider).value;
    final snapshot = _snapshot;

    return Scaffold(
      appBar: AppBar(
        title: const Text('Diagnostics'),
        actions: [
          IconButton(
            tooltip: 'Refresh',
            onPressed: () => unawaited(_load()),
            icon: const Icon(Icons.refresh_rounded),
          ),
        ],
      ),
      body: SafeArea(
        top: false,
        child: ListView(
          padding: const EdgeInsets.fromLTRB(20, 10, 20, 32),
          children: [
            const ScreenTitle(
              title: 'Live detection diagnostics',
              subtitle:
                  'On-device timings and decisions for the last accessibility event and offer.',
            ),
            const SizedBox(height: 20),
            if (_loading) ...[
              const Center(child: CircularProgressIndicator()),
              const SizedBox(height: 20),
            ],
            ..._deviceSection(),
            if (snapshot.autoAcceptTestMode) ...[
              InfoBanner(
                icon: Icons.science_outlined,
                color: AppColors.warning,
                message:
                    'Auto Accept TEST MODE is ON. Production auto accept is '
                    '${snapshot.productionAutoAcceptEnabled ? 'ON' : 'OFF'}. '
                    'Real platform actions are '
                    '${snapshot.realPlatformActionsAllowed ? 'ALLOWED' : 'BLOCKED'}. '
                    'Outcome: ${snapshot.autoAcceptStatus}.',
              ),
              const SizedBox(height: 22),
            ],
            const SectionHeader(title: 'Auto Accept isolation'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  _DiagRow(
                    label: 'Test mode',
                    value: snapshot.autoAcceptTestMode ? 'ON' : 'OFF',
                    color: snapshot.autoAcceptTestMode
                        ? AppColors.warning
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Production auto accept',
                    value: snapshot.productionAutoAcceptEnabled ? 'ON' : 'OFF',
                    color: snapshot.productionAutoAcceptEnabled
                        ? AppColors.warning
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Test decision flag',
                    value: snapshot.autoAcceptTestDecisionEnabled
                        ? 'ON'
                        : 'OFF',
                    color: snapshot.autoAcceptTestDecisionEnabled
                        ? AppColors.neon
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Real platform actions',
                    value: snapshot.realPlatformActionsAllowed
                        ? 'ALLOWED'
                        : 'BLOCKED',
                    color: snapshot.realPlatformActionsAllowed
                        ? AppColors.danger
                        : AppColors.neon,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Test scenario',
                    value: snapshot.autoAcceptTestScenario,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Test results recorded',
                    value: '${snapshot.autoAcceptTestResultCount}',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Last test decision',
                    value: snapshot.autoAcceptLastDecision == null
                        ? '—'
                        : (snapshot.autoAcceptLastDecision! ? 'TRUE' : 'FALSE'),
                    color: snapshot.autoAcceptLastDecision == true
                        ? AppColors.neon
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Last test fare',
                    value: snapshot.autoAcceptLastFare == null
                        ? '—'
                        : formatRupees(snapshot.autoAcceptLastFare!),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Last dispatch result',
                    value: snapshot.autoAcceptLastDispatchResult ?? '—',
                    color:
                        (snapshot.autoAcceptLastDispatchResult ?? '')
                            .startsWith('blocked_')
                        ? AppColors.warning
                        : null,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Safety gate result',
                    value: snapshot.autoAcceptLastGateResult ?? '—',
                    color: snapshot.autoAcceptLastGateResult == 'blocked'
                        ? AppColors.warning
                        : null,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Auto Accept outcome',
                    value: snapshot.autoAcceptStatus,
                    color: snapshot.autoAcceptStatus == 'TEST_DISPATCH_BLOCKED'
                        ? AppColors.warning
                        : AppColors.neon,
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionHeader(title: 'Service state'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  _DiagRow(
                    label: 'Accessibility service',
                    value: snapshot.accessibilityConnected
                        ? 'CONNECTED'
                        : 'DISCONNECTED',
                    color: snapshot.accessibilityConnected
                        ? AppColors.neon
                        : AppColors.warning,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Monitoring service',
                    value: monitoring.status.label,
                    color: monitoring.isRunning
                        ? AppColors.neon
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Foreground service',
                    value: snapshot.foregroundServiceAlive
                        ? 'ALIVE'
                        : 'NOT RUNNING',
                    color: snapshot.foregroundServiceAlive
                        ? AppColors.neon
                        : AppColors.warning,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Monitoring intent',
                    value: snapshot.monitoringIntentActive
                        ? 'RUNNING'
                        : 'STOPPED',
                    color: snapshot.monitoringIntentActive
                        ? AppColors.neon
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Service starts / restarts',
                    value:
                        '${snapshot.serviceStartCount} / '
                        '${snapshot.serviceRestartCount}',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Last restore',
                    value: snapshot.lastRestoreSource == null
                        ? '—'
                        : '${snapshot.lastRestoreSource} • '
                              '${snapshot.lastRestoreSuccess ? 'OK' : 'FAILED'} • '
                              '${_timeLabel(snapshot.lastRestoreTime)}',
                    color: snapshot.lastRestoreSource == null
                        ? null
                        : (snapshot.lastRestoreSuccess
                              ? AppColors.neon
                              : AppColors.warning),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Active minimum',
                    value: settings == null
                        ? '—'
                        : formatRupees(settings.minimumFare),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'UPI protection',
                    value: monitoring.upiProtectionActive
                        ? 'Active'
                        : 'Inactive',
                    color: monitoring.upiProtectionActive
                        ? AppColors.neon
                        : AppColors.textMuted,
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionHeader(title: 'Native health'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  _DiagRow(
                    label: 'Uber event reception',
                    value: snapshot.uberEventReception,
                    color: snapshot.uberEventReception == 'ACTIVE'
                        ? AppColors.neon
                        : AppColors.textMuted,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Window inspection',
                    value: snapshot.windowInspection,
                    color: snapshot.windowInspection == 'HEALTHY'
                        ? AppColors.neon
                        : AppColors.warning,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Detection engine',
                    value: snapshot.detectionEngine,
                    color: snapshot.detectionEngine == 'ACTIVE'
                        ? AppColors.neon
                        : AppColors.danger,
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Last Uber window event',
                    value: _timeLabel(snapshot.lastUberWindowEventTime),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Detection latency',
                    value: snapshot.lastDetectionLatencyMs <= 0
                        ? '—'
                        : '${snapshot.lastDetectionLatencyMs} ms',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Latency p50 / p95 / p99',
                    value:
                        '${snapshot.p50LatencyMs} / '
                        '${snapshot.p95LatencyMs} / '
                        '${snapshot.p99LatencyMs} ms',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Maximum latency',
                    value: '${snapshot.maxLatencyMs} ms',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Acceptance verification',
                    value: snapshot.acceptanceVerification,
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionHeader(title: 'Last accessibility event'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  _DiagRow(
                    label: 'Received',
                    value: _timeLabel(snapshot.lastEventTime),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Package',
                    value: snapshot.lastEventPackage ?? '—',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Event type',
                    value: _eventTypeLabel(snapshot.lastEventType),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Events observed',
                    value: '${snapshot.eventCount}',
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionHeader(title: 'Last offer pipeline'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  _DiagRow(
                    label: 'Detected',
                    value: _timeLabel(snapshot.lastDetectedTime),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Platform',
                    value: snapshot.lastPlatform ?? '—',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Fare extracted',
                    value: snapshot.lastFare == null
                        ? '—'
                        : formatRupees(snapshot.lastFare!),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Extraction reason',
                    value: snapshot.lastFareReason ?? '—',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Confidence',
                    value: snapshot.lastFare == null
                        ? '—'
                        : '${(snapshot.lastConfidence * 100).round()}%',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Decision',
                    value: snapshot.lastDecision ?? '—',
                    color: switch (snapshot.lastDecision) {
                      'eligible' => AppColors.neon,
                      'ignored' => AppColors.textMuted,
                      'rejected' || 'manualReview' => AppColors.danger,
                      _ => null,
                    },
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Decision reason',
                    value: snapshot.lastDecisionReason ?? '—',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Decision minimum',
                    value: snapshot.lastMinimumFare == null
                        ? '—'
                        : formatRupees(snapshot.lastMinimumFare!),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Total duration',
                    value: snapshot.lastDurationMs <= 0
                        ? '—'
                        : '${snapshot.lastDurationMs} ms',
                  ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            const SectionHeader(title: 'Persistence & notification'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  _DiagRow(
                    label: 'Persisted',
                    value: _timeLabel(snapshot.lastPersistedTime),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Notification shown',
                    value: _timeLabel(snapshot.lastNotifiedTime),
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Eligible / ignored / rejected',
                    value:
                        '${snapshot.eligibleCount} / '
                        '${snapshot.ignoredCount} / '
                        '${snapshot.rejectedCount}',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Detected / persisted / notified',
                    value:
                        '${snapshot.detectionCount} / '
                        '${snapshot.persistedCount} / '
                        '${snapshot.notificationCount}',
                  ),
                  const _DiagDivider(),
                  _DiagRow(
                    label: 'Duplicates prevented',
                    value: '${snapshot.duplicatePreventedCount}',
                  ),
                ],
              ),
            ),
            if (snapshot.lastError != null) ...[
              const SizedBox(height: 22),
              const SectionHeader(title: 'Last detection error'),
              const SizedBox(height: 10),
              InfoBanner(
                icon: Icons.error_outline_rounded,
                color: AppColors.danger,
                message:
                    '${_timeLabel(snapshot.lastErrorTime)} • '
                    '${snapshot.lastError}',
              ),
            ],
            const SizedBox(height: 16),
            const InfoBanner(
              icon: Icons.lock_outline_rounded,
              color: AppColors.neon,
              message: Disclosures.diagnosticsLocal,
            ),
          ],
        ),
      ),
    );
  }

  String _timeLabel(DateTime? time) {
    if (time == null) return '—';
    final now = DateTime.now();
    final diff = now.difference(time);
    if (diff.inSeconds < 1) return 'just now';
    if (diff.inSeconds < 60) return '${diff.inSeconds}s ago';
    if (diff.inMinutes < 60) return '${diff.inMinutes}m ago';
    return '${time.hour.toString().padLeft(2, '0')}:'
        '${time.minute.toString().padLeft(2, '0')}:'
        '${time.second.toString().padLeft(2, '0')}';
  }

  String _eventTypeLabel(int type) {
    return switch (type) {
      32 => 'Window state changed',
      2048 => 'Window content changed',
      1 => 'View clicked',
      4096 => 'View scrolled',
      0 => '—',
      _ => 'Type $type',
    };
  }
}

class _DiagRow extends StatelessWidget {
  const _DiagRow({required this.label, required this.value, this.color});

  final String label;
  final String value;
  final Color? color;

  @override
  Widget build(BuildContext context) {
    return Padding(
      padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 12),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: 132,
            child: Text(
              label,
              style: const TextStyle(
                fontSize: 11,
                color: AppColors.textMuted,
                fontWeight: FontWeight.w600,
              ),
            ),
          ),
          const SizedBox(width: 10),
          Expanded(
            child: Text(
              value,
              textAlign: TextAlign.right,
              style: TextStyle(
                fontSize: 11.5,
                fontWeight: FontWeight.w700,
                color: color ?? AppColors.textPrimary,
              ),
            ),
          ),
        ],
      ),
    );
  }
}

class _DiagDivider extends StatelessWidget {
  const _DiagDivider();

  @override
  Widget build(BuildContext context) {
    return const Divider(
      height: 1,
      indent: 16,
      endIndent: 16,
      color: AppColors.border,
    );
  }
}
