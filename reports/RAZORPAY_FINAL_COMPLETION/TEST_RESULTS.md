# Test results (2026-12-13)

## Automated (clean worktree of commit bb1ef94, without the other session's uncommitted work)
| Suite | Result |
|---|---|
| `flutter analyze` | PASS: no issues |
| `flutter test` | PASS: 336/336 |
| Backend `npm test` | PASS: 52/52, 0 skipped (8 new: webhook stages, diagnosis, retry/idempotency, refund.failed, refund double, payment history ×2…) |
| Kotlin `:app:testDebugUnitTest` | PASS: 486/486, 0 skipped |
| Firestore rules emulator | PASS: 10/10 (main working tree; rules unchanged) |

For reference, the main working tree including the other session's uncommitted work: Flutter 345/345, Kotlin 499/499.

## Required coverage map
| Area | Tests |
|---|---|
| Valid / invalid / missing / malformed signature, invalid JSON | backend "webhook verification stages" |
| Duplicate event; retry after a rejected delivery | backend |
| Payment captured / failed; refund processed / failed | backend |
| Token confirmed / rejected / cancelled / paused | backend autopay suite |
| Daily mandate configuration (frequency daily, max ₹69) | backend autopay set-up test; real API probe |
| Entitlement expiry; device-session revocation | backend + Kotlin |
| Flutter login/logout, subscription screen, payment and mandate states, expired, offline/backend failure, payment history | `subscription_flow_test.dart` (20), `auth_flow_test.dart`, `subscription_countdown_test.dart` |
| Kotlin valid/expired/invalid token, revoked session, ComplianceGate, platform authorization | `EntitlementPolicyTest` (12), `DispatchAuthorizationPolicyTest`, `AutoAcceptPolicyTest`, `ComplianceHardBlockTest` |

## Real backend / real device
| Check | Status |
|---|---|
| Test Mode ₹69 pay-once on the phone → backend verified → exactly 24 h → app Active | PASS (REAL DEVICE + REAL BACKEND) |
| Payment history and new webhook diagnostics on the live backend | PASS (deployed; probes) |
| Webhook 200 with a fresh Razorpay event | NOT TESTED (no fresh event) |
| AutoPay mandate on the phone | NOT TESTED (blocked; see BLOCKERS) |
| Refund revokes access (real) | NOT TESTED |

## Release build
**NOT BUILT.** The build from the clean worktree was stopped by Claude Code because the computer was critically low on memory (not a build error). It was not restarted.
