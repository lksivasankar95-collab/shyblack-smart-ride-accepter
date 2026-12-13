# Blockers and manual actions

## Blockers
1. **Webhook signature not verified with a fresh event.** All 21 Razorpay deliveries were retries of 3 events first sent before the secret was re-entered. Until a new event returns 200: refunds, disputes and AutoPay token confirmations do not reach the backend.
2. **AutoPay not activated end to end.** The account is eligible (UPI AutoPay enabled in Test Mode). Set-up is refused while access is active (owner's Test Mode access runs until 2026-12-14 15:05 UTC), and token confirmation depends on blocker 1.
3. **Real bank debit / real daily renewal:** cannot be verified in Test Mode; needs Live Mode (not approved).

## Owner manual actions (in order)
1. Razorpay Dashboard (Test Mode) → Webhooks → your webhook:
   - URL exactly `https://asia-south1-shyblack-trading-intelli-3ce5b.cloudfunctions.net/razorpayWebhook`, mode **Test**.
   - Events: `payment.authorized`, `payment.captured`, `payment.failed`, `order.paid`, `refund.created`, `refund.processed`, `refund.failed`, `payment.dispute.created`, `token.confirmed`, `token.rejected`, `token.cancelled`, `token.paused`, `order.notification.delivered`, `order.notification.failed`.
   - Secret: paste the contents of `%USERPROFILE%\.shyblack-secrets\razorpay-webhook-secret.txt` exactly.
2. Create a **fresh** event: Dashboard → Payments → the ₹69 test payment → Refund (Test Mode). (The automated refund attempt was refused: Razorpay returned HTTP 400 and a retry was blocked by the session's safety policy, so no refund exists.) The refund ends the Test Mode access once the webhook works.
3. Tell Claude; the log line `Webhook delivery` shows the `result`, and on a mismatch a `diagnosis` label.
4. After the webhook passes and access has ended: on the phone, Subscription → **Set up UPI AutoPay** → complete with Razorpay's Test Mode UPI flow; then **Cancel AutoPay**.
5. Second device for the session-revocation test (optional).
6. Fill the 15 legal placeholders; decide App Check enforcement (monitor first, sideload risk).
7. Live Mode: separate explicit approval required.

## Repository note
Another session has uncommitted auto-accept work in this working tree (`ActionSingleFlightGuard.kt`, `ShyBlackAccessibilityService.kt`, `ActionClaimLifecyclePolicy.kt`, `AutoAcceptRootCauseTest.kt`, `offer_outcome.dart`, `ride_history_page.dart`, `acceptance_method_classification_test.dart`, `reports/AUTO_ACCEPT_ROOT_CAUSE/`). This work did not touch, commit or build it. The release APK was built from a clean worktree of commit bb1ef94.
