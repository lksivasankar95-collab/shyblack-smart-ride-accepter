# Razorpay webhook set-up (TEST MODE)

Do this in the Razorpay Dashboard **with Test Mode switched on**. Never set up or enable
Live Mode without the owner's explicit approval.

## 1. Create the webhook secret (owner)

1. Generate a long random secret on your own machine, for example
   `node -e "console.log(require('crypto').randomBytes(32).toString('hex'))"`.
   Keep it out of chat, Git and logs.
2. Store it in Secret Manager. Paste the value only at the hidden prompt:
   ```
   firebase functions:secrets:set RAZORPAY_WEBHOOK_SECRET --project shyblack-trading-intelli-3ce5b
   ```

## 2. Add the webhook in Razorpay (Test Mode)

Dashboard → Account & Settings → Webhooks → **Add New Webhook**:

- **Webhook URL:** `https://asia-south1-shyblack-trading-intelli-3ce5b.cloudfunctions.net/razorpayWebhook`
  (after deployment, confirm the exact URL printed by `firebase deploy`).
- **Secret:** the same value as `RAZORPAY_WEBHOOK_SECRET`.
- **Alert email:** shyblacktrader@gmail.com
- **Active events:**
  - `payment.authorized`, `payment.captured`, `payment.failed`, `order.paid`
  - `refund.created`, `refund.processed`, `payment.dispute.created`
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

- Razorpay Dashboard → Webhooks → your webhook → **Send test webhook**. Expect HTTP 200
  (`ignored` for an unrelated test event). A wrong secret returns HTTP 400 `invalid_signature`.
- Delivery history should show 2xx. Razorpay retries non-2xx deliveries; processing is
  idempotent per event id.
