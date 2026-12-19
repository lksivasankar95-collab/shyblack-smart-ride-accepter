# Multi-platform acceptance engine: reference APK study and implementation (2026-12-19)

Labels: **UNIT** (JVM/Dart tests), **REAL DEVICE** (read-only `adb` on the test phone). No live ride action was performed in this work, and no offer was accepted. There is no **EMULATOR** result.

---

## 1. Reference APK forensic report

### 1.1 Metadata

Source: `auto ride acceter v7.1.apk`, read-only with `aapt2`, `apkanalyzer` and a DEX string scan. It was never installed or executed, and no code bodies were decompiled or ported.

| Field | Value |
|---|---|
| SHA-256 | `9abd0e07de9c3ff37f58a6440f328db8efcd01887dd584dfaefae07d6d4cc180` |
| Package | `com.devtools.screenguard`, labelled **"Screen Guard"** (not a ride-app name) |
| Version | versionName 3.1, versionCode 4 (the file name says "v7.1") |
| SDK | minSdk 24, targetSdk 35, compileSdk 35 |
| DEX | 15 files; 801 classes under `com.devtools.screenguard` |
| OCR | ML Kit text recognition (bundled `mlkit-google-ocr-models`) |
| Backend | Firebase Auth, Firestore and FCM; login, signup and renewal activities (subscription) |

### 1.2 Permissions of note

- `INJECT_EVENTS` and `WRITE_SECURE_SETTINGS`: signature/privileged. A normal install never grants them; they become usable only through shell/ADB.
- `moe.shizuku.manager.permission.API_V23`, plus an exported `rikka.shizuku.ShizukuProvider`.
- `PACKAGE_USAGE_STATS`, `SYSTEM_ALERT_WINDOW`, `BIND_NOTIFICATION_LISTENER_SERVICE` and `FOREGROUND_SERVICE_SPECIAL_USE`.

### 1.3 Components

| Component | Kind | Notes |
|---|---|---|
| `RideAcceptorService` | AccessibilityService | Detection and taps |
| `RideNotificationService` | NotificationListener | — |
| `PersistentService` | FGS specialUse | "Ride auto-accept foreground keeper…" |
| `StatusOverlayService` | service | Overlay |
| `BootReceiver` | exported receiver | Boot, quickboot, package replaced |
| `diagnostics.RideDiagnosticReceiver` | **exported, no permission** | Actions `ACTION_SCAN_NOW`, `ACTION_TEST_PARSE`, **`ACTION_TEST_TAP`**, `ACTION_DUMP_DIAGNOSTICS`. Any app on the phone can trigger a test tap. |
| `rikka.shizuku.ShizukuProvider` | exported provider | Shizuku binder handshake |

### 1.4 Class inventory (acceptance-related)

- **Adapters:** `platform.RidePlatformAdapter`, `PlatformRegistry` and `MultilingualKeywords`, plus `adapters.{Rapido, Uber, Ola, Porter, NammaYatri, Jugnoo, RedTaxi, BharatTaxi, GenericRide}Adapter`.
- **OCR path:** `ocr.RideOcrEngine`, `VisualRideScanner`, `VisualRideParser` and `VisualRideAcceptor` (`acceptRide`, `evaluate(ParsedVisualRide, FilterConfig)`).
- **Dispatch:** `dispatch.ActionDispatcher` (`dispatchAccept`, `dispatchTapGesture`, `dispatchSwipeGesture`).
- **Detection evasion:** `engine.AntiDetection` (`acceptDelayMs`, `swipeAcceptPath`, `isSwipeAccept`).
- **Privileged:**
  - `privileged.ShizukuInputService` (`initInputManager`, `injectTap`, `injectSwipe`, `injectTapFastShell`);
  - `PrivilegedService` (`executeShellCommand`, `grantPermission`, `enableAccessibilityService`, `putSecureSetting`, `forceStopApp`, `clearAppData`, `injectKeyEvent`, `captureScreen`);
  - `ServiceStarter` (`main`, `startSocketServer`, `handleClient`, `dispatchMethod`);
  - `AdbClient` (self-ADB);
  - `managers.PrivilegedManager` (`tap`, `swipe`, `needsAdbTap(platform)`, `runShellCommand`);
  - `SystemAnimationManager`.

### 1.5 How acceptance is done (from names and DEX strings: **referenced in DEX, not runtime-traced**)

1. **Accessibility gestures:** `ActionDispatcher.dispatchTapGesture` and `dispatchSwipeGesture`.
2. **Hidden-API injection through Shizuku.** These strings are present:
   - `android.hardware.input.IInputManager$Stub`, `injectInputEvent`;
   - "Shizuku IInputManager service initialized successfully!";
   - "IInputManager injectInputEvent failed, falling back to fast shell".
3. **Shell injection:** the strings `input tap`, `input swipe`, `input keyevent` and `monkey -p`.
4. **A shell-uid daemon.** The bundled `assets/start_service.sh` runs `app_process … com.devtools.screenguard.privileged.ServiceStarter` as UID 2000 ("similar to Shizuku"), and the daemon listens on **TCP port 55778**. Its `dispatchMethod` maps requests to `executeShellCommand` and related calls.
   - No authentication is visible in the names or strings; it is NOT VERIFIED whether any exists.
5. **Per-platform routing:** `PrivilegedManager.needsAdbTap(platform)` routes chosen platforms to the injected tap.
6. **Detection evasion:** `AntiDetection` adds acceptance delays and swipe paths.
7. **Animations:** `settings put global animator_duration_scale 0` is set through secure settings.

The spec asks two questions. Is Shizuku actually called at runtime? Is privileged input genuinely implemented? The answer to both is **NOT VERIFIED.** The init, inject and fallback strings show that the code paths exist. Proving a runtime call would need the app installed and running, and that was not done.

### 1.6 Package IDs in the reference are guesses

Each platform carries several candidates:
- **Porter:** `com.porter.partner`, `com.theporter.partner`, `com.theporter.in.partner`;
- **Bharat Taxi:** `com.bharattaxi.driver`, `com.bharattaxi.partner`, `org.bharat.taxi`, …;
- **Jugnoo:** `com.jugnoo.driver`, `in.jugnoo.driver`, `product.clicklabs.jugnoodriver`;
- **RedTaxi:** `com.redtaxi.driver`, `com.redtaxi.partner`.

None of the three Porter IDs matches the real Porter Partner package on the test phone, `com.theporter.android.driverapp`.

### 1.7 Conclusion

The reference's "Shizuku" and "privileged" methods are hidden-API (`IInputManager.injectInputEvent`) and shell-uid input injection. This is the mechanism the task spec prohibits ("no unauthorized INJECT_EVENTS access, hidden APIs, security bypass"). It exists to make a tap look like a real finger to apps that ignore accessibility input. **It is not reproduced.**

The following are not ported either:
- AntiDetection;
- the exported TEST_TAP receiver;
- the TCP shell daemon;
- the animation-scale change.

---

## 2. Gap analysis: ShyBlack against the spec

ShyBlack already had most of the requested architecture. Each spec item maps onto existing code:

| Spec item | ShyBlack before this work | Change |
|---|---|---|
| Adapter interface (`detectOffer`, `extractFare`, …) | `OfferAdapter` (detectOffer, parseFare, parsePickup, acceptLabel, findAcceptNode, confirmAccepted). Rapido, Uber and Ola were real; Porter, Namma Yatri and inDrive were capture-only (2026-12-16/17). | Added `PlatformSupportRegistry` with honest per-platform status. |
| Central pipeline | Service: window scan → `OfferAdapters` → `OfferEvaluator` → `OfferDedupePolicy` → `AutoAcceptPolicy` → `DispatchAuthorizationPolicy` → gesture → `VerificationSessions` / `AcceptanceConfirmationPolicy` → pending queue → SQLite. Timing per stage is in `OfferStageTimeline`. | Unchanged. |
| Status enum | `AcceptanceLifecycle` (forward-only; CONFIRMED only after EXECUTED/UNVERIFIED) | Added `RideOfferStatus` as a view of the lifecycle, not a second state machine. |
| Single-action lock | `ActionSingleFlightGuard` (durable claims) | Unchanged. |
| Three action providers + selection | Accessibility only | Added the `action/` package (below). |
| Verification engine | `AcceptanceConfirmationPolicy.classify` + `VerificationSessions` | Added `RideAcceptanceVerifier` (pure, unit-tested). |
| Per-platform settings | Native `PlatformRule` (minimum fare / pickup per platform, 2026-12-17); defaults ₹50 / 2.0 km; auto-accept OFF by default | Unchanged. |
| Capability diagnostics screen | None | Added Settings → **Action providers**. |
| History tables | `offers`, `settings` | v9: `acceptance_events`, `action_attempts`, `action_provider_diagnostics`. |
| Restart safety | Lifecycle already forward-only; only native evidence writes `acceptedConfirmed` | Kept as is; reopen test added (§6). |

Table names: the spec's `ride_offers` is the existing `offers` table and `app_settings` is the existing `settings` table. They were not renamed, because a rename would mean migrating live user data for no gain. `platform_settings` was not added to SQLite either: per-platform rules already live in the native store, which is the decision path's single source of truth, and a second copy could disagree with it.

---

## 3. Architecture (after)

```
AccessibilityEvent / 800 ms tick
  → WindowPackageRegistry / RidePlatform.fromPackage        (platform identity)
  → OfferAdapters.forPlatform(p)                            (capture-only? → dump & stop)
  → detectOffer → parseFare / parsePickup (text or ML Kit OCR)
  → OfferEvaluator (min fare, max pickup, fail-closed)  → OfferDedupePolicy
  → AutoAcceptPolicy / PlatformInteractionPolicy
  → isDispatchAuthorized:
        actionProviderAllows(platform)   ← NEW: ActionProviderSelector (can only block)
        && DispatchAuthorizationPolicy   (monitoring, UPI/secure app, entitlement, gate)
  → ActionSingleFlightGuard claim → settle re-check → dispatchGesture (Accessibility)
  → VerificationSessions + AcceptanceConfirmationPolicy (platform windows only)
  → AcceptanceLifecycle → pending_state_events → Flutter applyNativeState
        → offers + acceptance_events + action_attempts (NEW, v9)
  → notification

ActionProviderSelector
  AUTOMATIC        → first SUPPORTED in [ACCESSIBILITY]      (default: unchanged behaviour)
  ACCESSIBILITY    → accessibility if SUPPORTED, else none
  SHIZUKU          → none (UNSUPPORTED / NOT_INSTALLED)      — never falls back
  PRIVILEGED_INPUT → none (NOT_AUTHORIZED / UNSUPPORTED)     — never falls back
  MANUAL_ONLY      → none
```

### Platform status

| Platform | Package (REAL DEVICE `pm list`, 2026-12-19) | Level |
|---|---|---|
| Rapido | `com.rapido.rider` | DETECTION_AND_ACTION |
| Uber | `com.ubercab.driver` | DETECTION_AND_ACTION; Uber ignores accessibility taps (N4, 17/17) |
| Ola | `com.olacabs.oladriver` | DETECTION_AND_ACTION; Ola ignored a11y taps (2026-12-15) |
| Porter | `com.theporter.android.driverapp` | CAPTURE_ONLY |
| Namma Yatri | `in.juspay.nammayatripartner` | CAPTURE_ONLY |
| Jugnoo | not installed | **NOT VERIFIED**: no package, nothing runs |
| RedTaxi | not installed | **NOT VERIFIED** |
| Bharat Taxi | not installed | **NOT VERIFIED** |
| inDrive (existing) | `sinet.startup.inDriver` | CAPTURE_ONLY (bid model) |

No parsers were written for Porter, Namma Yatri, Jugnoo, RedTaxi or Bharat Taxi. They are written only from real device captures, never from guesses or from the reference APK. The spec's requirement that "every platform has independently validated parsing rules" is therefore **not met** for those five.

---

## 4. Action providers (UNIT)

All of these are in `android/.../action/RideActionExecutor.kt`:

- **`AccessibilityGestureExecutor`**
  - Capability: SUPPORTED when the service is connected, `canPerformGestures` is declared and API ≥ 24.
  - Before any dispatch, it checks the offer key, that the coordinates are on screen, and the deadline (`ActionRequestValidator`).
  - A failed `dispatchGesture` returns FAILED. A successful one returns DISPATCHED, which is never treated as acceptance.
  - In production the real gesture is still the service's existing path. The executor holds the capability logic and the selector contract.
- **Decision-time gate:** `ActionProviderSelector.permitsAutomaticDecision`. Only AUTOMATIC and ACCESSIBILITY allow an AUTO decision. With Manual only (or a Shizuku or privileged choice), the offer is decided MANUAL up front, giving `ELIGIBLE_MANUAL` plus the driver highlight. The production switch itself is not changed.
- **`ShizukuInputExecutor`**
  - NOT_INSTALLED when `moe.shizuku.privileged.api` is absent, which is the case on the test phone.
  - UNSUPPORTED (`input_requires_hidden_api_or_shell_injection_prohibited`) when it is installed.
  - It never binds and never injects, and the Shizuku library is not linked. Shizuku stays optional and never required.
- **`PrivilegedInputExecutor`**
  - NOT_AUTHORIZED without `INJECT_EVENTS`. ShyBlack does not declare it, and it is granted only to platform-signed apps.
  - UNSUPPORTED even if granted, because no reviewed privileged path exists.
- **`ActionCapabilityProbe`:** reads package presence and permission grants only.
- **Selector wiring:** `ShyBlackAccessibilityService.actionProviderAllows` runs first inside `isDispatchAuthorized`, at all four dispatch re-checks. It records the last selection (written only when it changes), which the diagnostics screen shows, and logs `ShyBlackProvider provider-block …` when it blocks. It is the second guard behind the decision-time gate.

## 5. Verification engine (UNIT)

`RideAcceptanceVerifier.verify(Observation)` returns one of these verdicts:

| Verdict | Lifecycle | When |
|---|---|---|
| CONFIRMED | ACCEPTED_CONFIRMED | An input was dispatched **and** the offer's platform windows show confirmation text |
| EXPIRED | ACCEPTANCE_FAILED | A platform failure phrase (expired / taken) |
| PENDING | — | Inside the 4 s window |
| PLATFORM_IGNORED | ACCEPTANCE_UNVERIFIED | Offer still visible after the window |
| UNKNOWN | ACCEPTANCE_UNVERIFIED | No evidence, or the screen changed without confirmation, or no input was dispatched |

Only CONFIRMED maps to ACCEPTED_CONFIRMED (tested over every verdict). `AcceptanceLifecycle.canTransition` allows ACCEPTED_CONFIRMED only from ACTION_EXECUTED or ACCEPTANCE_UNVERIFIED (tested over every state).

**Limitation:** the live service still maps outcomes through `AcceptancePipeline.verificationState`. The lifecycle results are identical; the new verifier adds the finer EXPIRED / PLATFORM_IGNORED reasons, but it is not yet called by the service.

## 6. Database v9 (UNIT)

- **Additive only:** three `CREATE TABLE IF NOT EXISTS` statements plus indexes. No existing row or column changes.
- `applyNativeState` appends to `acceptance_events` on every applied transition. It also appends to `action_attempts` for attempted, executed and blocked states (provider `accessibility`, or `none` for blocked). An ignored backward transition writes nothing.
- `action_provider_diagnostics` gets one row per provider each time the Action providers screen loads.
- **Restart safety without rewriting history.** Opening the database changes no row. A row left at a pending state stays as it was, so native outcomes that queued while the UI was closed can still apply. Only native verification evidence can write `acceptedConfirmed`, and only from executed or unverified.
  - An earlier draft of this work marked stale pending rows `acceptanceUnverified` on open. It was removed before release because it would have rewritten past History, overwritten stored failure reasons and refused queued native outcomes.
  - The test `reopening never rewrites pending rows and never yields accepted` covers this.

## 7. Security audit

| Item | ShyBlack 1.0.40 release |
|---|---|
| Debuggable | No `android:debuggable` in the release manifest (aapt2) |
| `allowBackup` | false |
| INJECT_EVENTS / WRITE_SECURE_SETTINGS | 0 occurrences in the release manifest |
| Exported components | Launcher activity, boot/update receiver, accessibility service (bound by `BIND_ACCESSIBILITY_SERVICE`). No exported test-tap receiver; ADB/intent operator controls work only in debuggable builds (`OperatorControlPolicy`). |
| Shizuku | Only a `<queries>` entry for `moe.shizuku.privileged.api` (package visibility for the probe). No provider, no binder, no library. |
| New logging | `ShyBlackProvider` logs the platform and a fixed reason only, with no screen text |
| Safety invariants | Unchanged. Auto-accept is OFF by default, and the confirmed-dialog enable, test-mode real-action block, dispatch re-authorization, fail-closed fare/pickup and UPI protection all still apply. The provider selector can only remove authorization. |

The reference APK's issues, all of which ShyBlack avoids:
- an exported, permission-less TEST_TAP receiver;
- a shell-uid TCP daemon whose authentication is unknown;
- an exported Shizuku provider;
- hidden-API input injection;
- anti-detection delays.

## 8. Performance

- **No new device measurements** were taken; latency was not re-measured.
- **Decision and dispatch cost added:** at most one in-memory SharedPreferences read per decision and per dispatch re-check (up to four per offer), plus one `capability()` call.
  - The last selection is persisted only when it changes; in steady AUTOMATIC mode no disk write is added.
  - The PackageManager probe runs only if the driver explicitly chose Shizuku or privileged input. That choice is disabled in the UI unless SUPPORTED, so in practice it does not run.
- **Database open:** no added work.

## 9. Test results

| Suite | Result |
|---|---|
| `flutter analyze` | No issues found |
| Flutter tests (UNIT/widget) | **435 / 435 passed** |
| Kotlin JVM tests `:app:testDebugUnitTest` (UNIT) | **728 / 728 passed**, 70 suites, 0 failures, 0 errors, 0 skipped |
| New Kotlin `ActionProviderTest` | 33 tests |
| New Dart `multi_platform_engine_test.dart` | 8 tests |
| Release build | Succeeded (see §10) |
| Android instrumented / integration tests | **Not run** (none exist in the repo) |
| Live device validation | **Not done.** Only the read-only `pm list packages`. The APK was not installed. |

Spec cases covered:
- **Kotlin:** provider unavailable, Shizuku not installed / installed-but-unsupported, privileged unsupported, gesture failure, expired offer and timeout, off-screen target, no silent fallback, manual-only, platform ignored input, confirmation, unknown, screen changed, the manual-only decision gate, confirmation only from executed/unverified, not-verified platforms never match the reference's guessed packages.
- **Dart:** v8→v9 migration with rows kept, event/attempt history, ignored transitions write no history, reopening keeps pending rows and never yields accepted, a queued native outcome still applies after reopen, a diagnostics screen with injection providers disabled, diagnostics persisted.
- **Already covered by existing suites:** fare/pickup/duplicate/eligibility per platform.

Intentional test edits: `test/outcome_persistence_test.dart` and `test/notification_status_test.dart` asserted schema **8**; they now assert **9**. Nothing else changed in those tests.

## 10. Release

- `build/app/outputs/flutter-apk/app-release.apk`, **1.0.40+42**.
- SHA-256: see `RELEASE_SHA256.txt` in this folder.
- Signed with the QA key (certificate SHA-256 `9a964a13…515239`, the same key as the installed app), so `adb install -r` keeps data.

## 11. Files changed

New:
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/action/RideActionExecutor.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/action/RideAcceptanceVerifier.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/action/ActionCapabilityProbe.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/platform/PlatformSupportRegistry.kt`
- `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/action/ActionProviderTest.kt`
- `lib/features/action_capabilities/action_capabilities.dart`
- `lib/features/action_capabilities/action_capabilities_page.dart`
- `test/multi_platform_engine_test.dart`
- `reports/MULTI_PLATFORM_ENGINE/REPORT.md`, `RELEASE_SHA256.txt`

Modified:
- `android/app/src/main/AndroidManifest.xml`: `<queries>` Shizuku package.
- `.../accessibility/ShyBlackAccessibilityService.kt`: decision-time `productionOn` gate, `actionProviderAllows` and the `ShyBlackProvider` tag.
- `.../database/DetectionStore.kt`: provider preference and last selection (write-on-change).
- `.../MainActivity.kt`: `getActionCapabilities` and `setActionProviderPreference`.
- `lib/core/database/app_database.dart`: v9 history tables.
- `lib/data/repositories/sqlite_ride_offer_repository.dart`: history inserts.
- `lib/features/settings/settings_page.dart`: Action providers tile.
- `pubspec.yaml`: 1.0.40+42.
- `test/outcome_persistence_test.dart`, `test/notification_status_test.dart`: schema version 9.

## 12. Known limitations

1. Uber and Ola still ignore accessibility taps. The reference APK gets past that only with injection, and that is not reproduced. Expect no change in Uber/Ola acceptance from this release.
2. Porter, Namma Yatri and inDrive are capture-only. Jugnoo, RedTaxi and Bharat Taxi are NOT VERIFIED, with no package.
3. `RideAcceptanceVerifier` is unit-tested but not yet wired into the service's verification callback (§5).
4. Reference APK claims are from DEX names and strings, not runtime traces.
5. There is no real-device validation of this release, and no live acceptance.

## 13. Installation and validation

1. Ask first. The phone is the owner's live driving phone.
2. When the owner approves: `adb install -r build/app/outputs/flutter-apk/app-release.apk` (same key, data kept).
3. Settings → Action providers. Expected on the test phone:
   - Accessibility SUPPORTED, if the service is on;
   - Shizuku NOT_INSTALLED;
   - Privileged input NOT_AUTHORIZED;
   - Active provider `accessibility`;
   - platform list as in §3.
4. Detection-only check: keep auto-accept OFF and confirm offers still appear in History.
5. Optional: choose Manual only with auto-accept ON, then confirm that eligible offers show as "driver action required" with the accept control highlighted, and that no tap happens.
6. Any real acceptance test needs explicit per-session owner authorization and supervision.
