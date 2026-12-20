# Action providers on Android 17, Shizuku lifecycle, and Uber/Ola driver-accept confirmation (1.0.43+45)

Date 2026-12-19 · Branch `platform-aware-fixes-1.0.14` (base `cd97037`, 1.0.42+44) · Labels: **UNIT**, **BUILD**, **REAL DEVICE (read-only)**, **DOCS**. No ride was accepted, no tap was sent to any ride app, and no **EMULATOR** result exists.

The spec asked to "continue from 1.0.41+43", but the repository and the phone were already on 1.0.42+44, so this build is **1.0.43+45**.

## 1. What the spec asked and what was done

| # | Requirement | Result |
|---|---|---|
| 1–2 | Shizuku via official APIs: connection, authorization, capability detection, lifecycle | **Implemented.** Uses `dev.rikka.shizuku:api`/`provider` 13.1.5 (latest on Maven Central). Includes binder-received (sticky), binder-dead and permission-result listeners, ping/version/uid/permission reads, and a driver-initiated permission request. Covered by UNIT tests. Not exercised on the device, because Shizuku is **not installed** on the phone (REAL DEVICE, `pm list packages`). |
| 3 | Privileged input where the device explicitly authorizes it | **Probe only; nothing to implement.** `INJECT_EVENTS` is a signature permission, granted only to apps signed with the device platform key. The probe now also reports `platformSigned`, via `checkSignatures("android", self)`. No user-grantable input API appears in the Android 17 feature or behaviour-change docs (DOCS). |
| 4 | Keep Accessibility Gesture independent | Unchanged. It is still the only provider that can dispatch. The dispatch path never makes a Shizuku binder call: it uses the status cached by the Settings screen (`liveShizuku = false`), and `platformSigned` is computed once per process. |
| 5 | Provider capability matrix for Android 17 | §2 below, and live in-app under Settings → Action providers (plus a new "Shizuku connection" card). |
| 6 | Never report unsupported as working | A connected Shizuku still reports the action provider as `UNSUPPORTED`. The Dart view ignores any `inputSupported=true` from native code. The selector never falls back to another provider. All of this is UNIT-tested. |
| 7 | No hidden APIs, shell injection or bypasses | Enforced by `ShizukuSafetyTest`, which scans the `shizuku/` and `action/` sources for `newProcess`, `ShizukuBinderWrapper`, `IInputManager`, `injectInputEvent`, `"input `, `Runtime.getRuntime`, `ProcessBuilder`, settings writes and permission grants. |
| 8 | Uber/Ola: detection, fast alerts, manual acceptance, confirmation verification | Detection is unchanged (existing adapters). New: driver-accept confirmation, a "tap ignored" fast alert, and actor attribution (§3). UNIT-tested; **not yet verified on the device**. |
| 9 | Rapido auto-accept only through a platform-authorized workflow | **No platform-authorized workflow exists** (§4). Not validated live in this session. |
| 10 | Ride data local only | No network code was added. `data_privacy_guard_test` passes. |
| 11 | Automated + supervised real-device detection tests | Automated: all green (§6). Real device: read-only checks only. The supervised detection run needs the new build installed; see §7. |
| 12 | Report working / unsupported / unverified | §2 and §7. |

## 2. Capability matrix: moto g57 power, Android 17 (API 37)

| Capability | Status | Evidence | Label |
|---|---|---|---|
| Accessibility service bound | Enabled | `settings get secure enabled_accessibility_services` lists ShyBlack | REAL DEVICE (read-only) |
| Accessibility gesture / node click: dispatch | **SUPPORTED** | `canPerformGestures` declared; service enabled | REAL DEVICE + UNIT |
| …Rapido honours it | Confirmed on earlier builds | `reports/PLATFORM_AWARE_FIXES/logs/rapido_accept_225624_shyblack.txt`: `outcome=CONFIRMED` (2026-12-11) | REAL DEVICE (historical; not re-run) |
| …Uber honours it | **No.** 17/17 taps ignored | N4 / UC1 history | REAL DEVICE (historical) |
| …Ola honours it | **No.** All 5 methods ignored | 2026-12-15 | REAL DEVICE (historical) |
| Shizuku connection (official API) | **Implemented; NOT_INSTALLED on this phone** | Shizuku is absent from `pm list packages` | UNIT + REAL DEVICE (read-only) |
| Shizuku on Android 17 | **NOT_VERIFIED** | The official 13.6.0 release documents up to Android 16 QPR1. GitHub issues #2383 and #2700 report it broken on 17. Only forks (thedjchi, RazGame) claim fixes | DOCS / COMMUNITY |
| Shizuku as an input provider | **UNSUPPORTED (prohibited)** | Its only tap routes are hidden `IInputManager.injectInputEvent` or shell `input tap` | UNIT (selector + safety scan) |
| Privileged input (`INJECT_EVENTS`) | **NOT_AUTHORIZED** | Signature permission, not declared; APK signed with the QA key, not the platform key | BUILD + UNIT |
| Driver-accept confirmation | Implemented | `ManualAcceptancePolicyTest` (15) | UNIT; **REAL DEVICE NOT VERIFIED** |
| "Tap ignored" fast alert | Implemented | Code + build | BUILD; **REAL DEVICE NOT VERIFIED** |

## 3. Uber/Ola: what changed

### 3.1 Driver-accept confirmation (new lifecycle state `driverAcceptedConfirmed`)
Before this change, a driver's own acceptance could never be recorded. Verification ran only after ShyBlack's input, and `acceptedConfirmed` requires `actionExecuted` or `acceptanceUnverified`.

- **When a watch starts.**
  - Every eligible, persisted offer that ShyBlack does not tap right now: manual, auto-accept off, blocked, simulated, or Ola waiting for its button.
  - Every ShyBlack tap whose verdict is `PLATFORM_IGNORED` (card still on screen).
- **How it reads.**
  - A 600 ms poll of the offer platform's own windows, off the main thread, through the existing `readPlatformTexts`.
  - OCR of the platform window at most every 2 s, only when accessibility text proves nothing. Uber needs this.
  - The watch's OCR never runs while detection OCR is in flight or took a screenshot within the last 1 s (`DETECTION_OCR_QUIET_MS`), so it cannot delay the next offer's read.
  - The watch lasts 30 s, with one watch per platform; a newer offer supersedes the older watch.
  - The watch pauses while a post-tap `VerificationSessions` check owns the platform screen. When ShyBlack itself taps the record, the watch hands over to that check.
- **Fail-closed rules.**
  - Confirmation counts only from the offer's own window or a window first seen after the watch started (`ConfirmationWindowPolicy`).
  - An in-trip screen already present at the start (`baselineConfirmed`) means the watch never confirms.
  - The first frame alone never confirms.
  - A failure phrase ends the watch as `offer_lost`; timeout ends it as `no_acceptance_observed`. Neither changes the stored state.
- **Lifecycle.**
  - `driverAcceptedConfirmed` (rank 80, terminal) may follow `driverActionRequired`, `actionBlocked`, `actionSimulated`, `actionExecuted` or `acceptanceUnverified`.
  - **Intentional contract change:** `actionBlocked` and `actionSimulated` were "never left". They are now terminal for ShyBlack's own action only, and their single exit is this driver state.
  - `acceptedConfirmed` still requires ShyBlack's delivered action.
  - The change is mirrored in Dart and in `test/fixtures/lifecycle_transitions.json` (11 states, 121 transitions checked in both languages), and amended in `reports/PHASE_0_3_REMEDIATION/STATE_MODEL.md`.
- **History.**
  - `acceptance_method = driver-verified`; an `action_attempts` row with `provider = driver`.
  - The outcome reads "You accepted (app confirmed)" and counts as Accepted on the dashboard. It is never shown as a ShyBlack tap.
  - **Exception:** a confirmation that follows an *ignored ShyBlack tap* may be ShyBlack's own slowly processed tap. Its evidence reads `actor=ambiguous_after_ignored_tap`, and History shows the neutral "Accepted (app confirmed)" with "ShyBlack's tap or yours". The row's action column shows "Auto accepted" only when a ShyBlack tap was recorded.

### 3.2 Actor attribution
Uber and Ola ignore accessibility input, so a confirmation inside the verification window after a ShyBlack tap may really be the driver's own finger. It is still stored as `acceptedConfirmed`, but:
- the evidence carries `actor=ambiguous_platform_ignores_a11y_input`;
- History says "Accepted — confirmed by the app (ShyBlack's tap or yours…)".

Rapido is unaffected.

### 3.3 Fast alert when a tap is ignored
OLA-5 deliberately keeps the first Ola alert quiet, so it does not pop over the card before the tap. Once verification shows the card is still on screen (`PLATFORM_IGNORED`), ShyBlack now posts a separate **high-importance** alert, "*Ola did not take ShyBlack's tap — Accept the offer yourself now*". It opens the ride app and respects the notification setting and monitoring state.

**Not changed:** Uber and Ola stay automatic, as the owner decided on 2026-12-13 and 2026-12-15. Everything above works whether the platform is automatic or manual.

## 4. Rapido and "platform-authorized workflow"
Rapido publishes no acceptance API, and no platform has authorized automated acceptance. The only authorization in the code is the **owner's own decision** (`ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = true`, 2026-12-13). Around it are the existing safety layers:
- the confirmed Settings dialog;
- forced OFF after every update or reboot (M6);
- `DispatchAuthorizationPolicy` re-validation;
- fail-closed fare and pickup checks.

Nothing in this change alters the Rapido decision or dispatch path. Validating a live Rapido acceptance is a real platform action. CLAUDE.md rule 7 requires explicit per-session authorization, which this spec does not give, so it was **not performed**.

## 5. Privacy (permanent rule)
No file in the network allow-list changed, and no new network call exists. Shizuku IPC is local binder IPC on the device. All new history (state events, `action_attempts`, provider diagnostics) goes to local SQLite and SharedPreferences. `test/data_privacy_guard_test.dart`: PASS.

## 6. Tests (UNIT)
| Suite | Result |
|---|---|
| `flutter analyze` | No issues found (final run) |
| `flutter test` | **477 passed, 0 failed**. The pre-change baseline was not measured in this session. The mid-change run (455) already included the new test file; +21 comes from the 11-state lifecycle table |
| `:app:testDebugUnitTest` | **762 tests, 0 failures, 0 errors, 0 skipped, 73 suites**. New: `ManualAcceptancePolicyTest` 15, `ShizukuStatusPolicyTest` 13, `ShizukuSafetyTest` 2 |

Intentionally updated tests. These change contracts on purpose; no test was skipped or deleted:
- `ContractFixtureTest`: 100 → 121 transitions, plus 2 spot checks.
- `lifecycle_contract_test.dart`: blocked and simulated may exit only to `driverAcceptedConfirmed`.
- `offer_outcome_test.dart`: "confirmed" wording is allowed only for `isPlatformVerified` outcomes, which are now exactly `acceptedConfirmed` and `driverAcceptedConfirmed`.

The first runs failed exactly these 3 checks (Kotlin 1 of 761, Dart 2 of 455). They were then updated together with the fixture.

## 6b. Release build (BUILD)
| Item | Value |
|---|---|
| APK | `build/app/outputs/flutter-apk/app-release.apk`, 1.0.43 (45), 88.3 MB |
| SHA-256 | `136467b3509bfc9396287523006bc15b410b02424e021375062967e83f7427b8` |
| Signer | `apksigner verify` OK. v2 cert `CN=SIVA, OU=SHYBLACK…`, SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` (QA key, same as the phone) |
| Merged manifest | `rikka.shizuku.ShizukuProvider` (authority `…shizuku`, guarded by INTERACT_ACROSS_USERS_FULL), `uses-permission moe.shizuku.manager.permission.API_V23` (merged from the AAR; visible to anyone who installs the APK), meta-data `moe.shizuku.client.V3_SUPPORT`, `<queries>` entry `moe.shizuku.privileged.api`. **No `INJECT_EVENTS`** |
| R8 | `rikka.shizuku.Shizuku` is kept (renamed). Descriptors `moe.shizuku.server.IShizukuService` and `IShizukuApplication` are present. `IShizukuApplication$Stub` was class-merged (`R8$$REMOVED`). That should still work, but whether the permission-result callback reaches the app in a release build is **NOT VERIFIED**: there is no Shizuku on the phone. If it fails, add `-keep class moe.shizuku.server.** { *; }` |

## 7. Working / unsupported / unverified
- **Working (UNIT/BUILD):**
  - Shizuku lifecycle code and status UI;
  - provider matrix;
  - driver-accept watch;
  - actor attribution;
  - tap-ignored alert;
  - local history of driver acceptances.
- **Unsupported (by design):**
  - Shizuku input;
  - privileged input;
  - any fallback from accessibility to them.
- **Not verified:**
  - Shizuku on Android 17 (not installed; the official build is reported broken);
  - driver-accept confirmation and the tap-ignored alert on real Uber, Ola and Rapido screens, in particular whether Uber/Ola in-trip screens match the confirmation phrases and whether `baselineConfirmed` fires falsely on offer cards;
  - live Rapido acceptance.
- **Supervised real-device detection run:** pending. It needs 1.0.43+45 installed over 1.0.42+44, which forces auto-accept OFF (M6) on the owner's live phone. Then, with read-only logcat (`ShyBlackTiming`, tags `manual-accept-watch-*`, `tap-ignored-alert`, `accept-verdict … actor=`), watch genuine offers while the owner accepts one by hand. No uiautomator dumps: they unbind the service.

## 8. Files
Modified:
- `android/app/build.gradle.kts`
- `android/app/src/main/AndroidManifest.xml`
- `MainActivity.kt`
- `accessibility/AcceptanceLifecycle.kt`
- `accessibility/ShyBlackAccessibilityService.kt`
- `accessibility/VerificationSessions.kt`
- `action/ActionCapabilityProbe.kt`
- `action/RideAcceptanceVerifier.kt`
- `action/RideActionExecutor.kt`
- `service/NotificationHelper.kt`
- `ContractFixtureTest.kt`
- `lib/data/repositories/sqlite_ride_offer_repository.dart`
- `lib/domain/entities/offer_outcome.dart`
- `lib/domain/entities/ride_offer.dart`
- `lib/features/action_capabilities/action_capabilities.dart`
- `lib/features/action_capabilities/action_capabilities_page.dart`
- `lib/features/ride_history/ride_history_page.dart`
- `pubspec.yaml`
- `reports/PHASE_0_3_REMEDIATION/STATE_MODEL.md`
- `test/fixtures/lifecycle_transitions.json`
- `test/lifecycle_contract_test.dart`
- `test/offer_outcome_test.dart`

New:
- `accessibility/ManualAcceptancePolicy.kt`
- `shizuku/ShizukuStatusPolicy.kt`
- `shizuku/ShizukuConnectionManager.kt`
- tests `ManualAcceptancePolicyTest.kt` and `shizuku/ShizukuStatusPolicyTest.kt` (includes `ShizukuSafetyTest`)
- `test/driver_accept_and_shizuku_test.dart`
- this report

## Sources
- RikkaApps Shizuku issues [#2383](https://github.com/rikkaapps/shizuku/issues/2383), [#2700](https://github.com/RikkaApps/Shizuku/issues/2700), [#1988](https://github.com/RikkaApps/Shizuku/issues/1988)
- [XDA: official Shizuku broken on Android 17](https://xdaforums.com/t/the-official-shizuku-app-by-rikkaapps-is-currently-broken-on-android-17.4802680/)
- [Maven Central dev.rikka.shizuku:api](https://central.sonatype.com/artifact/dev.rikka.shizuku/api)
- [Android 17 behaviour changes](https://developer.android.com/about/versions/17/behavior-changes-17), [Android 17 features summary](https://developer.android.com/about/versions/17/summary)
