# Auto-Accept Configuration Report

Label: **REAL DEVICE** (runtime state read back from native `DetectionStore` through the Diagnostics screen, and from Android `dumpsys`).

## Gates

| Gate | Before mission | Now | How enabled |
|---|---|---|---|
| `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` (Kotlin, compile-time) | false | **true** | Source change, owner-authorized 2026-12-11 |
| `kPlatformAcceptanceAuthorized` (Dart, compile-time) | false | **true** | Source change |
| `automaticAcceptanceEnabled` (production runtime opt-in) | false (forced) | **ON** | Settings → Automatic acceptance → confirmation dialog → **ENABLE** (06:45:57 +0530) |
| Real platform actions (derived: gate ∧ production opt-in; not test mode) | NOT ALLOWED | **ALLOWED** | Follows from the two rows above |
| Test mode / test decision flag | OFF | OFF | Unchanged (test mode would force real actions off) |
| Accessibility `canPerformGestures` | absent | **true** (runtime capabilities=161) | Manifest XML |

Evidence: `03_enable_dialog.png` (warning dialog), `04_auto_accept_enabled.png` (switch ON), `05_diagnostics_runtime_config.png` (native read-back: **Production auto accept ON, Test decision flag OFF, Real platform actions ALLOWED, Auto Accept outcome PRODUCTION_ON, Accessibility CONNECTED, Foreground service ALIVE**). The screenshot was cropped to remove an unrelated OTP notification.

## Filters (inspected, NOT changed)

| Filter | Value |
|---|---|
| Minimum fare | **₹50** (5000 paise) |
| Maximum pickup distance | **2.0 km** at mission start → **5.0 km** from about 07:07 (changed on the device, not by Claude; see `08_reenabled_settings_pickup_5km.png`) |
| Confidence threshold | **60 %** |
| Platforms monitored | Rapido, Uber, Ola |
| Fail-closed rules | Missing or unreadable pickup, ambiguous fare, stale or expired offer, duplicate, secure/UPI app present, foreground conflict, ShyBlack's own window → **no tap** |

## Safety invariants still in force
- The opt-in needs the confirmation dialog. Turning it off is immediate.
- Reboot or app update forces it OFF (restore receiver). **Correction:** in 1.0.2–1.0.3, opening the app after an update re-enabled it from Flutter's stored value (F4 in FAILURE_ANALYSIS). Since **1.0.4**, native accepts OFF→ON only within 60 s of the confirmation dialog (`AutoAcceptEnablePolicy`). Verified on the device at 07:18 (`06_…`, `07_…`), then re-enabled through the dialog at 07:19:50 (`08_…`, `09_…`). Flutter mirrors native OFF (`_reconcileAutoAccept`).
- ADB/intent operator controls are still debug-build only. This is a release build, so the operator controls are inactive and were not used.
- Every dispatch re-runs `DispatchAuthorizationPolicy` (monitoring running, no secure app, foreground platform matches, node fresh, same window).
