# Subscription implementation report — Option C (UPI AutoPay + one-time), TEST MODE

Date: 2026-12-13 · Branch: `platform-aware-fixes-1.0.14` · Razorpay: **Test Mode only** ·
Backend: **not deployed** · Release APK: **not built** (owner approval required).

## What was built

**Backend** (`functions/src/`)
- `core/autopay.ts` (new):
  - UPI AutoPay mandate set-up (`createMandateOrder`): Razorpay customer + ₹69 `daily` UPI authorization order.
  - Token linking (`linkMandateToken`, `applyTokenEvent`). Out-of-order token webhooks are handled, and `cancelled`/`rejected` are final.
  - Renewal scheduler (`runAutopayRenewals`): pre-debit notification, then a debit only after expiry plus 24 h of notice. One claim-based attempt per period, never retried automatically.
  - Notification webhooks (`applyNotificationEvent`).
  - Cancellation (`cancelMandate`).
  - Status for the app (`getSubscriptionStatus`).
- `core/common.ts` (new): the shared gateway interface, dependencies, errors and session check, moved out of `service.ts`.
- `core/service.ts`:
  - Manual payment refused while access is active, and refused while an AutoPay debit is in flight unless the driver explicitly consents.
  - Capture handling per order kind: mandate linking and renewal status.
  - `payment.failed` handling for renewals and mandate registration.
  - Token and notification webhook routing.
- `index.ts`: Razorpay gateway implementation, a Test-Mode-only key guard, and new callables `createMandateOrder`, `cancelMandate` and `getSubscriptionStatus`. A new scheduled function `autopayRenewals` runs every 5 minutes.
- `firestore.rules`: owner-only read of `mandates` and `renewals`; all client writes denied.

**Flutter** (`lib/features/subscription/`, new)
- Supporting files: models, Cloud Functions client, native entitlement bridge, Razorpay checkout wrapper (`razorpay_flutter` 1.4.7), and controllers.
- Device session: started at sign-in, reused only for the same uid, and revocation is watched.
- Logout ends the server session and clears the native gate.
- Subscription screen:
  - Status, ₹69 / 24 h, expiry and server-clock countdown, last payment status.
  - AutoPay set-up, mandate status, next expected renewal, failure reasons, and cancel with an explanation.
  - Manual ₹69 payment, with a consent dialog while a debit is pending.
  - Policies viewer, account and logout, and a Test Mode banner driven by the server key.
- Settings: a new Subscription entry. The Automatic acceptance switch can be turned ON only when the native gate reports a valid server-signed entitlement; OFF is always allowed.
- Login screen: shows why the driver was signed out (account used on another phone).

**Android**
- `EntitlementGate`: stores the session's uid.
- `MainActivity`: status map exposes `sessionId` and `sessionUid`.
- R8 keep rules for the Razorpay SDK.
- The Kotlin gate itself (signature, uid, session, boot and monotonic-age checks before every tap) is unchanged.

**Docs**
- `docs/legal/*`: ₹69 / 24 h definition, payment verification, UPI AutoPay consent, pre-debit notification, cancellation, refunds, AutoPay data and retention, and contact shyblacktrader@gmail.com. Business placeholders are left for the owner.
- `docs/billing/*`: this report, the API and schema, webhook set-up, the security audit, and the feasibility report.

## Behaviour changes (intentional)

- A one-time payment is refused while access is active (`already_active`). Previously it queued another 24 h. Two backend tests that relied on the old behaviour were rewritten to build the queue through two checkouts opened before access began.
- Turning automatic acceptance ON now requires a valid entitlement. Existing installs keep their saved flag, but the native gate already blocks taps without an entitlement.
- Every app start registers the phone as the account's single active device.

## Razorpay verification performed (Test Mode)

- Key pair: read-only `GET /v1/orders?count=1` returned HTTP 200, so the ID and secret match.
- Mandate order schema: `POST /v1/customers` (test customer "ShyBlack API check") and `POST /v1/orders` with `method: upi`, `token{max_amount: 6900, expire_at, frequency: daily}` and amount 6900 returned HTTP 200, status `created`. No checkout or payment was made.
- Everything else was tested against a fake gateway (UNIT). **No end-to-end Test Mode payment, mandate, notification or debit has been run**, because the backend is not deployed.

## Test results (all executed 2026-12-13 on the current source)

| Suite | Command | Result | Label |
|---|---|---|---|
| Backend | `cd functions && npm test` | **44 / 44 pass** (22 existing, 2 of them rewritten; 22 new) | UNIT |
| Flutter analyze | `flutter analyze` | **No issues** | — |
| Flutter | `flutter test` | **326 / 326 pass** (308 existing; 18 new) | UNIT / widget |
| Kotlin | `gradlew :app:testDebugUnitTest --rerun` | **485 / 485 pass**, 0 skipped (fresh result files) | UNIT |
| Android compile | `flutter build apk --debug` | see the final report in the session | build only, not installed |
| Release build | — | **not run** (needs owner approval) | — |
| Device | — | **not run** | — |

Coverage of the requested cases:
- **Backend:**
  - Payment orders, invalid and valid signature.
  - Duplicate webhook and duplicate capture.
  - Refund and dispute, expiry (exactly at expiry is denied).
  - Device session replacement and concurrency, unauthorized and revoked sessions.
  - Mandate set-up, confirmation and rejection; notification and debit timing; failure, pause and cancellation; ambiguous errors; manual-versus-AutoPay duplicate prevention.
- **Flutter:**
  - Login and session start, session reuse and other-account rejection, logout, revocation sign-out.
  - Payment initiation, success, server pending, server rejection, checkout failure and cancellation.
  - AutoPay set-up and cancellation, pending-debit consent.
  - Active, expired and failed-renewal screens.
  - The switch blocked without a subscription.
- **Kotlin:** valid, invalid and forged token; expired; revoked or replaced session; missing entitlement; dispatch refused without an entitlement; platform authorization still required.
