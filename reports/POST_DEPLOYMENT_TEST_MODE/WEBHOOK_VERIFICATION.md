# Razorpay webhook verification — Test Mode

URL: `https://asia-south1-shyblack-trading-intelli-3ce5b.cloudfunctions.net/razorpayWebhook`

| Check | Status | Evidence |
|---|---|---|
| Endpoint deployed and reachable | PASS | GET 405; unsigned and wrongly signed POSTs return 400 `invalid_signature` (REAL BACKEND, 14:06 UTC) |
| Signature check uses the stored secret | PASS | The wrong-signature probe was rejected; the secret value is identical to the prepared file (hash comparison) |
| Webhook configured in the Razorpay Dashboard (Test Mode) | **NOT TESTED / unknown** | Function logs show no delivery from Razorpay, only our three probes. Deployment does not create the webhook; it is configured by hand in the Dashboard. |
| Delivery from Razorpay returns HTTP 200 with a valid signature | **NOT TESTED** | Needs the Dashboard configuration and a Test Mode event |
| Duplicate delivery grants one period only | PASS (UNIT) | Backend test "duplicate webhook and webhook+checkout grant only one 24h period" |

## Required events (match the backend handlers in `functions/src/core/service.ts`)
`payment.authorized`, `payment.captured`, `payment.failed`, `order.paid`, `refund.created`,
`refund.processed`, `payment.dispute.created`, `token.confirmed`, `token.rejected`,
`token.cancelled`, `token.paused`, `order.notification.delivered`, `order.notification.failed`.

## Owner steps
See `docs/billing/WEBHOOK_SETUP.md` §2. The Dashboard must be in **Test Mode**. The secret is the content of
`%USERPROFILE%\.shyblack-secrets\razorpay-webhook-secret.txt`. Do not show it on screen or share it.
