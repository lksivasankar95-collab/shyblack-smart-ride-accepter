# Entitlement security audit

The backend is the source of truth; the phone verifies a backend-signed, short-lived token (ECDSA P-256).

| Condition / case | Enforced where | Evidence |
|---|---|---|
| Firebase user authenticated | every callable (`requireUid`) | Live probe: 401 `sign_in_required` |
| Payment verified by the backend (checkout signature + Razorpay fetch, or a signed webhook) | `verifyCheckout`, `applyCapturedPayment` | UNIT; REAL: Test Mode ₹69 → `verifyPayment` 200 → Active, "Last payment: verified" |
| Client success callback never unlocks | `verifyCheckout` uses the server's order id | UNIT "checkout callback cannot unlock…" |
| Entitlement active and server time before expiry | `evaluateEntitlement` (server clock) | UNIT expiry tests; REAL: expiry exactly 24 h after verification |
| Valid device session | `requireActiveSession` / evaluate | UNIT logout and second-device tests |
| Valid signed token on the phone | Kotlin `EntitlementPolicy` (signature, uid, session, expiry, boot-time clock) | Kotlin 12 entitlement tests, including the fail-closed dispatch matrix |
| Refund / dispute | `revokePaymentPeriod`; `refund.failed` does not restore | UNIT; REAL refund NOT TESTED (webhook unverified) |
| Duplicate webhook | event-id idempotency | UNIT |
| Failed debit | renewal → failed, no retry, manual offered | UNIT |
| Delayed webhook / Razorpay down | payment stays pending, not entitled | UNIT "Razorpay unavailable during verification" |
| Offline / backend unavailable | Flutter fails closed; native gate needs a valid token | REAL DEVICE (earlier build): "verification unavailable", auto-accept blocked |
| Invalid / forged token | Kotlin signature check | Kotlin UNIT |
| Local device time not trusted | server `serverNow`; native uses boot-elapsed time | UNIT; countdown offset fix (6c5adae) |

## Known gap (important)
Refunds and disputes reach the backend **only by webhook**. While the webhook signature fails, a refunded payment keeps its access until it expires (at most 24 h). Fixing the webhook is required before Live Mode.

## Platform safety (unchanged)
`ComplianceGate`, `DispatchAuthorizationPolicy`, the UPI protection policy and `OperatorControlPolicy` are **not modified** by the billing work (verified: no billing commit touches `android/`). A subscription unlocks ShyBlack features only.

Observed on the phone: after the Test Mode payment, the owner switched Automatic acceptance ON. With a valid entitlement and the platform permission enabled in this build, real taps are possible once monitoring starts. This is an owner decision; this work did not change it.
