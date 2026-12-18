# Subscription security audit — 2026-12-13

Scope: `functions/`, `firestore.rules`, Kotlin `entitlement/` and the dispatch gate, Flutter
`lib/features/subscription/`. This is a self-review of code written in this session, not an
independent audit.

## Controls verified (by code and UNIT tests)

| Control | Where | Evidence |
|---|---|---|
| No Razorpay secret, webhook secret or signing key in the app, APK or Git | Secrets in Secret Manager (`defineSecret`); the app receives only the public `keyId` | grep of staged diff for `rzp_live_`, `rzp_test_<14 chars>`, private keys: none |
| Test Mode only | `requireTestKey()` in `functions/src/index.ts` refuses non-`rzp_test_` keys | code |
| Key pair valid | Read-only `GET /v1/orders?count=1` with the stored pair → HTTP 200 | run 2026-12-13 |
| Access never unlocked by a client callback | `verifyCheckout` checks the HMAC signature **and** fetches the payment; only `captured` grants | backend tests |
| Webhook authenticity | HMAC-SHA256 over the raw body, constant-time compare | test "webhook with an invalid signature is rejected" |
| Webhook idempotency | `webhookEvents/{eventId}` written in the same transaction | duplicate webhook tests |
| One grant per payment/order | `entitlementGranted` flag per order; a second payment on a paid order never extends | tests |
| No duplicate AutoPay debit | Claim-based state machine; ambiguous failures go to `error` and are never retried; debit skipped if already renewed | tests |
| No debit before expiry | Debit only when now ≥ max(cycle expiry, notification + 24 h) | test "never charged before the current access expires" |
| Manual payment cannot double-charge silently | Refused while active; needs explicit consent while an AutoPay debit is in flight | backend and widget tests |
| Clients cannot write entitlement, payment, session, mandate or renewal data | `firestore.rules`: all writes denied; reads limited to own docs; token/webhook/audit collections unreadable | rules file (not emulator-tested, see risks) |
| One active device per account | `startSession` transaction revokes the previous session; serialised concurrent logins leave exactly one active | test "concurrent logins…" (MemoryStore serialises transactions as Firestore guarantees) |
| Revoked session sees no account data | `getSubscriptionStatus` and `getEntitlement` | tests |
| On-device enforcement before every tap | Kotlin `EntitlementGate.isValid` in the decision and in `DispatchAuthorizationPolicy` (`entitlementValid`); ECDSA P-256 signature, uid, session, boot and monotonic-age checks; blank public key fails closed | Kotlin tests (485 pass) |
| Platform authorization unchanged | `ComplianceGate`, `DispatchAuthorizationPolicy` and all other gates untouched; a subscription never bypasses them | Kotlin test "platform authorization is still required with a paid subscription" |
| Flutter cannot unlock | The auto-accept switch asks the native gate; Flutter only relays server tokens, which Kotlin verifies before storing | widget test "without an active subscription the switch cannot be turned ON" |
| Logs | Flutter logs only error codes and exception types; backend logs no secrets | code review |

## Risks and open items

1. **App Check is not enforced** (`enforceAppCheck: false`). Any signed-in Firebase user can
   call the callables from outside the app. Every operation is still per-uid and server-
   validated, but order creation could be spammed. Recommend Play Integrity App Check
   before going live.
2. ~~**Firestore rules were not run in the emulator** in this session.~~ **Resolved
   2026-12-18:** `firestore-rules-test/` runs the rules in the Firestore emulator
   (EMULATOR 11/11 pass; see `reports/RAZORPAY_LIVE/PHASE3_IMPLEMENTATION.md`).
3. **The AutoPay flow has only been tested against a fake gateway.** Real Razorpay
   behaviour of the decoupled flow (`notification.payment_after`, notification event names,
   daily-cycle rule, debit timing) needs a Test Mode end-to-end run after deployment.
4. **PII:** the mandate stores the email address and mobile number from checkout (Razorpay
   requires them for each debit). They are readable only by the owner's uid.
5. **The entitlement signing key does not exist yet.** Until it and the matching app public
   key are configured, every build fails closed (auto-accept never authorized).
6. A refund of an AutoPay renewal removes only that payment's unused period (same logic as
   one-time payments). Cancelling a mandate does not refund the current period.
