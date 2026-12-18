# LIVE cutover and one real ₹69 payment test — 2026-12-18

Authorised by the owner (one real ₹69 payment from the owner's own account). Label: **REAL**.

## Backend

- `functions/.env.shyblack-trading-intelli-3ce5b`: `PAYMENT_MODE=live` (gitignored, only change).
- `firebase deploy --only functions --project shyblack-trading-intelli-3ce5b`: 12/12 functions
  updated successfully (predeploy tests 74/74).
- Health: both webhooks reject unsigned POST (400 `missing_signature`); `createOrder` without
  sign-in → 401; scheduler log `AutoPay renewals {disabled: true}`; 0 "configuration refused".
- Pre-checks: backend 74/74 (UNIT), rules 11/11 (EMULATOR), Flutter 419/419, analyze clean.

## Payment (Razorpay LIVE API, read-only fetch)

| Item | Value |
|---|---|
| Order | `order_UDXlnwxfHM5baw` — 6900 paise INR, status `paid`, attempts 2, notes.product `auto_accept_24h` |
| Attempt 1 | `pay_UDXlvwn2FDf1iN` — `failed` (UPI, BAD_REQUEST_ERROR), not captured, no charge |
| Attempt 2 | `pay_UDXnv08JDd3iu8` — `captured`, 6900 INR, UPI, 2026-12-18T14:34:26Z |
| LIVE payments on account | 2 (1 failed, 1 captured) — exactly one charge |

## LIVE webhook (`razorpayWebhookLive`, signatures valid — none rejected)

| Time (UTC) | Event | Result |
|---|---|---|
| 14:33:57 | payment.failed | failed |
| 14:35:02.720 | payment.authorized | pending |
| 14:35:02.804 | order.paid | **granted** |
| 14:35:03.920 | payment.captured | already_granted (idempotent) |

This also proves the LIVE webhook secret in the Razorpay Dashboard matches Secret Manager.

## Firestore (read via REST)

- `payments/order_UDXlnwxfHM5baw`: mode `live`, kind `one_time`, status `captured`, paymentId
  `pay_UDXnv08JDd3iu8`, 6900 INR, entitlementGranted `true`, period 2026-12-18T14:35:02.757Z →
  2026-12-19T14:35:02.757Z.
- `entitlements/<owner uid>`: mode `live`, status `active`, activatedAt 2026-12-18T14:35:02.757Z,
  **expiresAt 2026-12-19T14:35:02.757Z (24 h; 20:05:02 IST on 19 Dec)**.
- `auditLog` for the order: `order_created` 14:32:26, `entitlement_granted` (source webhook) 14:35:02.
- App `verifyPayment` called 14:35:12 (auth VALID). No `checkout_signature_invalid` audit entry ⇒
  checkout signature passed; Razorpay fetch found the order already granted (`already_granted`,
  no second period). Note: `signatureVerified` stays `false` on the payment doc because the
  already-granted path writes nothing — bookkeeping only, not a security gap.

## App / install

- 1.0.36+38 release APK built: `build/app/outputs/flutter-apk/app-release.apk`, SHA-256
  `330a230283e4a1ff05a5deb0912d1f1d9e2d3b990acb1c803b42a68954b9d4e5`, v2 signature verified,
  signer SHA-256 `9a964a13…515239` (owner QA key, CN=SIVA). No Razorpay secret or key id in APK.
- **Install BLOCKED**: USB link drops during transfer (4 attempts: corrupted APK / write failed /
  device lost). Phone still on 1.0.35+37 (same app code; only the version differs), data intact.
- Payment was made from 1.0.35; no "Entitlement token rejected" in phone logs.

## Verdict

| Check | Status |
|---|---|
| LIVE backend deployed, PAYMENT_MODE=live | PASS |
| Exactly one real ₹69 capture | PASS |
| Amount / currency / order id | PASS |
| LIVE webhook signature + grant, idempotent replay | PASS |
| Entitlement LIVE, 24 h | PASS (expiry observed only as stored value) |
| Checkout signature via app | PASS (no invalid-signature audit; field not set — note above) |
| AutoPay off in LIVE | PASS |
| 1.0.36 install | BLOCKED (USB) |
