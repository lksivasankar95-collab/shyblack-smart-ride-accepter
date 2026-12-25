import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';
import 'package:intl/intl.dart';

import '../../core/dependencies.dart';
import '../../core/services/native_bridge.dart';
import '../../core/theme/app_colors.dart';
import '../../core/widgets/shy_widgets.dart';
import '../auth/account_card.dart';
import '../user_guide/user_guide_page.dart';
import 'policy_page.dart';
import 'subscription_controller.dart';
import 'subscription_countdown.dart';
import 'subscription_models.dart';

final _when = DateFormat('d MMM, h:mm a');

/// ₹69 / 24 hours: status, UPI AutoPay, manual payment, policies, account.
/// Every state shown here comes from the backend.
class SubscriptionPage extends ConsumerWidget {
  const SubscriptionPage({super.key});

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final status = ref.watch(subscriptionStatusProvider);
    final flow = ref.watch(paymentFlowProvider);
    return Scaffold(
      appBar: AppBar(
        title: const Text('Subscription'),
        actions: [
          IconButton(
            key: const Key('subscription_refresh'),
            tooltip: 'Refresh',
            onPressed: flow.busy
                ? null
                : () => ref.read(subscriptionStatusProvider.notifier).refresh(),
            icon: const Icon(Icons.refresh_rounded),
          ),
        ],
      ),
      body: SafeArea(
        child: ListView(
          padding: const EdgeInsets.fromLTRB(18, 8, 18, 28),
          children: [
            status.when(
              skipLoadingOnRefresh: true,
              skipLoadingOnReload: true,
              data: (s) => s == null
                  ? const _Notice('Sign in to see your subscription.')
                  : _StatusBody(status: s, flow: flow),
              error: (e, _) => _ErrorCard(
                message: e is SubscriptionFailure
                    ? e.message
                    : kVerificationUnavailableMessage,
                onRetry: () => ref.invalidate(deviceSessionProvider),
              ),
              loading: () => const Padding(
                padding: EdgeInsets.all(40),
                child: Center(
                  child: CircularProgressIndicator(color: AppColors.neon),
                ),
              ),
            ),
            const SizedBox(height: 22),
            const SectionHeader(title: 'Policies'),
            const SizedBox(height: 10),
            ShyCard(
              padding: EdgeInsets.zero,
              child: Column(
                children: [
                  for (final p in Policy.values)
                    ListTile(
                      key: Key('policy_${p.name}'),
                      title: Text(p.title),
                      trailing: const Icon(Icons.chevron_right_rounded),
                      onTap: () => Navigator.of(context).push(
                        MaterialPageRoute<void>(
                          builder: (_) => PolicyPage(policy: p),
                        ),
                      ),
                    ),
                ],
              ),
            ),
            const SizedBox(height: 22),
            // AccountCard draws its own "Account" header.
            const AccountCard(),
          ],
        ),
      ),
    );
  }
}

class _StatusBody extends ConsumerWidget {
  const _StatusBody({required this.status, required this.flow});

  final SubscriptionStatus status;
  final PaymentFlowState flow;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = status;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        if (s.testMode) ...[
          const Text(
            'RAZORPAY TEST MODE: no real money is charged.',
            key: Key('test_mode_banner'),
            style: TextStyle(
              color: AppColors.warning,
              fontWeight: FontWeight.w700,
            ),
          ),
          const SizedBox(height: 10),
        ],
        _AccessCard(status: s),
        if (flow.message != null) ...[
          const SizedBox(height: 12),
          _FlowBanner(flow: flow),
        ],
        // Hidden while the server has AutoPay off (LIVE launch), unless a
        // mandate of the current mode still exists and may need cancelling.
        if (s.autopayAvailable || s.mandate != null) ...[
          const SizedBox(height: 18),
          const SectionHeader(
            title: 'UPI AutoPay',
            subtitle: '₹69 per 24-hour period, cancel anytime',
          ),
          const SizedBox(height: 10),
          _AutoPayCard(status: s, busy: flow.busy),
        ],
        const SizedBox(height: 18),
        const SectionHeader(
          title: 'Pay once',
          subtitle: '₹69 for 24 hours, any payment method',
        ),
        const SizedBox(height: 10),
        _ManualCard(status: s, busy: flow.busy),
        if (s.implementationAvailable) ...[
          const SizedBox(height: 18),
          SectionHeader(
            title: 'Implementation charges',
            subtitle: '₹${s.implementationPriceInr} · one time only',
          ),
          const SizedBox(height: 10),
          _ImplementationCard(status: s, busy: flow.busy),
        ],
        const SizedBox(height: 18),
        const SectionHeader(
          title: 'Payment history',
          subtitle: 'Verified by the ShyBlack server',
        ),
        const SizedBox(height: 10),
        _HistoryCard(history: s.history),
        const SizedBox(height: 18),
        const _Notice(
          'Your subscription unlocks ShyBlack features only. It does not give '
          'you permission from Uber, Rapido or Ola: their terms still apply, '
          'and automatic acceptance stays blocked wherever it is not '
          'authorised.',
        ),
      ],
    );
  }
}

class _HistoryCard extends StatelessWidget {
  const _HistoryCard({required this.history});
  final List<PaymentHistoryItem> history;

  @override
  Widget build(BuildContext context) {
    if (history.isEmpty) {
      return const ShyCard(
        key: Key('payment_history_empty'),
        child: Text('No payments yet.'),
      );
    }
    final fmt = DateFormat('d MMM, h:mm a');
    return ShyCard(
      key: const Key('payment_history'),
      padding: EdgeInsets.zero,
      child: Column(
        children: [
          for (final h in history)
            ListTile(
              dense: true,
              leading: Icon(
                h.verified
                    ? Icons.verified_rounded
                    : h.status == 'failed'
                    ? Icons.error_outline_rounded
                    : Icons.schedule_rounded,
                color: h.verified
                    ? AppColors.neon
                    : h.status == 'failed'
                    ? AppColors.danger
                    : AppColors.warning,
              ),
              title: Text('${h.kindLabel} · ₹${h.amountInr}'),
              subtitle: Text(
                '${h.statusLabel} · ${fmt.format(h.updatedAt.toLocal())}',
              ),
            ),
        ],
      ),
    );
  }
}

class _AccessCard extends StatelessWidget {
  const _AccessCard({required this.status});
  final SubscriptionStatus status;

  @override
  Widget build(BuildContext context) {
    final s = status;
    final (title, color) = switch (s.subscriptionStatus) {
      _ when s.entitled => ('Active', AppColors.neon),
      'expired' => ('Expired', AppColors.warning),
      'revoked' => ('Ended (refund or dispute)', AppColors.danger),
      _ => ('Not active', AppColors.textSecondary),
    };
    return ShyCard(
      key: const Key('subscription_status'),
      borderColor: color.withValues(alpha: 0.5),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Icon(Icons.workspace_premium_rounded, color: color),
              const SizedBox(width: 10),
              Expanded(
                child: Text(
                  title,
                  style: TextStyle(
                    fontSize: 20,
                    fontWeight: FontWeight.w800,
                    color: color,
                  ),
                ),
              ),
              Text(
                '₹${s.priceInr} / 24 h',
                style: const TextStyle(
                  fontWeight: FontWeight.w700,
                  color: AppColors.textPrimary,
                ),
              ),
            ],
          ),
          const SizedBox(height: 10),
          if (s.entitled && s.expiresAt != null) ...[
            SubscriptionCountdown(
              key: const Key('subscription_countdown'),
              status: s,
              style: const TextStyle(
                fontSize: 26,
                fontWeight: FontWeight.w800,
                color: AppColors.textPrimary,
              ),
              onElapsed: () => ProviderScope.containerOf(
                context,
                listen: false,
              ).read(subscriptionStatusProvider.notifier).refresh(),
            ),
            const SizedBox(height: 4),
            Text(
              'Access ends ${_when.format(s.expiresAt!)}',
              style: const TextStyle(color: AppColors.textSecondary),
            ),
          ] else if (s.expiresAt != null)
            Text(
              'Last access ended ${_when.format(s.expiresAt!)}',
              style: const TextStyle(color: AppColors.textSecondary),
            )
          else
            const Text(
              'Automatic acceptance needs an active 24-hour subscription.',
              style: TextStyle(color: AppColors.textSecondary),
            ),
          if (s.lastPaymentStatus != null) ...[
            const SizedBox(height: 6),
            Text(
              'Last payment: ${_paymentText(s.lastPaymentStatus!)}',
              key: const Key('last_payment_status'),
              style: const TextStyle(color: AppColors.textMuted, fontSize: 13),
            ),
          ],
        ],
      ),
    );
  }
}

String _paymentText(String status) => switch (status) {
  'created' => 'started, not completed',
  'pending' => 'waiting for bank confirmation',
  'captured' => 'verified',
  'failed' => 'failed',
  'rejected' => 'could not be verified',
  'refunded' => 'refunded',
  'disputed' => 'disputed',
  _ => status,
};

class _FlowBanner extends ConsumerWidget {
  const _FlowBanner({required this.flow});
  final PaymentFlowState flow;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final color = switch (flow.phase) {
      PaymentPhase.success => AppColors.neon,
      PaymentPhase.pending => AppColors.warning,
      PaymentPhase.failed => AppColors.danger,
      _ => AppColors.info,
    };
    return ShyCard(
      key: const Key('payment_message'),
      borderColor: color,
      padding: const EdgeInsets.fromLTRB(14, 10, 6, 10),
      child: Row(
        children: [
          Expanded(
            child: Text(flow.message!, style: TextStyle(color: color)),
          ),
          IconButton(
            tooltip: 'Dismiss',
            onPressed: () => ref.read(paymentFlowProvider.notifier).reset(),
            icon: const Icon(Icons.close_rounded, size: 18),
          ),
        ],
      ),
    );
  }
}

class _AutoPayCard extends ConsumerWidget {
  const _AutoPayCard({required this.status, required this.busy});
  final SubscriptionStatus status;
  final bool busy;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = status;
    final lines = <String>[
      _mandateText(s),
      if (s.mandate?.status == 'active') _renewalText(s),
    ];
    return ShyCard(
      key: const Key('autopay_card'),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          for (final l in lines)
            Padding(
              padding: const EdgeInsets.only(bottom: 6),
              child: Text(
                l,
                style: const TextStyle(color: AppColors.textPrimary),
              ),
            ),
          const SizedBox(height: 4),
          const Text(
            'AutoPay is for UPI only. Your bank sends a pre-debit notice at '
            'least 24 hours before each ₹69 debit, and the debit is made only '
            'after your current access ends, so access pauses until the bank '
            'confirms the payment. If AutoPay fails or is delayed, you can pay '
            '₹69 once below.',
            style: TextStyle(color: AppColors.textMuted, fontSize: 12.5),
          ),
          const SizedBox(height: 12),
          if (s.canSetUpAutoPay)
            FilledButton(
              key: const Key('setup_autopay'),
              onPressed: busy
                  ? null
                  : () => ref.read(paymentFlowProvider.notifier).setUpAutoPay(),
              child: const Text('Set up UPI AutoPay · pay ₹69 now'),
            ),
          if (s.canCancelAutoPay)
            OutlinedButton(
              key: const Key('cancel_autopay'),
              onPressed: busy ? null : () => _confirmCancel(context, ref),
              style: OutlinedButton.styleFrom(
                foregroundColor: AppColors.danger,
              ),
              child: const Text('Cancel AutoPay'),
            ),
          if (!s.canSetUpAutoPay && s.mandate == null && s.entitled)
            const Text(
              'You can set up AutoPay when your current access ends.',
              style: TextStyle(color: AppColors.textSecondary, fontSize: 13),
            ),
        ],
      ),
    );
  }

  Future<void> _confirmCancel(BuildContext context, WidgetRef ref) async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (c) => AlertDialog(
        backgroundColor: AppColors.cardElevated,
        title: const Text('Cancel UPI AutoPay?'),
        content: const Text(
          'Cancelling stops all future AutoPay debits. The access you have '
          'already paid for continues until it ends. A debit your bank is '
          'already processing may still complete.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.of(c).pop(false),
            child: const Text('Keep AutoPay'),
          ),
          FilledButton(
            key: const Key('confirm_cancel_autopay'),
            onPressed: () => Navigator.of(c).pop(true),
            style: FilledButton.styleFrom(backgroundColor: AppColors.danger),
            child: const Text('Cancel AutoPay'),
          ),
        ],
      ),
    );
    if (ok != true) return;
    final error = await ref.read(paymentFlowProvider.notifier).cancelAutoPay();
    if (error != null && context.mounted) {
      ScaffoldMessenger.of(
        context,
      ).showSnackBar(SnackBar(content: Text(error)));
    }
  }
}

String _mandateText(SubscriptionStatus s) {
  final m = s.mandate;
  if (m == null) return 'Not set up.';
  return switch (m.status) {
    'authorizing' =>
      'AutoPay set-up not completed. It turns on only after you approve the '
          'mandate in your UPI app and your bank confirms it.',
    'active' => 'Active: ₹69 per 24-hour period.',
    'paused' => 'Paused in your UPI app. No debits until you resume it there.',
    'rejected' => 'Mandate set-up failed. You can try again.',
    'cancel_requested' => 'Cancellation requested. No future debits.',
    'cancelled' => 'Cancelled. No future debits.',
    _ => 'Status: ${m.status}',
  };
}

String _renewalText(SubscriptionStatus s) {
  final r = s.renewal;
  if (r == null) {
    return s.entitled
        ? 'Next renewal: the pre-debit notice will be sent shortly.'
        : 'Not renewing now. AutoPay continues after your next paid period; '
              'pay ₹69 once to continue now.';
  }
  return switch (r.status) {
    'creating' ||
    'notification_pending' => 'Next renewal: sending the pre-debit notice.',
    'notified' =>
      r.earliestDebitAt == null
          ? 'Next renewal: notice sent.'
          : 'Next renewal: debit not before ${_when.format(r.earliestDebitAt!)}.',
    'debit_creating' ||
    'debit_pending' => 'Renewal payment is being processed by your bank.',
    'captured' => 'Last renewal succeeded.',
    'failed' =>
      'Renewal failed${r.failureReason == null ? '' : ': ${r.failureReason}'}. '
          'Pay ₹69 once to continue.',
    'notification_failed' =>
      'The pre-debit notice failed, so this period will not renew '
          'automatically. Pay ₹69 once to continue.',
    'error' => 'The renewal could not be started. Pay ₹69 once to continue.',
    'skipped' => switch (r.failureReason) {
      'already_renewed' => 'Renewal skipped: you already paid manually.',
      'mandate_cancelled' => 'Renewal skipped: AutoPay cancelled.',
      'mandate_paused' => 'Renewal skipped: mandate paused.',
      _ => 'Renewal skipped.',
    },
    _ => 'Renewal status: ${r.status}',
  };
}

class _ManualCard extends ConsumerWidget {
  const _ManualCard({required this.status, required this.busy});
  final SubscriptionStatus status;
  final bool busy;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = status;
    return ShyCard(
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          Text(
            s.manualPaymentAllowed
                ? 'Pay ₹69 once for 24 hours from the moment the payment is '
                      'verified.'
                : 'Available when your current access ends.',
            style: const TextStyle(color: AppColors.textSecondary),
          ),
          const SizedBox(height: 12),
          FilledButton(
            key: const Key('pay_once'),
            onPressed: busy || !s.manualPaymentAllowed
                ? null
                : () => _pay(context, ref, s),
            child: Text(busy ? 'Please wait…' : 'Pay ₹69 once'),
          ),
        ],
      ),
    );
  }

  Future<void> _pay(
    BuildContext context,
    WidgetRef ref,
    SubscriptionStatus s,
  ) async {
    var allow = false;
    if (s.autopayDebitPending) {
      final ok = await showDialog<bool>(
        context: context,
        builder: (c) => AlertDialog(
          backgroundColor: AppColors.cardElevated,
          title: const Text('AutoPay payment in progress'),
          content: const Text(
            'Your bank is already processing an AutoPay payment of ₹69. If you '
            'also pay now, both may be charged; the second payment would buy '
            'the following 24 hours. Pay anyway?',
          ),
          actions: [
            TextButton(
              onPressed: () => Navigator.of(c).pop(false),
              child: const Text('Wait'),
            ),
            FilledButton(
              key: const Key('confirm_pay_anyway'),
              onPressed: () => Navigator.of(c).pop(true),
              child: const Text('Pay anyway'),
            ),
          ],
        ),
      );
      if (ok != true) return;
      allow = true;
    }
    await ref
        .read(paymentFlowProvider.notifier)
        .payOnce(allowWhileAutopayPending: allow);
  }
}

/// One-time charge for set-up help. Paid: the Telegram channel and the guide.
class _ImplementationCard extends ConsumerWidget {
  const _ImplementationCard({required this.status, required this.busy});
  final SubscriptionStatus status;
  final bool busy;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final s = status;
    return ShyCard(
      key: const Key('implementation_card'),
      borderColor: s.implementationPaid ? AppColors.neon : null,
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (!s.implementationPaid) ...[
            Text(
              'Pay ₹${s.implementationPriceInr} once. We teach you how to set '
              'up and use ShyBlack with Ola, Uber and Rapido, and the User '
              'guide opens in the app. This is separate from the '
              '₹${s.priceInr} daily payment and does not add access time.',
              style: const TextStyle(color: AppColors.textSecondary),
            ),
            const SizedBox(height: 12),
            FilledButton(
              key: const Key('pay_implementation'),
              onPressed: busy
                  ? null
                  : () => ref
                        .read(paymentFlowProvider.notifier)
                        .payImplementation(),
              child: Text(
                busy ? 'Please wait…' : 'Pay ₹${s.implementationPriceInr} once',
              ),
            ),
          ] else ...[
            const Row(
              children: [
                Icon(Icons.verified_rounded, color: AppColors.neon),
                SizedBox(width: 10),
                Expanded(
                  child: Text(
                    'Implementation charges paid',
                    key: Key('implementation_paid'),
                    style: TextStyle(
                      fontWeight: FontWeight.w800,
                      color: AppColors.neon,
                    ),
                  ),
                ),
              ],
            ),
            const SizedBox(height: 12),
            const Text(
              'Contact this Telegram channel. We will guide you and teach you '
              'how to use ShyBlack.',
              style: TextStyle(color: AppColors.textPrimary),
            ),
            const SizedBox(height: 10),
            FilledButton.icon(
              key: const Key('implementation_telegram'),
              onPressed: () async {
                final opened = await ref
                    .read(nativeBridgeProvider)
                    .openOfficialTelegram();
                if (!opened && context.mounted) {
                  ScaffoldMessenger.of(context).showSnackBar(
                    const SnackBar(
                      content: Text(
                        'Could not open Telegram: '
                        '${NativeBridge.officialTelegramUrl}',
                      ),
                    ),
                  );
                }
              },
              icon: const Icon(Icons.send_rounded),
              label: const Text('Open ShyBlack on Telegram'),
            ),
            const SizedBox(height: 8),
            OutlinedButton.icon(
              key: const Key('implementation_guide'),
              onPressed: () => Navigator.of(context).push(
                MaterialPageRoute<void>(builder: (_) => const UserGuidePage()),
              ),
              icon: const Icon(Icons.menu_book_rounded),
              label: const Text('Open the User guide'),
            ),
          ],
        ],
      ),
    );
  }
}

class _Notice extends StatelessWidget {
  const _Notice(this.text);
  final String text;

  @override
  Widget build(BuildContext context) => Text(
    text,
    style: const TextStyle(color: AppColors.textMuted, fontSize: 12.5),
  );
}

class _ErrorCard extends StatelessWidget {
  const _ErrorCard({required this.message, required this.onRetry});
  final String message;
  final VoidCallback onRetry;

  @override
  Widget build(BuildContext context) => ShyCard(
    key: const Key('subscription_error'),
    borderColor: AppColors.danger,
    child: Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        Text(message, style: const TextStyle(color: AppColors.danger)),
        const SizedBox(height: 10),
        OutlinedButton(onPressed: onRetry, child: const Text('Retry')),
      ],
    ),
  );
}
