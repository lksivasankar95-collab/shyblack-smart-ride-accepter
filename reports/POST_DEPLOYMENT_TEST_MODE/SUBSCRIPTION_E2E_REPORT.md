# Subscription end-to-end — Test Mode

Device: moto g57 power (REAL DEVICE), release APK `d5e25de9…41d55f`. Backend: deployed Test Mode project.

## Automated tests (UNIT / widget)
| Area | Status | Evidence |
|---|---|---|
| Backend payment, entitlement, session and AutoPay logic | PASS | 44/44 backend tests |
| Flutter subscription screens and flows (fakes) | PASS | 331/331 Flutter tests (18 in `subscription_flow_test.dart`) |
| Native entitlement gate and dispatch fail-closed matrix | PASS | 486/486 Kotlin tests |

## Flutter integration audit (code review)
| Item | Status | Notes |
|---|---|---|
| Google sign-in (Firebase Auth) | PASS | The callable requests show `auth: VALID` |
| Functions region and names | PASS | `FirebaseFunctions.instanceFor(region: 'asia-south1')`; all 8 callable names match the deployed functions |
| No Razorpay secret in the app | PASS | The key id comes from the backend order; the APK scan finds no `rzp_test_`, `rzp_live_` or PEM key |
| Public entitlement key in the release build | PASS | The key from the Windows user variable `SHYBLACK_ENTITLEMENT_PUBLIC_KEY` is embedded in the dex (fingerprint `cbaf8f47…761754`); keys not rotated |
| Checkout callback cannot unlock | PASS (UNIT) | Access only after backend `verifyPayment` and captured-payment checks |

## Real-device flows
| Flow | Status | Evidence |
|---|---|---|
| A. Launch and Google login | PASS | Signed in, no crash, data kept |
| B. Backend session creation | PASS | `startSession` 14:15:10 UTC, verification passed; no client error |
| C. Subscription status loading | PASS | Live status: Test Mode banner, "Not active", AutoPay "Not set up", Pay once (`pd_02_subscription.png`) |
| D. Manual ₹69 Test Mode checkout | **NOT TESTED** | Needs the owner to complete Razorpay's Test Mode checkout on the phone |
| D. Signature verification, capture, exactly 24h, app refresh | **NOT TESTED** | Depends on D |
| F. Failed payment / cancelled checkout | **NOT TESTED** (real device) | PASS (UNIT) |
| F. Invalid signature | PASS (REAL BACKEND, webhook) and PASS (UNIT, checkout) | — |
| F. Duplicate webhook | PASS (UNIT) | Real delivery NOT TESTED |
| F. Expired entitlement | PASS (UNIT) | Real 24h expiry NOT TESTED |
| F. Backend unavailable | PASS (REAL DEVICE, earlier build `3ea7c34e…`) | Clear "verification unavailable" message, auto-accept blocked |
| F. Logout and second-device revocation | **NOT TESTED** (real device) | PASS (UNIT); needs a second device |
