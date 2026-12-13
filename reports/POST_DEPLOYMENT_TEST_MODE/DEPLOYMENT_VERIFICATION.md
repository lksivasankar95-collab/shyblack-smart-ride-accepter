# Deployment verification — Test Mode backend

Date: 2026-12-13 (checks 14:00–14:20 UTC). Project `shyblack-trading-intelli-3ce5b`, region `asia-south1`.
All checks are read-only or harmless probes. No secret values were printed. Labels: **REAL BACKEND** = against the deployed project.

## Functions (REAL BACKEND, `firebase functions:list`)
| Function | Type | Region | Runtime | Status |
|---|---|---|---|---|
| startSession | callable v2 | asia-south1 | nodejs22 | PASS: called by the phone 14:15:10 UTC, auth VALID |
| endSession | callable v2 | asia-south1 | nodejs22 | PASS (deployed); not yet called |
| createOrder | callable v2 | asia-south1 | nodejs22 | PASS (deployed); not yet called |
| createMandateOrder | callable v2 | asia-south1 | nodejs22 | PASS (deployed); not yet called |
| cancelMandate | callable v2 | asia-south1 | nodejs22 | PASS (deployed); not yet called |
| getSubscriptionStatus | callable v2 | asia-south1 | nodejs22 | PASS: phone loaded live status |
| verifyPayment | callable v2 | asia-south1 | nodejs22 | PASS (deployed); not yet called |
| getEntitlement | callable v2 | asia-south1 | nodejs22 | PASS (deployed); called by the app after status |
| razorpayWebhook | https v2 | asia-south1 | nodejs22 | PASS: probes below |
| expireEntitlements | scheduled, every 15 min | asia-south1 | nodejs22 | PASS: ran 14:14 UTC, `count: 0` |
| autopayRenewals | scheduled, every 5 min | asia-south1 | nodejs22 | PASS: ran 14:04 and 14:14 UTC, `notificationsRequested: 0, debitsSubmitted: 0` |

11 of 11 deployed.

## Secret bindings
- Every function declares all four secrets (`RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`, `ENTITLEMENT_SIGNING_KEY`), verified from the compiled manifests before deploy.
- Runtime access: PASS. The scheduled runs, the phone's `startSession` call and the webhook signature check all build the backend context, which reads all four secrets and refuses any non-`rzp_test_` key; none failed.
- Values match the local files (hash comparison, 2026-12-13): signing key public fingerprint `cbaf8f47…761754`; webhook secret identical (43 characters, no whitespace).

## Endpoint probes (REAL BACKEND)
| Probe | Expected | Result |
|---|---|---|
| GET /razorpayWebhook | 405 | PASS: 405 `method_not_allowed` |
| POST /razorpayWebhook, no signature | 400 | PASS: 400 `invalid_signature` |
| POST /razorpayWebhook, wrong signature | 400 | PASS: 400 `invalid_signature` |
| POST /startSession, signed out | 401 | PASS: 401 `sign_in_required` |
| POST /getEntitlement, signed out | 401 | PASS: 401 `sign_in_required` |
| Firestore REST read `users/probe`, signed out | 403 | PASS: 403 PERMISSION_DENIED |
| Firestore REST write `entitlements/probe`, signed out | 403 | PASS: 403 PERMISSION_DENIED |

## Firestore
- Indexes: PASS. `entitlements (status ASC, expiresAt ASC)` is deployed.
- Rules: PASS. The live probes deny anonymous reads and writes; the emulator suite (10/10, see SECURITY_AUDIT.md) covers the deployed `firestore.rules`.

## Not verifiable from this machine
- Exact IAM bindings and the Cloud Scheduler job configuration (no `gcloud`). Successful scheduled runs and secret reads show that they work.
- App Check: requests show `app: MISSING`. Expected, because App Check is not enforced (see SECURITY_AUDIT.md).
