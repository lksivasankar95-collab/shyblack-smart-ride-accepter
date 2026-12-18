# Razorpay LIVE migration — Phase 3: TEST/LIVE isolation (implemented, NOT deployed)

Date: 2026-12-18. Branch `platform-aware-fixes-1.0.14` (base `bcd45a0`). Nothing deployed,
no secret created or changed, no LIVE key used, no payment made, nothing committed.
Approved decisions: **D1** same Firebase project · **D2** TEST subscriptions never grant LIVE
access, TEST records kept · **D3** LIVE launches with one-time ₹69 only, AutoPay off.

Labels: **UNIT** (node:test, fake gateway), **EMULATOR** (Firestore emulator, demo project),
**WIDGET** (Flutter), **BUILD**.

## 1. Files changed

| File | Change |
|---|---|
| `functions/src/core/mode.ts` | **new** — `PaymentMode`, `docMode` (untagged = TEST), `sameMode`, `checkModeCredentials`, `ModeConfigError` |
| `functions/src/core/config.ts` | `AUTOPAY_ENABLED = { test: true, live: false }` |
| `functions/src/core/model.ts` | `mode?` on Payment/Entitlement/Mandate/Renewal docs; `UserDoc.razorpayCustomerIds` per mode |
| `functions/src/core/common.ts` | `Deps` gains `mode`, `activeMode`, `autopayEnabled` |
| `functions/src/core/service.ts` | mode tag on writes; mode checks in order creation, checkout verification, capture, failure, refund, dispute, entitlement token |
| `functions/src/core/autopay.ts` | AutoPay gate (`autopayRunnable`), per-mode customer ids (`customerIdFor`), mode checks on mandates/renewals/tokens/notifications/cancel; status `autopayAvailable`, history per mode |
| `functions/src/index.ts` | `requireTestKey` replaced by per-mode secrets + `PAYMENT_MODE` param + `checkModeCredentials`; `razorpayWebhook` (TEST) and **new** `razorpayWebhookLive` (LIVE) |
| `functions/test/mode.test.ts` | **new** — 22 isolation tests |
| `functions/test/service.test.ts`, `functions/test/autopay.test.ts` | fixtures add `mode/activeMode/autopayEnabled` (3 lines each) |
| `firestore-rules-test/` | **new** — `package.json`, `package-lock.json`, `.gitignore`, `test/rules.test.mjs` (11 emulator tests) |
| `lib/features/subscription/subscription_models.dart` | `autopayAvailable` (missing ⇒ false); `canSetUpAutoPay` requires it |
| `lib/features/subscription/subscription_page.dart` | AutoPay section shown only if `autopayAvailable` or a mandate exists (so it can still be cancelled) |
| `test/subscription_flow_test.dart` | fixture params + 3 tests (LIVE hides AutoPay, cancel still possible, old backend ⇒ hidden) |
| `docs/billing/BACKEND_API.md` | stale "TEST MODE only" line updated |

Unchanged: price ₹69, 24 h period, consent and policy texts, `firestore.rules`, payment
signature checks, idempotency, ride detection, Kotlin layer.

## 2–3. Architecture and isolation design

```
PAYMENT_MODE (non-secret param, default "test")  ──► the ONLY mode that sells / grants
          │
 callables + schedulers ─ deps(activeMode) ──► that mode's secrets, validated
 razorpayWebhook      ─ deps("test") ─ TEST webhook secret ─┐  records of the other mode
 razorpayWebhookLive  ─ deps("live") ─ LIVE webhook secret ─┘  → "mode_mismatch", untouched
```

Rules enforced in code (every one has a test, §5):

1. **Key/mode validation** (`checkModeCredentials`, run on every invocation): key id must match
   `^rzp_<mode>_[A-Za-z0-9]+$`; key secret and webhook secret present; webhook secret ≠ key
   secret; no secret shared with the other mode. Failure ⇒ `ModeConfigError` → callables return
   `unavailable/payments_unavailable`, webhooks HTTP 500; the log carries only `{mode, check}`.
2. **Mode tag** written on every new payment, entitlement, mandate, renewal and mandate-token
   record. Untagged legacy records are TEST (the old backend refused every non-`rzp_test_` key).
3. **Grant only in the active mode**: a capture is processed only if the order's mode equals the
   endpoint's mode, and access is granted only if that mode is also `PAYMENT_MODE`. A late TEST
   capture after cutover is recorded `captured` with note `captured_in_inactive_mode`, no grant.
4. **Entitlement reads are per mode**: `getEntitlement` and `getSubscriptionStatus` ignore an
   entitlement/mandate/renewal of the other mode ⇒ a TEST subscription gives `no_subscription`
   in LIVE. A LIVE purchase starts a fresh 24 h (never queued after a TEST period); the replaced
   TEST entitlement is copied into `auditLog` (`entitlement_replaced_other_mode`).
5. **Refund/dispute/failure** of one mode never touches the other mode's entitlement.
6. **Customer ids per mode** (`razorpayCustomerIds.{test,live}`); the legacy
   `razorpayCustomerId` is used for TEST only, never sent to LIVE.
7. **AutoPay off in LIVE**: `createMandateOrder` ⇒ `autopay_disabled` before any Razorpay call;
   `runAutopayRenewals` returns `{disabled: true}` with no notification or debit; TEST mandates
   are never renewed, debited or cancelled through LIVE APIs; token/notification webhooks for
   the other mode ⇒ `mode_mismatch`. Enabling LIVE AutoPay = flip `AUTOPAY_ENABLED.live`
   (code change, reviewed, tested).
8. **Webhooks**: signature still verified on the raw body with the endpoint's own secret;
   idempotency per event id unchanged; mode-mismatched events are recorded and answered 200
   (so Razorpay does not retry for days) but change nothing.
9. **Flutter**: key id still comes only from the server's order response (no key in the APK);
   AutoPay hidden unless the server says `autopayAvailable: true`; TEST banner driven by the
   server's `testMode` (false in LIVE).

## 4. Security changes

- Replaced the blanket TEST-only guard with a strict per-mode validator (rejects wrong-mode keys
  both ways, missing secrets, reused/shared secrets).
- Separate Secret Manager entries and separate webhook URLs per mode.
- TEST data can no longer influence LIVE access, history, mandates or customer ids.
- Not changed (still open): App Check not enforced; webhook grants still trust the signed
  payload without re-fetching the payment (amount/currency/order still checked).

## 5. Tests executed (actual results, 2026-12-18)

| Suite | Command | Result | Label |
|---|---|---|---|
| Backend (tsc build + node:test) | `cd functions && npm test` | **74/74 pass**, 12 suites (52 existing + 22 new) | UNIT |
| Mutation check (each mutant compiled; a ✖ line confirmed) | see table below | **7/7 mutants caught**, 74/74 after restoring | UNIT |
| Firestore rules | `firebase emulators:exec --only firestore --project demo-shyblack "npm --prefix firestore-rules-test test"` | **11/11 pass** | EMULATOR |
| Flutter | `flutter test` | **419/419 pass** (416 + 3 new) | WIDGET/UNIT |
| Flutter analyze | `flutter analyze` | **No issues found** | — |
| App build | `flutter build apk --debug` | **built** `app-debug.apk` (not installed) | BUILD |
| Functions build | `tsc -p tsconfig.json` (inside `npm test`) | **compiles** | BUILD |

Mutants (one guard disabled at a time):

| Guard disabled | Caught by |
|---|---|
| entitlement read filter in `getEntitlement` | "a TEST entitlement grants no LIVE access…" |
| `autopayRunnable` (AutoPay gate) | "LIVE refuses mandate set-up…", "an existing TEST mandate is never renewed…" |
| order-mode check in `verifyCheckout` | "a TEST order cannot be verified after the cutover" |
| order-mode check in `applyCapturedPayment` | "a LIVE payment never reaches the TEST endpoint's logic", "a TEST order on the LIVE endpoint is not processed" |
| payment-mode check in `revokePaymentPeriod` | "a LIVE refund, dispute or refund failure on the TEST endpoint changes nothing" (added after this mutant first survived) |
| payment-mode check in `markRefundFailed` | same test |

Two earlier mutation attempts were void (one sed pattern did not match, one mutant did not
compile) and are not counted.

New backend tests by requirement:

| Requirement | Test(s) in `functions/test/mode.test.ts` |
|---|---|
| TEST/LIVE key mismatch rejection | "each mode accepts only its own key id prefix", "missing or reused secrets are refused", "a secret shared with the other mode is refused in both modes" |
| TEST payment cannot grant LIVE access | "a TEST entitlement grants no LIVE access…", "a TEST order cannot be verified after the cutover", "a late TEST capture on the TEST endpoint is recorded but grants nothing", "callables refuse orders for an inactive mode" |
| LIVE payment not processed by TEST webhook | "a LIVE event signed with the LIVE secret is rejected by the TEST endpoint", "a LIVE payment never reaches the TEST endpoint's logic", "a TEST order on the LIVE endpoint is not processed" |
| Separate customer ids | "a legacy TEST customer id is never used for LIVE", "TEST mandate set-up reuses the legacy TEST customer", "TEST AutoPay still works and records its mode" |
| Separate webhook secrets / endpoint validation | the three webhook tests above |
| Duplicate webhook and payment | "the LIVE endpoint grants a LIVE payment exactly once" (same event id ⇒ duplicate_event; order.paid after capture ⇒ already_granted) + existing 52 |
| Refund and dispute | "a TEST refund or dispute never reduces a LIVE entitlement" (and LIVE refund still revokes), "a LIVE refund, dispute or refund failure on the TEST endpoint changes nothing" + existing refund suite |
| Existing TEST subscriptions after cutover | "existing TEST subscriptions after the LIVE cutover" suite (6 tests) |
| AutoPay disabled in LIVE | "launch configuration…", "LIVE refuses mandate set-up without calling Razorpay", "an existing TEST mandate is never renewed, debited or cancelled through LIVE" |
| Firestore rules (emulator) | `firestore-rules-test/test/rules.test.mjs`: own-read only; cross-user and signed-out reads refused; no client create/update/delete on entitlements, payments, mandates, renewals, sessions, users; `webhookEvents`, `auditLog`, `mandateTokens`, `tokenEvents`, unknown collections fully closed |
| App Check enforcement | **NOT IMPLEMENTED, no test** — see §6 |

## 6. Remaining blockers

| # | Blocker | Owner |
|---|---|---|
| B1 | Razorpay LIVE account activation (KYC) and LIVE API keys + LIVE webhook secret | Owner |
| B2 | Functions **not deployed**; deployed backend is still the old TEST-only build | Owner approval |
| B3 | No authorised LIVE ₹69 end-to-end payment test yet (required before announcing) | Owner |
| B4 | **App Check**: the app has no `firebase_app_check` package; enforcing now would lock every installed app out of the backend. Rollout: add `firebase_app_check` (Play Integrity) to the app → register the app + SHA-256 in Firebase console → ship that build → watch App Check metrics until ~all requests are verified → set `enforceAppCheck: true` → deploy. Until then: MEDIUM risk (order spam by signed-in users; no access can be gained). | Code + owner |
| B5 | LIVE AutoPay stays off: Razorpay Recurring activation, written answer on the daily-mandate "last day of cycle" rule, and an end-to-end TEST-mode AutoPay run are all still missing | Owner / Razorpay |
| B6 | The new `firestore-rules-test` runs only with the emulator (Java 21 + firebase CLI); not wired into CI | — |

## 7. Secret Manager configuration (owner runs; never paste values into chat or code)

TEST secrets keep their current names and values: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`,
`RAZORPAY_WEBHOOK_SECRET` (and `ENTITLEMENT_SIGNING_KEY`, unchanged).

New LIVE secrets — **all functions bind them, so they must exist before the next deploy**, even
while TEST stays active:

```bash
firebase functions:secrets:set RAZORPAY_LIVE_KEY_ID          # rzp_live_... from Dashboard (Live mode) → API Keys
firebase functions:secrets:set RAZORPAY_LIVE_KEY_SECRET      # shown once when the live key is generated
firebase functions:secrets:set RAZORPAY_LIVE_WEBHOOK_SECRET  # a NEW random value, different from the TEST one
```

If LIVE keys do not exist yet, set three **different** placeholders (e.g. `unset-live-id`,
`unset-live-secret`, `unset-live-webhook`). LIVE then fails closed (`key_id_wrong_mode`) while
TEST keeps working. Never reuse any TEST secret value for LIVE: the validator refuses it.

Mode switch (non-secret), file `functions/.env.shyblack-trading-intelli-3ce5b` (gitignored):

```
PAYMENT_MODE=test     # change to live only at the approved cutover
```

## 8. Webhook configuration

| Dashboard mode | URL | Secret |
|---|---|---|
| Test | `https://asia-south1-shyblack-trading-intelli-3ce5b.cloudfunctions.net/razorpayWebhook` (unchanged) | `RAZORPAY_WEBHOOK_SECRET` |
| Live | `https://asia-south1-shyblack-trading-intelli-3ce5b.cloudfunctions.net/razorpayWebhookLive` | `RAZORPAY_LIVE_WEBHOOK_SECRET` |

(Confirm the exact URLs from `firebase deploy` output.) Live events at launch: `payment.captured`,
`order.paid`, `payment.authorized`, `payment.failed`, `refund.created`, `refund.processed`,
`refund.failed`, `payment.dispute.created`. Add `token.*` and `order.notification.*` only when
LIVE AutoPay is enabled. Never point both dashboards at the same URL.

## 9. Deployment and rollback (do NOT run without owner approval)

**Step A — deploy the isolation code while staying in TEST** (safe, no LIVE):
1. Create the three LIVE secrets (real or placeholders, §7). Keep `PAYMENT_MODE=test`.
2. `firebase deploy --only functions,firestore:rules` (predeploy runs `npm test`).
3. Install an app build containing this Flutter change; check Subscription shows the TEST banner,
   AutoPay still visible in TEST, a TEST ₹69 payment still grants 24 h.

**Step B — LIVE cutover** (after B1, with explicit approval):
1. Set the real LIVE secrets (§7); add the Live webhook (§8); "Send test webhook" ⇒ HTTP 200.
2. Set `PAYMENT_MODE=live`; `firebase deploy --only functions`.
3. Owner makes **one** real ₹69 payment; check: entitlement `mode: live`, payment `captured`,
   webhook log `granted`/`already_granted`, app shows active, no TEST banner, no AutoPay.
4. Refund that payment from the Dashboard if desired; check access is removed.

**Rollback options after LIVE has taken real payments** (owner decision; neither is free):

| Option | What happens | Cost |
|---|---|---|
| R1 `PAYMENT_MODE=test` + redeploy functions | LIVE records stay tagged and are ignored | **Every driver who paid real money loses their remaining LIVE time at once**; a LIVE checkout in flight is refused at verification (`order_mode_mismatch`) and its webhook records `inactive_mode` without access ⇒ real ₹69 taken, no access ⇒ those payments must be **refunded** from the Dashboard |
| R2 redeploy the previous commit `bcd45a0` | old TEST-only code | refuses every LIVE key ⇒ backend down for LIVE; `razorpayWebhookLive` does not exist there, so the deploy offers to delete it and LIVE webhooks then fail and are retried; it also ignores `mode` tags |
| R3 stop new sales only | disable the pay button / pause the Live webhook while keeping `PAYMENT_MODE=live` | requires an app or backend change; existing paid time is kept |

Before LIVE has taken any payment, R1 is cost-free.

### Hazards of this working tree (until Step A is deployed)

- **An app built from this tree and installed before Step A hides AutoPay even in TEST**: the
  deployed (old) backend does not send `autopayAvailable`, which the app reads as false. Manual
  ₹69 payment is unaffected.
- **Every future `firebase deploy --only functions` fails until the three `RAZORPAY_LIVE_*`
  secrets exist**, even for an unrelated TEST fix (real values or three different placeholders).

## 10. Go-live readiness verdict

| Area | Status |
|---|---|
| TEST/LIVE isolation (code) | **PASS** (UNIT 74/74, 7/7 mutants caught) |
| Firestore security rules | **PASS** (EMULATOR 11/11) |
| Flutter (AutoPay hidden in LIVE, key from server) | **PASS** (419/419, analyze clean, debug build) |
| One-time ₹69 LIVE payments | **BLOCKED** — not deployed; no LIVE keys; no authorised LIVE test (B1–B3) |
| LIVE UPI AutoPay | **BLOCKED** (disabled by design, D3; B5) |
| App Check | **FAIL / not implemented** (B4) |
| **Overall LIVE go-live** | **BLOCKED** — code is ready for Step A; LIVE needs owner actions B1–B3 and explicit approval |
