# Addendum: Compliance Gate OFF (owner decision, 2026-12-12)

**DEBUG BUILD, NOT RELEASE.** Device: moto g57 power, Android 17. APK SHA-256 `6b8e1b1434d4473fb07b4d1774e05506c92b900d053c77e87142df27a640cc18`.
**Automated acceptance is NOT production-ready.** Rapido, Uber and Ola are **manual-only** until documented platform authorization exists.
**No real platform action was sent.**

## Owner decisions and their status

| # | Decision | Status | Label |
|---|---|---|---|
| 1 | `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` as a build-level hard block | **DONE**: Kotlin `false`, Dart mirror `kPlatformAcceptanceAuthorized = false`, a sync test reads the Kotlin source. `PlatformInteractionPolicy` now ANDs with the gate, so every platform is MANUAL whatever the setting says. The Settings switch is disabled (`onChanged: null`) | UNIT + REAL DEVICE |
| 2 | Restore the minimum fare to ₹50 | **NOT DONE: BLOCKED.** See below. The device still holds ₹42 (4200 paise) in both the Flutter DB and the native prefs | REAL DEVICE |
| 3 | Production auto-accept OFF, test mode ON | **VERIFIED**: `automatic_acceptance_enabled=false`, `auto_accept_test_mode=true`, `real_platform_actions_allowed=false` | REAL DEVICE |
| 4 | No real platform taps | **VERIFIED**: 0 `accept-dispatch`/`performAction`/`dispatchGesture` lines since install. Every input event 18:54–18:55 went to the StatusBar, NotificationShade, ShyBlack or the launcher; none went to a ride app | REAL DEVICE |
| 5 | Regression tests: dispatch blocked even with the production setting ON | **DONE**: `ComplianceHardBlockTest` (8 tests), plus new shipped-build tests in 4 existing classes and `test/compliance_gate_test.dart` (5 tests) | UNIT |
| 6 | Preserve offer history and migration safety | **VERIFIED**: `adb install -r`. Schema stays v6; 0 of 17 pre-install offer ids missing afterwards (51 rows after new offers drained in). Unit test: a v6 DB with a stored opt-in reopens with the opt-in ignored, the fare floor kept and the history kept | REAL DEVICE + UNIT |
| 7 | Build, install, verify on the device, push | Build/install/verify **DONE**; push: see the final report | REAL DEVICE |

## On-device proof that the gate is effective

From `logs/gate_off_postinstall_verification.txt` (ids redacted):

```
18:53:33 ShyBlackRestart: restart-broadcast action=MY_PACKAGE_REPLACED status=running   (monitoring survived the update)
18:53:46 accept-simulated ... reason=simulated_not_executed:blocked_by_compliance_gate target=ocr:MATCH   (Uber ₹90.06)
18:54:24 accept-simulated ... reason=simulated_not_executed:blocked_by_compliance_gate target=node:CONFIRM (Rapido ₹63)
18:55:29 accept-simulated ... reason=simulated_not_executed:blocked_by_compliance_gate target=node:CONFIRM (Rapido ₹56)
```

On the previous build the same offers were reported as `blocked_by_safety_gate` (test mode). The reason is now the build-level gate, which no setting can bypass.

## Why ₹50 was not restored (BLOCKED)

Flutter's SQLite `settings` table is authoritative and is pushed to native (`MonitoringController._pushSettingsNow`). Changing only the native prefs would be overwritten. The only supported path is ShyBlack's own **Fare settings** screen.

At 18:54 Claude made **one** tap inside ShyBlack's dashboard (input_interaction 18:54:33.389 → ShyBlack MainActivity). By then the user was actively using the phone: a phone call was in progress, there were continuous touches from 18:54:05, the History tab and launcher were opened, and live Rapido offer overlays were showing. Claude stopped all screen interaction, because driving the UI while ride-offer windows can appear risks touching a ride app (CLAUDE.md rule 7). The fare was **not** changed.

**To finish:** in ShyBlack → Dashboard → *Fare settings*, choose the ₹50 preset and apply. Or let Claude do it when the phone is idle and the ride apps are offline. Afterwards both stores should read `minimum_fare_paise=5000`.

## Behaviour changes (intentional, owner-ordered)

- The Kotlin and Dart gates are `false`. `ComplianceGate.STATUS_LABEL`, the Dart `Disclosures`, the accessibility-service description, the FGS manifest property and the notification texts now say that ShyBlack never taps and the driver accepts.
- `PlatformInteractionPolicy.autoSupported/productionEnabledFor/mode` take `complianceAuthorized` (default: the gate). Rapido and Ola are now MANUAL too. The highlight label reads "manual only", and the platform report says `manual_only`.
- The Settings "Automatic acceptance" switch is disabled. Its confirmation dialog is unreachable but kept for a future authorized build.
- Existing tests that asserted the 2026-12-11 shipped value (gate true) were **updated**, not skipped or deleted. Each still checks the mode logic with an explicit `complianceAuthorized = true` and now also asserts the shipped build is blocked:
  - `AcceptancePipelineTest`: 2 tests
  - `AutoAcceptMissionTest`: `shippedDecision` takes `complianceAuthorized`, plus 1 new test
  - `AutoAcceptPolicyTest`: 1
  - `DispatchAuthorizationPolicyTest`: 1
  - `PlatformInteractionPolicyTest`: 2, plus 1 new
  - `OfferEvaluatorTest`: 1 (`disabled_by_compliance_gate`)
  - `test/acceptance_lifecycle_test.dart`: 1
  - `test/persistence_test.dart`: 1

## Test results

| Gate | Result | Log |
|---|---|---|
| flutter analyze | No issues found | `logs/gate_off_flutter_analyze.txt` |
| flutter test | **290/290** (was 286; +4 net from `compliance_gate_test.dart`) | `logs/gate_off_flutter_test.txt` |
| Kotlin `testDebugUnitTest --rerun-tasks` | **403/403**, 0 skipped (was 393; +8 `ComplianceHardBlockTest`, +1 mission, +1 platform) | `logs/gate_off_gradle_test.txt` |
| Debug APK | Built, SHA-256 above | `logs/gate_off_build_debug.txt`, `logs/gate_off_apk_sha256.txt` |
| Install | `Success` (in place, data kept) | `logs/gate_off_install.txt` |

## Remaining blockers

1. **Minimum fare is still ₹42 on the device** (see above).
2. **No platform authorization** for automated acceptance (Rapido, Uber, Ola). This is why the gate is off.
3. S3 (FAILED inferred from old screens) is still open by design. F2, N2 and U5 are open; see known-issues.
4. `ActionSingleFlightGuard.markDispatched` is not wired, and guard refusal is not device-verified (it now cannot fire, because nothing is dispatched).
5. Ola is unverified (0 observations).
6. Reboot recovery is blocked by the PIN; Instagram foreground is blocked (not installed); screen-off ≥ 10 min is blocked.
7. Not yet verified on the device: the Flutter Settings/Diagnostics screens showing "Unavailable" (UI not inspected, to avoid touching the phone while it was in use).
