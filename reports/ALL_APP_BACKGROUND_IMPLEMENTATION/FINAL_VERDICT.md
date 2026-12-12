# Final Verdict: All-App + Background + Screen-Off Compatibility

**Automatic action dispatch stayed DISABLED for the whole project.** No taps sent; thresholds, eligibility, dedupe and dispatch code unchanged. Device state was only read (passive snapshot).

## Detection verdicts (moto g57 power, Android 17 only)

| Scenario | Verdict |
|---|---|
| Ride app foreground (Rapido) | PASS (REAL DEVICE) |
| Home launcher foreground | PASS (REAL DEVICE, 1 offer, earlier build) |
| Chrome / WhatsApp / YouTube / Instagram / Dialer foreground | NOT VERIFIED |
| Background + app switching (service survival) | PASS (REAL DEVICE, earlier) |
| Screen locked | NOT VERIFIED |
| Screen off | PARTIAL: service survives about 8 s; **offer reading with the screen off NOT VERIFIED** |
| Other devices / Android versions | NOT TESTED; no universal claim |

## Action verdict

**DISABLED / NOT EVALUATED.** The ₹94 duplicate-tap incident is **UNRESOLVED** (`DUPLICATE_INCIDENT_STATUS.md`).

## Implemented (UNIT-tested, not yet installed on a device)

- 10 explicit monitoring states with reasons (`MonitoringCapabilityPolicy`). The UI no longer shows "Monitoring" unless the AccessibilityService is actually bound, the FGS is alive, the screen is on and unlocked, and no restriction applies.
- Screen-off/lock instrumentation (`ScreenContextTracker` + receiver) with per-state counts, log field and privacy-safe export.
- Tests: Flutter 283/283, Kotlin 379/379, analyze clean.

## Files changed

New:
- `android/.../service/MonitoringCapabilityPolicy.kt`
- `android/.../accessibility/ScreenContextTracker.kt`
- `android/.../test/.../service/AllAppBackgroundCompatibilityTest.kt`
- `lib/domain/entities/monitoring_capability.dart`
- `test/all_app_background_test.dart`
- this folder

Modified:
- `ShyBlackAccessibilityService.kt`: screen receiver, counters, `screen=` log field, `isBound()`
- `DetectionStore.kt`: `save/loadScreenContext`
- `MainActivity.kt`: capability and screen context in snapshot and device report
- `native_bridge.dart`, `monitoring_state.dart`, `monitoring_controller.dart`, `shy_widgets.dart` (`StatusPill`), `dashboard_page.dart`, `monitoring_page.dart`, `diagnostics_export.dart`

## Blockers / awaiting approval

1. Install the new debug build and run `DEVICE_VALIDATION_PLAN.md` (V1–V9).
2. Any action-related change (duplicate fix) needs explicit approval.
3. Test-mode decisions do not reach Flutter history (observability limit during validation).
4. Automatic acceptance is still ON in Settings (`automatic_acceptance_enabled=true`); only test mode blocks it. Turn it off in the app's Settings.
