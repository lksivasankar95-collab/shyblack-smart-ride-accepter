# Razorpay webhook set-up (TEST MODE)

Do this in the Razorpay Dashboard **with Test Mode switched on**. Never set up or enable
Live Mode without the owner's explicit approval.

## 1. Create the webhook secret (owner)

A random secret (43 characters, no trailing newline) has been prepared outside the
repository at `%USERPROFILE%\.shyblack-secrets\razorpay-webhook-secret.txt` (folder readable
by the owner's Windows account only). Keep it out of chat, Git and logs.

1. Store it in Secret Manager straight from the file, so the value never appears on screen:
   ```
   firebase functions:secrets:set RAZORPAY_WEBHOOK_SECRET --project shyblack-trading-intelli-3ce5b --data-file "%USERPROFILE%\.shyblack-secrets\razorpay-webhook-secret.txt"
   ```
2. Paste the same value into the Razorpay webhook form (step 2): open the file in Notepad,
   copy, paste, close without saving. Any extra space or newline breaks signature checks.

## 2. Add the webhook in Razorpay (Test Mode)

Dashboard → Account & Settings → Webhooks → **Add New Webhook**:

- **Webhook URL:** `https://asia-south1-shyblack-trading-intelli-3ce5b.cloudfunctions.net/razorpayWebhook`
  (after deployment, confirm the exact URL printed by `firebase deploy`).
- **Secret:** the same value as `RAZORPAY_WEBHOOK_SECRET`.
- **Alert email:** shyblacktrader@gmail.com
- **Active events:**
  - `payment.authorized`, `payment.captured`, `payment.failed`, `order.paid`
  - `refund.created`, `refund.processed`, `refund.failed`, `payment.dispute.created`
  - `token.confirmed`, `token.rejected`, `token.cancelled`, `token.paused`
  - the pre-debit notification events (`order.notification.delivered`,
    `order.notification.failed`; the backend also accepts them without the `order.` prefix)

## 3. Razorpay account features to confirm (Test Mode)

- **Recurring payments / UPI AutoPay** must be enabled on the account. Ask Razorpay
  support if mandate checkout does not offer UPI AutoPay.
- **Payment capture:** orders are created with `payment_capture: true`.
- Ask Razorpay support in writing about the open points in
  `RAZORPAY_ROLLING_24H_FEASIBILITY.md` (daily-mandate cycle boundary, `payment_after`
  precision, NPCI execution windows).

## 4. Verify

**Only a fresh event proves the current secret.** Razorpay retries an undelivered event with
the same event id; a retry may carry a signature computed before the secret was changed, so
rejected retries do not prove the new secret wrong (or right). After changing the secret,
trigger a new event (for example a Test Mode refund) and check the function log line
`Webhook delivery`: `result` should be `granted`/`revoked`/`ignored` etc. with HTTP 200. On a
mismatch, the `diagnosis` field names the likely cause (`dashboard_secret_has_trailing_space`,
`dashboard_secret_truncated_to_N`, `dashboard_uses_api_key_secret`, `dashboard_secret_differs`)
without revealing the secret.


- Razorpay Dashboard → Webhooks → your webhook → **Send test webhook**. Expect HTTP 200
  (`ignored` for an unrelated test event). A wrong secret returns HTTP 400 `invalid_signature`.
- Delivery history should show 2xx. Razorpay retries non-2xx deliveries; processing is
  idempotent per event id.
