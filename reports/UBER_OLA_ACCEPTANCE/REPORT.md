# Uber & Ola acceptance engine completion (2026-12-19, 1.0.41+43)

Labels: **UNIT**, **BUILD** (compiled, not run), **REAL DEVICE** (read-only `adb` only).

- No **EMULATOR** result: no API 37 image or emulator is installed on this PC.
- No ride offer was tapped or accepted, and the new build was not installed.
- Continues `reports/MULTI_PLATFORM_ENGINE/REPORT.md` (1.0.40+42).

## 1. Provider status

| Provider | Status on the test phone | Implemented? |
|---|---|---|
| Accessibility gesture | **SUPPORTED** | Yes. The only provider that can dispatch. |
| Shizuku | **NOT INSTALLED** (UNSUPPORTED if installed) | **Probe only. No input implementation.** |
| Privileged input | **NOT AUTHORIZED** | **Probe only. No input implementation.** |

### 1.1 Accessibility: REAL DEVICE evidence (read-only `dumpsys accessibility`)

The bound service is `ShyBlack Smart Ride Accepter`, `capabilities=161`. That is 1 (retrieve window content) + 32 (perform gestures) + 128 (take screenshot). It is enabled in `enabled_accessibility_services`.

### 1.2 Shizuku (Task 1)

- **Not installed on the phone.** `pm list packages | grep -c shizuku` returns 0.
- **Android 17 is not officially supported.**
  - The official releases page lists **v13.6.0** as Latest, with the note "Support Android16 QPR1". No release mentions Android 17 or API 37 (https://github.com/RikkaApps/Shizuku/releases, fetched 2026-12-19).
  - Issue #2383, "The app does not work properly on Android 17.", is open. Comments from Aug–Oct 2026 report an empty authorized-apps list (https://github.com/RikkaApps/Shizuku/issues/2383).
  - Only unofficial forks claim API 37 support.
- **There are no documented input operations.** Shizuku exposes system binder services with shell privileges. Any tap through it is either the hidden `IInputManager.injectInputEvent` or shell `input tap`. The task forbids both, and the reference APK used both (see the earlier report).
- **Decision.** The `dev.rikka.shizuku` library is not re-added. It was removed by the owner on 2026-12-16 (`reports/SHIZUKU_REMOVAL`). Re-adding it would re-export `ShizukuProvider`. Its connection and permission handling also can't be exercised on a phone without Shizuku, and there is no permitted operation to call once connected.
  - Detection stays: a PackageManager check for `moe.shizuku.privileged.api` reports NOT_INSTALLED, or UNSUPPORTED (`input_requires_hidden_api_or_shell_injection_prohibited`) when the app is present.
  - Execution always returns UNSUPPORTED.

### 1.3 Privileged input (Task 2)

REAL DEVICE (`dumpsys package permission android.permission.INJECT_EVENTS`):

```
Permission [android.permission.INJECT_EVENTS]  sourcePackage=android  prot=signature
```

**A legitimate deployment needs one of the following:**
1. **An app signed with the OEM platform key** (Motorola, for `mumba_gp`). That only happens in an OEM or system-image partnership. A device owner cannot grant it.
2. **A system/privileged app in the firmware image.** This needs a custom ROM or OEM build and is not available on a retail moto g57 power.
3. **An instrumentation `UiAutomation`.** It exists only while a test is running from ADB, it is a test-harness API, and it suppresses ShyBlack's own accessibility service.

**Not legitimate:** shell-uid daemons (the reference APK's port-55778 server), ADB `input`, and root.

**Result:** NOT AUTHORIZED. No privileged input is implemented, and the executor never reports success.

## 2. Uber and Ola (Task 3)

- **Parsing is independent per platform** and was already in place (UNIT):
  - **Uber:** `UberOrderDetectionEngine` (strict order text, fare selector, OCR rupee recovery, pickup tokens), plus `MatchButtonBounds` for the button.
  - **Ola:** `OlaOfferFramePolicy` and `OlaAcceptStrategy` (countdown-disabled button, the "0 km · 1 mins" pickup rule, the withdrawn-card rule).
  - **Shared by both:** fare and pickup limits in `OfferEvaluator` (fail closed), expiry and freshness in `DispatchFreshnessPolicy`, duplicates in `OfferDedupePolicy` and `ActionSingleFlightGuard`.
- **Interaction:** the accessibility gesture or node click only.
- **Uber change (behaviour change, deliberate).** Previously, once Uber had ignored 3 taps on the same app version (UC1), the next offers were decided AUTO and then **blocked at dispatch**: History said "action blocked" and the driver got no highlight.
  - Now that state, and the Manual only preference, is applied **at decision time**. The offer becomes `driverActionRequired`, the reason is `PLATFORM_MANUAL_ONLY`, and the real Match button is **highlighted for the driver** (`shouldHighlightForDriver`).
  - The dispatch-time block stays as the second guard.
- **Ola:** no change. The owner decided on 2026-12-15 that Ola stays automatic. On the real device Ola ignored accessibility taps and often withdraws the card ~2.6 s in, so a "tap it yourself" notice after verification would usually arrive too late. None is promised.

## 3. Live verification (Task 4)

`RideAcceptanceVerifier.finalVerdict` is now called by `ShyBlackAccessibilityService.finalizeOnWorker`. That is the single point every final result goes through: the standard check, the superseded check and the Ola chain.

| Rule | How it is ensured |
|---|---|
| ACTION_DISPATCHED ≠ ACCEPTED | A delivered tap is recorded `actionExecuted`. Only a CONFIRMED verdict (platform confirmation text in the offer's own platform windows) writes `acceptedConfirmed`. |
| Confirmation needs a dispatched input | Every caller of `finalizeOnWorker` follows a completed gesture, a node click that returned true, or an Ola chain with ≥ 1 step run. A cancelled gesture writes `acceptanceFailed` and never verifies. `inputDispatched=false` gives UNKNOWN (tested). |
| Timeouts → unknown | `final = true`: a final check is never PENDING. Still offering → PLATFORM_IGNORED; no evidence or screen changed → UNKNOWN. Both persist as `acceptanceUnverified` (status ACCEPTANCE_UNKNOWN). |
| Failures recorded | A platform failure phrase → EXPIRED → `acceptanceFailed`. A cancelled gesture or a click that returned false → `acceptanceFailed` (unchanged). |
| No blind retries / duplicate taps | AR1: the single-flight claim is released only on FAILED. STILL_OFFERING and UNVERIFIED keep it held, so the same offer is never tapped again. Verification retries re-read the screen and never tap (`VerificationRetryPolicy`). |
| Same lifecycle as before | Tested: for every Outcome × time × window count, `finalVerdict(...).lifecycle == AcceptancePipeline.verificationState(outcome)`. |

New log line (tag `ShyBlackTiming`): `accept-verdict offerId=… outcome=… verdict=… status=… evidence=… state=…`. The verdict is also stored in the state event's `evidence`, so it reaches `acceptance_events`.

## 4. Testing (Task 5)

| Suite | Result |
|---|---|
| `flutter analyze` | No issues |
| Flutter tests (UNIT/widget) | **435 / 435 passed** |
| Kotlin JVM `:app:testDebugUnitTest` (UNIT) | **732 / 732 passed**, 70 suites, 0 failures/errors/skipped. That is +4 new: final verdict never PENDING, same lifecycle mapping, ignored/expired/unknown, and no confirmation without input. |
| Android instrumented tests `src/androidTest/.../ActionCapabilityInstrumentedTest.kt` (6 tests) | **BUILD only** (`assembleDebugAndroidTest` succeeded). **Not run.** |
| Release build | See §6 |

The instrumented tests weren't run for these reasons:
- `connectedAndroidTest` installs a debug-signed build over the app under test. On the owner's live phone (QA-signed release) that fails or forces an uninstall, which wipes the data. Instrumentation also suppresses ShyBlack's accessibility service.
- An API 37 emulator image is available (`system-images;android-37.0;google_apis;x86_64`) but is not installed, and downloading it needs the owner's approval.

What each capability can be tested on:
- **Accessibility:** REAL DEVICE dumpsys (§1.1) and UNIT.
- **Shizuku:** REAL DEVICE "not installed" and UNIT.
- **Privileged input:** REAL DEVICE `prot=signature` and UNIT.
- **Uber/Ola driver apps:** these can't run on an emulator. No platform-authorized test workflow exists, so no Uber/Ola device test was run and none is claimed.

## 5. Acceptance confirmation evidence

**None new.** No real acceptance was attempted in this work.

Earlier REAL DEVICE history (in the earlier reports):
- **Uber:** 17/17 accessibility taps were ignored, plus 9 later taps with 0 confirmations.
- **Ola:** accessibility taps were ignored (2026-12-15).

Automatic acceptance on Uber and Ola is **not demonstrated** and is not claimed.

## 6. Security review (delta)

- **No new permissions.** The release manifest has 0 `debuggable`, `INJECT_EVENTS` or `WRITE_SECURE_SETTINGS` (aapt2).
- **No Shizuku library or provider.** The only reference is the `<queries>` package entry from 1.0.40.
- **androidTest dependencies are test-only** (`androidTestImplementation`) and are not in the release APK.
- **The new log line** has offer id, enums and fixed codes only, with no screen text.
- **The decision-time gate can only turn AUTO into MANUAL**, never the other way.

## 7. Files changed (since 1.0.40+42)

- `android/.../action/RideAcceptanceVerifier.kt`: `final` flag and `finalVerdict`.
- `android/.../accessibility/ShyBlackAccessibilityService.kt`: the verifier wired into `finalizeOnWorker`, the `accept-verdict` log, and the decision-time gate now includes the Uber ignored-taps state. The decision reason uses `PLATFORM_MANUAL_ONLY`.
- `android/app/build.gradle.kts`: `testInstrumentationRunner` and the androidTest dependencies.
- `android/app/src/androidTest/java/.../action/ActionCapabilityInstrumentedTest.kt`: new.
- `android/app/src/test/java/.../action/ActionProviderTest.kt`: +4 tests.
- `pubspec.yaml`: 1.0.41+43.
- `reports/UBER_OLA_ACCEPTANCE/REPORT.md`, `RELEASE_SHA256.txt`.

## 8. Release

- `build/app/outputs/flutter-apk/app-release.apk`, 1.0.41+43.
- SHA-256 is in `RELEASE_SHA256.txt`.
- Signed with the QA key.
- **Not installed.** The phone still runs 1.0.37+39.

## 9. Device validation plan (needs owner approval)

1. Install with `adb install -r` (same key, data kept), after checking the screen and call state. M6 forces auto-accept OFF after the update.
2. The owner opens Settings → Action providers and I take screenshots only. Expected: Accessibility SUPPORTED, Shizuku NOT_INSTALLED, Privileged NOT_AUTHORIZED.
3. Passive detection-only watch of Uber and Ola offers through logcat `ShyBlackTiming`/`ShyBlackDiag`, checking fare, pickup and button location. No taps.
4. Any acceptance test needs explicit per-session owner authorization, and real confirmation evidence (the platform's in-trip screen plus an `accept-verdict … verdict=CONFIRMED` line) before anyone claims it works.
