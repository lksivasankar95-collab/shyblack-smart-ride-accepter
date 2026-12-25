# ShyBlack subscription backend — API and Firestore schema

Firebase Cloud Functions (2nd gen, TypeScript), region **asia-south1**, project
`shyblack-trading-intelli-3ce5b`. Source: `functions/src/`. **Razorpay mode is chosen by the
`PAYMENT_MODE` param (`test` default, or `live`)**; each mode has its own secrets and webhook
endpoint (`razorpayWebhook` = TEST, `razorpayWebhookLive` = LIVE), and every record is tagged
with its `mode`. See `reports/RAZORPAY_LIVE/PHASE3_IMPLEMENTATION.md` (2026-12-18). The
original "TEST MODE only" `requireTestKey()` guard was replaced by `checkModeCredentials()`.

## Callable functions (Firebase Auth required)

All callables reject unauthenticated calls (`unauthenticated / sign_in_required`). Errors are
`HttpsError(code, message)` where `message` is a short machine code.

| Function | Input | Output | Notes |
|---|---|---|---|
| `startSession` | — | `{sessionId, replacedSession}` | One active device per uid. Revokes the previous session in the same transaction. |
| `endSession` | `{sessionId}` | — | Logout. Revokes only the caller's own session. |
| `getEntitlement` | `{sessionId}` | `{entitled, reason, token, serverNow, subscription, lastPayment}` | `token` = ECDSA P-256 signed `{v,uid,sid,iat,exp,subExp}`, `exp = min(now+60 s, subscription expiry)`. Used by the Kotlin refresher (every 30 s) and the app. |
| `getSubscriptionStatus` | `{sessionId}` | `{entitled, reason, serverNow, subscription{status,activatedAt,expiresAt}, lastPayment, mandate, renewal, manualPayment{allowed,blockedReason,autopayDebitPending}, priceInr, testMode, implementation{paid,paidAt,priceInr}}` | A revoked or foreign session sees no account data. |
| `createOrder` | `{sessionId, allowWhileAutopayPending?}` | `{orderId, amount, currency, keyId}` | One-time ₹69 order (auto-capture). Refused with `already_active` while access is active; refused with `autopay_debit_in_progress` while an AutoPay debit is in flight unless `allowWhileAutopayPending: true`. |
| `createImplementationOrder` | `{sessionId}` | `{orderId, amount, currency, keyId}` | One-time ₹100 **Implementation charges** (2026-12-24). Same flow and Razorpay mode rule as `createOrder` (admin: TEST, normal user: LIVE), verified by `verifyPayment` / webhook. Allowed while the daily pass is active; never grants or removes access time. Refused with `implementation_already_paid`, or `implementation_payment_pending` for 24 h while the bank confirms an earlier payment. |
| `createMandateOrder` | `{sessionId}` | `{orderId, customerId, amount, currency, keyId}` | UPI AutoPay set-up: Razorpay customer (reused) + order `method: upi`, `token{max_amount: 6900, expire_at: +365 d, frequency: "daily"}`, amount 6900. Refused with `already_active` or `mandate_exists`. |
| `verifyPayment` | `{sessionId, orderId, paymentId, signature}` | `{paymentStatus, granted}` | Checks the HMAC checkout signature with the key secret **and** fetches the payment from Razorpay. Only `captured` for this exact order, amount and currency grants. Razorpay unreachable → `pending`. |
| `cancelMandate` | `{sessionId}` | `{status, debitInProgress}` | `PUT /v1/customers/:id/tokens/:token/cancel`. The mandate becomes `cancel_requested`, then `cancelled` on `token.cancelled`. Open renewals are skipped. |

Error codes: `implementation_already_paid`, `implementation_payment_pending`,
`no_session`, `session_revoked`, `already_active`, `autopay_debit_in_progress`,
`mandate_exists`, `mandate_not_ready`, `no_active_mandate`, `cancel_failed`,
`order_id_required`, `order_not_found`, `invalid_payment_signature`,
`payment_order_mismatch`, `order_amount_mismatch`, `internal_error`.

## HTTP function

| Function | Method | Purpose |
|---|---|---|
| `razorpayWebhook` | POST | Razorpay webhooks. Requires a valid `X-Razorpay-Signature` (HMAC-SHA256 of the raw body with the webhook secret, compared in constant time). Idempotent by `x-razorpay-event-id`. Returns 400 for a bad signature or bad JSON, 503 for a renewal notification that arrived before its order was recorded (Razorpay redelivers), 500 for processing errors (Razorpay retries), and 200 otherwise. |

Handled events:
- `payment.captured`, `order.paid`: grant 24 h, at most once per order.
- `payment.authorized`: mark pending, never grants.
- `payment.failed`: mark failed. For AutoPay, the renewal is marked failed, or the mandate is rejected.
- `refund.created`, `refund.processed`, `payment.dispute.created`: remove the unused part of that payment's period.
- `token.confirmed`, `token.rejected`, `token.cancelled`, `token.paused`: update the mandate status. `cancelled` and `rejected` are final.
- `order.notification.delivered`, `order.notification.failed` (also accepted without the `order.` prefix): pre-debit notification result.

## Scheduled functions

| Function | Schedule | Purpose |
|---|---|---|
| `autopayRenewals` | every 5 minutes | **Step 1:** for each active mandate with an active period and no renewal for that period, create an order with `notification{token_id, payment_after}` (Razorpay sends the pre-debit notification). **Step 2:** for each `notified` renewal where now ≥ max(period expiry, delivery time + 24 h), and the mandate is active and the driver has not already renewed, create `POST /payments/create/recurring` (UPI, `recurring: true`). |
| `expireEntitlements` | every 15 minutes | Marks expired entitlements. Cleanup only: every request already re-checks expiry on server time. |

## AutoPay lifecycle (decoupled flow)

```
createMandateOrder → Checkout (recurring=1) → verifyPayment/payment.captured
   → 24 h granted, token linked (mandate: authorizing) → token.confirmed → mandate: active
scheduler step 1 → renewal: creating → notification_pending
order.notification.delivered → renewal: notified (earliestDebitAt = max(expiry, now+24h))
scheduler step 2 (≥ earliestDebitAt) → debit_creating → debit_pending
payment.captured → renewal: captured, +24 h from capture (queued if access still active)
payment.failed → renewal: failed (no automatic retry; the app offers manual payment)
```

Any ambiguous Razorpay API failure moves the renewal to `error` and is **never retried
automatically**, so a renewal cannot be double-debited. If a payment was in fact created,
its webhooks still settle it through the order.

## Firestore schema

All documents are written only by Cloud Functions (Admin SDK). See `firestore.rules`.
All times are server milliseconds since the epoch.

| Collection / id | Fields | Client read |
|---|---|---|
| `users/{uid}` | `activeSessionId`, `sessionStartedAt`, `razorpayCustomerId?`, `lastPayment{orderId,status,updatedAt}` (daily pass only), `implementation{test?,live?}{orderId,paymentId,paidAt}` | own |
| `sessions/{sessionId}` | `uid`, `createdAt`, `revokedAt`, `revokedReason` (`replaced_by_new_device`, `logout`) | own |
| `entitlements/{uid}` | `uid`, `status` (`active`, `expired`, `revoked`), `activatedAt`, `expiresAt`, `lastOrderId`, `lastPaymentId`, `revokedReason`, `updatedAt` | own |
| `payments/{orderId}` | `uid`, `orderId`, `kind` (`one_time`, `mandate_auth`, `autopay_renewal`, `implementation`; absent means one_time), `renewalId`, `sessionId` (null for AutoPay renewals), `amount`, `currency`, `status` (`created`, `pending`, `captured`, `failed`, `rejected`, `refunded`, `disputed`), `paymentId`, `signatureVerified`, `entitlementGranted`, `implementationGranted?`, `periodStart`, `periodEnd`, `createdAt`, `updatedAt`, `note` | own |
| `mandates/{uid}` | `uid`, `customerId`, `authOrderId`, `tokenId`, `status` (`authorizing`, `active`, `paused`, `rejected`, `cancel_requested`, `cancelled`), `frequency` (`daily`), `maxAmount` (6900), `expireAt`, `email`, `contact`, `statusReason`, `lastRenewalId`, `createdAt`, `updatedAt` | own |
| `renewals/{uid}_{cycleExpiresAt}` | `uid`, `customerId`, `tokenId`, `cycleExpiresAt`, `orderId`, `status` (see lifecycle), `notifiedAt`, `earliestDebitAt`, `paymentId`, `failureReason`, `createdAt`, `updatedAt` | own |
| `mandateTokens/{tokenId}` | `uid`, `customerId` | none |
| `tokenEvents/{tokenId}` | `status`, `at` (token events received before the token was linked) | none |
| `webhookEvents/{eventId}` | `type`, `result`, `processedAt` | none |
| `auditLog/{id}` | event type, ids, timestamps | none |

Index: `entitlements` composite (`status`, `expiresAt`) in `firestore.indexes.json`.
Single-field equality queries on `mandates.status` and `renewals.status` use automatic indexes.
