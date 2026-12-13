# Real-device test report — moto g57 power

## Build and install
| Item | Value |
|---|---|
| APK | `build/app/outputs/flutter-apk/app-release.apk` (release, QA keystore, not debuggable) |
| SHA-256 | `d5e25de9300921cfc2c7b8fd17f94c25f10f95c26e5d16c2abb8acac5f41d55f` |
| Package and version | `com.shyblack.shyblack_smart_ride_accepter` 1.0.14 (16) |
| Signing certificate | `9a964a13…515239`, identical to the installed app before the update |
| Install | `adb install -r`: Success; `firstInstallTime` unchanged (data kept); installed hash = build hash |

## Results (REAL DEVICE)
| Check | Status |
|---|---|
| Launch, no crash (crash buffer empty) | PASS |
| Google login kept | PASS |
| Backend session created | PASS |
| Live subscription status shown ("Not active", Test Mode banner) | PASS |
| Manual payment and AutoPay sections clearly separate | PASS |
| "Account" heading shown once | PASS |
| Dashboard makes no false "auto accept is ON" claim | PASS (switch OFF, no banner) |
| Auto-accept switch stays OFF without entitlement | PASS (earlier build, same code path) |
| Ride history and stats kept (49/28/13/3) | PASS |
| 24-hour countdown | NOT TESTED (needs an active subscription) |
| Manual ₹69 Test Mode checkout | NOT TESTED (owner action needed) |
| UPI AutoPay set-up and cancellation | NOT TESTED (owner action needed) |
| Second-device revocation | NOT TESTED (needs a second device) |

No taps were sent in Uber, Rapido, Ola or payment apps. No real payments were made.
Screenshots are kept locally (outside the repository, because they show account details).
