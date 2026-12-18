# Razorpay LIVE migration — Phase 1 audit (read-only)

Date: 2026-12-18. Branch `platform-aware-fixes-1.0.14` @ `bcd45a0`. No source file was changed.
Evidence labels: **CODE** (read from source), **UNIT** (test run), **DOCS** (official Razorpay
docs read 2026-12-18), **UNVERIFIED**.

## 1. Existing architecture (CODE)

| Part | Where | What it does |
|---|---|---|
| Callables (asia-south1, Firebase Auth required) | `functions/src/index.ts` | `startSession`, `endSession`, `createOrder`, `createMandateOrder`, `cancelMandate`, `getSubscriptionStatus`, `verifyPayment`, `getEntitlement` |
| Webhook | `index.ts` `razorpayWebhook` (onRequest, POST only) | raw-body HMAC check → `svc.handleWebhook` |
| Schedulers | `expireEntitlements` (15 min), `autopayRenewals` (5 min) | expiry cleanup; PDN order + debit submission |
| Core logic (pure, tested) | `core/service.ts`, `core/autopay.ts`, `core/entitlement.ts`, `core/signatures.ts`, `core/token.ts` | orders, verification, idempotent grant, refunds/disputes, mandate state machine, ECDSA P-256 entitlement token (60 s TTL) |
| Config | `core/config.ts` | ₹69 (6900 paise), INR, 24 h, mandate `daily`, max ₹69, 12-month validity, 24 h PDN notice |
| Secrets | `defineSecret` ×4 | `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `ENTITLEMENT_SIGNING_KEY` — **one set, no TEST/LIVE split** |
| Firestore | project `shyblack-trading-intelli-3ce5b`; `firestore.rules`; one composite index | 10 collections (see §8) |
| Flutter | `lib/features/subscription/*` | `PaymentFlowController` (busy guard), `RazorpayCheckoutLauncher` (key id comes from the server's order response), status page with AutoPay card, TEST MODE banner |
| Android | `EntitlementGate` (Kotlin) | verifies the server token offline before every accept tap |

## 2. Existing working features

- One-time ₹69 order → Checkout → `verifyPayment`: server-side checkout signature (HMAC over the
  **server-stored** order id) + `payments.fetch` + `order_id` match + `captured` + amount/currency
  check → one 24 h period, server time, in a transaction. (CODE, UNIT)
- Webhook `payment.captured`/`order.paid` grants through the same idempotent `applyCapturedPayment`;
  duplicate captured payment on a paid order → audit `duplicate_payment_needs_refund_review`, no extension. (CODE, UNIT)
- Webhook idempotency on `x-razorpay-event-id`; rejected deliveries are not recorded so redelivery
  works. Out-of-order: captured never downgraded; cancelled/rejected mandate never revived. (CODE, UNIT)
- Refund/dispute removes the unused part of that payment's period; `refund.failed` does not restore. (CODE, UNIT)
- Single active device session per uid; revoked session gets no token and no account data. (CODE, UNIT)
- AutoPay (decoupled flow): ₹69 authorisation buys first 24 h; renewal order with `notification`
  `{token_id, payment_after = max(expiry, now+24h)}`; debit only after expiry **and** ≥24 h after
  delivery; skipped if paid manually, mandate not active, or contact missing; ambiguous debit → `error`,
  never retried; cancel stops open renewals. (CODE, UNIT with fake gateway only)
- Manual payment blocked while active; blocked while an AutoPay debit is in flight unless the driver
  confirms. Cancelled checkout → "not charged", no grant. (CODE, Flutter tests)
- Was the deployed TEST backend used end-to-end? Yes for one-time payments (owner's paid test
  subscription synced on the phone on 2026-12-17, REAL DEVICE, test money only).

## 3. TEST MODE restrictions found

| # | Location | Restriction |
|---|---|---|
| T1 | `index.ts` `requireTestKey()` called in every `deps()` | any key not starting `rzp_test_` throws → every callable, webhook and scheduler fails |
| T2 | `autopay.ts` `getSubscriptionStatus` | `testMode: keyId.startsWith("rzp_test_")` (correct, keep) |
| T3 | `subscription_page.dart:105` | "RAZORPAY TEST MODE: no real money is charged." banner when `testMode` (correct, keep) |
| T4 | `subscription_models.dart:207`, `common.ts` comments, `autopay.ts` header, `docs/billing/*` | text says "test mode" only — documentation, no behaviour |
| T5 | `docs/billing/WEBHOOK_SETUP.md` | webhook set-up written for Test Mode only |

## 4. Missing LIVE functionality (gaps that block a safe switch)

| # | Gap | Effect if keys were simply swapped |
|---|---|---|
| L1 | **No mode tag on any document** (payments, entitlements, mandates, renewals, users) and test + live share one Firebase project | test-money entitlements stay valid after the switch (violates "test payments must not create live entitlements"); test data is indistinguishable from live in history/audit |
| L2 | **`users.razorpayCustomerId` is a TEST customer** and is reused by `createMandateOrder` | DOCS: "Transactions and entities created in the test mode do not appear in the live mode" → every existing user's live AutoPay set-up would fail (customer not found) |
| L3 | **Active TEST mandates** (`mandates.status == active`, test `tokenId`) | `autopayRenewals` would send test tokens to the live API → order rejected → renewal `error` (no money moves, but noisy and the driver sees a failed renewal) |
| L4 | One secret set, one webhook URL | DOCS: webhook payloads have **no mode field** and the payload is identical in both modes; if the test and live dashboards point at one URL, every test event fails the live secret → HTTP 400 → Razorpay retries for days |
| L5 | No validation that the key id matches an expected mode, or that the webhook secret belongs to the same mode | a wrong secret in the wrong slot is only detected at runtime |
| L6 | Old test `payments` docs (`created`/`pending`) | a late test webhook cannot reach them once secrets differ (good), but a stale test `verifyPayment` retry would be checked with the live key secret → `invalid_payment_signature` (safe, but confusing message) |

## 5. Security findings

| Sev | Finding | Evidence |
|---|---|---|
| HIGH (live) | L1 + L2 above | CODE |
| MEDIUM | App Check not enforced (`enforceAppCheck: false`): any signed-in Firebase user can call `createOrder`/`createMandateOrder` from outside the app (order spam, Razorpay customer creation spam). Grants remain server-validated. | `index.ts` `callOpts` |
| MEDIUM | Firestore rules never executed in the emulator / Rules Playground | `docs/billing/SECURITY_AUDIT.md` item 2 |
| LOW | `diagnoseSignatureMismatch` runs up to ~60 HMACs per bad webhook (CPU amplification from unauthenticated callers). No secret leaves the function. | `signatures.ts` |
| LOW | Webhook grants from the **signed payload** without re-fetching the payment. Acceptable per Razorpay's model, and amount/currency/order are checked, but a re-fetch would remove reliance on payload integrity alone. | `service.ts` `handleWebhook` |
| INFO | Mandate stores driver email + phone (required by Razorpay per debit); readable only by owner uid. | `model.ts`, rules |
| OK | Key secret / webhook secret / signing key exist only in Secret Manager; Flutter gets only the public key id from the order response; logs carry no secret, signature value or payload. | CODE |
| OK | Constant-time HMAC compare; checkout signature over server order id; raw body used for webhook HMAC. | `signatures.ts` |

## 6. Payment failure scenarios (CODE review)

| Scenario | Current behaviour | Verdict |
|---|---|---|
| Cancelled checkout | `CheckoutCancelled` → "not charged", no server call | PASS |
| Checkout error | `CheckoutFailed` → message, no grant | PASS |
| Invalid signature | `permission-denied invalid_payment_signature`, audit | PASS |
| Payment fetch fails (network) | stored `pending`, no grant; webhook grants later | PASS |
| `authorized` not captured | `pending`, no grant | PASS |
| Wrong amount/currency | payment `rejected`, renewal `failed`, no grant | PASS |
| Duplicate callback / duplicate webhook | `already_granted` / `duplicate_event` | PASS |
| Second payment on a paid order | no extension, refund-review audit | PASS (refund is manual) |
| `verifyPayment` network failure after real payment | app shows "Something went wrong"; webhook still grants; status refreshes | PARTIAL — message could say "if charged, access starts when Razorpay confirms" |
| AutoPay debit API error | renewal `error`, never retried, manual payment offered | PASS |
| PDN webhook name differs from code's assumption | renewal stays `notification_pending` → **no one is charged**, driver must pay manually | UNVERIFIED (see §7) — fails safe |
| Live order for a daily mandate on the "last day of the cycle" | DOCS: "For mandates with fixed frequency, do not create orders on the last day of the billing cycle. Doing so will fail the debit." For a `daily` mandate every day is its own cycle | **UNVERIFIED — possibly every renewal fails in LIVE** |

## 7. AutoPay vs current official docs (DOCS, read 2026-12-18)

| Item | Code | Docs | Status |
|---|---|---|---|
| Decoupled flow: order `notification {token_id, payment_after}` | yes | both mandatory; "Razorpay does not automatically schedule the debit or its retries" | MATCHES |
| ≥24 h after PDN before debit | `earliestDebitAt = max(expiry, deliveredAt+24h)` | "create the payment after ensuring that a minimum of 24 hours has passed since the PDN was sent" | MATCHES |
| `POST /payments/create/recurring` fields | email, contact, amount, currency, order_id, customer_id, token, recurring, method `upi`, notes | same mandatory set | MATCHES |
| Token webhooks | `token.confirmed/rejected/cancelled/paused` | same four headings | MATCHES (summary-level read) |
| PDN webhooks | accepts `order.notification.delivered/failed` **and** `notification.delivered/failed` | headings say `order.notification.*`, a table says `notification.*` | both handled — OK |
| No retry on decoupled failure | never retries | "We will not attempt any retry if the debit fails" | MATCHES |
| One debit per billing cycle; not on last day | not handled for `daily` | see §6 | **OPEN — ask Razorpay in writing** |
| Recurring Payments on the account | — | "Raise a request with our Support team to get Recurring Payments activated" | **BLOCKER for LIVE AutoPay** |

AutoPay has only ever run against a fake gateway (UNIT); no Test-Mode or Live end-to-end debit exists.

## 8. Firestore security (CODE)

Rules: clients may **read only their own** `users`, `sessions`, `entitlements`, `payments`,
`mandates`, `renewals`; **all writes denied**; `webhookEvents`, `auditLog`, `mandateTokens`,
`tokenEvents` and everything else: no client access. All writes are Admin SDK in transactions;
ownership checked server-side (`requireActiveSession`, `pre.uid !== uid`). Index for the expiry
query exists. **Not yet proven by running the rules** (emulator test missing).

## 9. Tests (this run)

| Suite | Result | Label |
|---|---|---|
| Backend `npm test` (tsc build + node:test) | **52/52 pass**, 7 suites | UNIT, run 2026-12-18 |
| Flutter `flutter test` | 416/416 pass | WIDGET/UNIT, from 2026-12-17 run (not re-run in Phase 1) |
| Firestore rules emulator | none exist | — |
| Live payment | none | — |

## 10. Deployment requirements (owner actions)

1. Razorpay LIVE account activated (KYC done) and **Recurring Payments (UPI AutoPay) enabled by Razorpay support** for daily ₹69 mandates.
2. Written answer from Razorpay on the daily-mandate "last day of cycle" rule and debit timing.
3. LIVE API key pair + LIVE webhook secret generated in the Dashboard (Live mode).
4. Website with Privacy / Terms / Refund / Contact (exists in `website/index.html`, Firebase Hosting) — must match the URL given to Razorpay.
5. Decision on existing TEST data (see plan, D2).

## 11. Proposed implementation plan (Phase 3 — needs owner approval)

**Decisions for the owner**
- **D1 — same Firebase project (recommended)** vs new project. A new project means new Auth users,
  a new entitlement signing key, a new `SHYBLACK_ENTITLEMENT_PUBLIC_KEY` and a rebuild/reinstall of
  every app (the "paid but not synced" bug again). Same project keeps all of that.
- **D2 — existing TEST data at switch-over.** Recommended: TEST entitlements are **not honoured** in
  LIVE (owner's own test access ends at the switch); TEST mandates are marked `test_only` and never
  renewed; TEST customer ids are ignored. Alternative: let TEST entitlements run out naturally
  (≤24 h) — simpler, but it technically lets test money buy live access for up to a day.
- **D3 — AutoPay at launch.** Recommended: launch LIVE with **one-time ₹69 only**, AutoPay hidden
  until Razorpay enables recurring and confirms the daily rule; then enable with one test mandate
  on the owner's own UPI.

**Code changes (no price/duration/consent change)**
1. `config.ts`: `PaymentMode = "test" | "live"`; mode chosen by a non-secret param `PAYMENT_MODE`
   (`defineString`). Separate secrets `RAZORPAY_{TEST,LIVE}_KEY_ID/_KEY_SECRET/_WEBHOOK_SECRET`;
   `ENTITLEMENT_SIGNING_KEY` unchanged.
2. Replace `requireTestKey` with `requireKeyForMode(mode, keyId)`: `live` ⇒ `rzp_live_`, `test` ⇒
   `rzp_test_`; mismatch, empty secret or empty webhook secret ⇒ refuse (fail closed, logged label only).
3. Tag `mode` on every new `payments`, `entitlements`, `mandates`, `renewals` doc and store
   `razorpayCustomerId` per mode (`razorpayCustomerIds: {test, live}`).
4. Grant only when `payment.mode === currentMode` (missing ⇒ `test`); `evaluateEntitlement` ignores
   entitlements whose mode ≠ current mode; scheduler skips mandates of the other mode.
5. Two webhook functions: `razorpayWebhook` (current mode) and keep the URL per mode so TEST and LIVE
   dashboards never share a URL.
6. Optional hardening: re-fetch the payment in the webhook before granting; cap the mismatch diagnosis;
   enable App Check (Play Integrity) — App Check needs the app rebuilt with the App Check SDK.
7. Flutter: no key change needed (key id comes from the server). Adjust the `verifyPayment`-failure
   message; keep the TEST banner driven by the server flag.
8. Tests: mode-mismatch key refusal, test-entitlement not honoured in live, per-mode customer id,
   test mandate never renewed in live, plus the failure scenarios in §6 that are not yet covered;
   Firestore rules emulator test.

**Readiness decision (Phase 1)**

| Area | Status |
|---|---|
| One-time payment logic | PARTIAL PASS (sound in code + UNIT; mode separation missing) |
| AutoPay | BLOCKED (Razorpay activation, daily-cycle rule, never run end-to-end) |
| Webhook security | PARTIAL PASS (sound; per-mode secret/URL missing) |
| Firestore security | PARTIAL PASS (rules correct by reading; not executed) |
| LIVE readiness overall | **BLOCKED** |
