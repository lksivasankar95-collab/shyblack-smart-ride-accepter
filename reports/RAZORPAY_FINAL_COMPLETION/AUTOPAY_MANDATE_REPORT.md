# Daily ₹69 UPI AutoPay mandate (Test Mode)

## Account eligibility (REAL, Razorpay Test API, read-only)
`GET /v1/methods`: `recurring.upi = true`, `recurring.upi_autopay = {collect: true, intent: true}`.
**UPI AutoPay is enabled on the Test Mode account.** Live-mode activation was not checked and is not approved.

## Daily frequency
- Earlier API probe (2026-12-13): customer created and a mandate order with `method: upi`, `token.frequency: "daily"`, `max_amount: 6900` was **accepted** (HTTP 200, status `created`). No payment was made.
- Razorpay's `GET /orders` does not echo token fields, so the stored frequency cannot be re-read from the order.
- Product rules: ₹69, every 24 h, INR. Daily was not replaced with weekly or monthly.

## Implementation status (code, UNIT-tested)
| Step | Status |
|---|---|
| Customer creation (`customers.create`, `fail_existing: 0`) | Implemented; API PASS (probe) |
| Mandate order (₹69 authorisation, daily, `max_amount` 6900, 365-day expiry) | Implemented; API PASS (probe) |
| Registration payment grants the first 24 h only after backend verification | PASS (UNIT) |
| `token.confirmed` / `rejected` / `cancelled` / `paused` | PASS (UNIT); real webhooks NOT TESTED (signature not yet verified) |
| Pre-debit notification ≥24 h before the debit; debit only after expiry | PASS (UNIT) |
| One debit per period, no automatic retry, failure shown, manual fallback | PASS (UNIT) |
| Cancellation (`PUT …/tokens/:id/cancel`) keeps the paid period | PASS (UNIT); real cancel NOT TESTED |
| Mandate registration ≠ first debit (the debit is a separate, later order) | By design; PASS (UNIT) |

## Real-device attempts
4 mandate orders (14:17–14:35 UTC) reached status `attempted`, but Razorpay recorded **no payment** for any of them, so checkout was not completed. The app labelled this "Waiting for your bank to confirm the mandate"; fixed to "AutoPay set-up not completed…" (commit 6c5adae).

## Why AutoPay was not completed end to end in this session
1. Set-up is refused while access is active (by design: no charge for already-paid time). The owner's Test Mode pay-once access runs until 2026-12-14 15:05 UTC.
2. Token confirmation arrives only by webhook, and the webhook signature is not yet verified.
3. Real bank debits and real daily renewals cannot be verified in Test Mode (Razorpay simulates them); they need Live Mode, which is not approved.

Status: **PARTIAL.** Eligible and implemented; not activated or verified end to end.
