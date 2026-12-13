# Security and payment-rules audit — post-deployment

| Rule | Status | Evidence |
|---|---|---|
| Razorpay Test Mode only; reject Live keys | PASS | `requireTestKey()` runs on every function invocation; the live key id is a test key (format check, value not printed); the app shows the Test Mode banner from the server's `testMode` |
| No Razorpay secrets in Flutter, APK, Git or logs | PASS | APK scan: no `rzp_test_`, `rzp_live_` or PEM key block (only BoringSSL label strings in `libflutter.so`); tracked-file scan clean; secrets only in Secret Manager and `%USERPROFILE%\.shyblack-secrets` (outside Git) |
| A checkout callback alone never unlocks | PASS (UNIT) | "checkout callback cannot unlock with a payment from another order", "invalid payment signature is rejected…" |
| Only a verified captured payment grants access | PASS (UNIT) | "pending (authorized, not captured) payment is not entitled", "Razorpay unavailable during verification: pending, not entitled" |
| Each payment grants exactly 24h | PASS (UNIT) | `PERIOD_MS = 24h`; "verified captured payment grants exactly 24h…", "second captured payment on a paid order does not extend" |
| Duplicate webhooks never grant twice | PASS (UNIT) | "duplicate webhook and webhook+checkout grant only one 24h period" |
| Expired, refunded, disputed and revoked access fails closed | PASS (UNIT) | Expiry, refund, dispute, logout and second-device tests; Kotlin fail-closed matrix |
| Auto-accept blocked without a backend-signed entitlement | PASS (UNIT + REAL DEVICE) | Kotlin `DispatchAuthorizationPolicy` requires a valid entitlement; on the phone the switch shows "Subscription required" and stays OFF |
| Platform authorization unchanged | PASS | `ComplianceGate`, `DispatchAuthorizationPolicy`, the UPI protection policy and `OperatorControlPolicy` are not modified by this work |
| Firestore: clients cannot write | PASS | Emulator 10/10 plus a mutation check (a weakened rule fails 2 tests); live anonymous read and write denied (403) |
| Webhook authenticity | PASS | HMAC check; wrong or missing signature returns 400 on the live endpoint |
| Callables require sign-in | PASS | Live 401 `sign_in_required` without auth |
| App Check | **OPEN** | Not enforced (`app: MISSING`). Plan: monitor first; the Play Integrity provider may reject sideloaded installs, so enforce only after the real device shows as verified |
| Dependency vulnerabilities (backend) | PASS | `npm audit --omit=dev`: 0 |

## Automated suites run for this report
| Suite | Result |
|---|---|
| `flutter analyze` | PASS: no issues |
| `flutter test` | PASS: 331/331 |
| Backend `npm test` | PASS: 44/44, 0 skipped |
| Kotlin `:app:testDebugUnitTest --rerun` | PASS: 486/486, 0 skipped |
| Firestore rules emulator | PASS: 10/10 |
