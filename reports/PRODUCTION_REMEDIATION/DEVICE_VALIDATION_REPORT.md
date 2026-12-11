# Phase 5: Device Validation Report

**Real-device verdict: BLOCKED.** No remediated build was installed or exercised on the phone.

## 1. Why real-device validation is blocked

1. **ADB lost the device.**
   - At 20:44 IST the phone (`ZN5224DQ2V`, moto_g57_power, Android 17) answered ADB; see `evidence/baseline/device.txt`.
   - During Phase 5, `adb devices` showed it for an instant with transport ids changing (3 → 9), and every subsequent command returned `device 'ZN5224DQ2V' not found`.
   - Six consecutive retries failed, and a later re-check listed no devices. The USB connection is unstable or disconnected.
2. **No upgrade path that preserves user data.**
   - The installed app is signed with the `CN=ShyBlack E2E` release certificate. The signing variables (`SHYBLACK_*`) are unset, so a remediated **release** APK with the same certificate cannot be produced.
   - A debug-signed APK cannot update the installed app: the signature mismatch causes `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.
   - Installing it would require uninstalling, which deletes the driver's data. That would violate "preserve existing user data", so it was **not** done.

No device result in this report is fabricated. Nothing below is labelled REAL DEVICE except the baseline observation in §3.

## 2. Simulated pipeline validation (SIMULATED / UNIT)

The acceptance pipeline was validated with pure policies and the mock dispatcher (`AcceptancePipeline`), not on a device:

| Check | Result | Evidence |
|---|---|---|
| Offer text → fare (accessibility, no misread recovery) | PASS | `MediumFixRegressionTest`, `FareExtractorTest`, `UberOrderDetectionEngineTest` |
| Offer text → fare (OCR, corroborated misread recovery) | PASS | `MediumFixRegressionTest`, `FareExtractorTest` (`spaced rupee glyph…`), `UberOrderDetectionEngineTest` (`recoversFareWhenRupeeGlyphIsMisread`, `recoversGluedRupeeGlyphUsingPerKmEstimate`) |
| Minimum fare and pickup limit decision | PASS | `AutoAcceptPolicyTest`, `OfferEvaluatorTest` |
| Missing pickup distance fails closed | PASS | `missing pickup distance blocks automatic acceptance` |
| Expired offer rejected | PASS | `expired offer never decides`, `OfferEvaluatorTest` |
| Duplicate while visible / legitimate repeat after gap | PASS | `MediumFixRegressionTest` M7, Dart `legitimate repeated offers` |
| Offer persisted before action and notification independent of action | PASS (policy) | `eligible notification is independent of the action outcome`; order verified by code review in `evaluateAndRecord` |
| Authorized decision → simulated, never executed | PASS | `authorized decision is simulated never executed in this build` |
| No target → blocked | PASS | `missing target is blocked not simulated` |
| Compliance gate blocks every mode | PASS | `shipped build never authorizes real actions in any mode`, `shipped build blocks every dispatch through the compliance gate` |
| Ambiguous or negative accept controls | PASS | `negative or cancel labels…`, `several distinct candidates are ambiguous` |
| Verification never confirms without strong evidence | PASS | `classification uses only the offer platform texts`, lifecycle tests |
| Durable state events, idempotent, forward-only | PASS | Dart `durable native state events`, `AcceptancePipelineTest` |
| Root-less window attribution | PASS | `DetectionSchedulingTest` H1 |
| OCR cadence, unchanged-screen gate, timeout | PASS | `DetectionSchedulingTest` H2 |

## 3. Real-device checklist

| Check | Status |
|---|---|
| ADB connectivity | **BLOCKED**: device disconnected during Phase 5 (was present at baseline, 20:44 IST) |
| Installed version | REAL DEVICE (baseline only): 1.0.0 (2), the pre-remediation build |
| Install / upgrade remediated build | **BLOCKED**: no device and no matching signing key |
| Permissions, accessibility enablement | REAL DEVICE (baseline only): accessibility service **disabled** |
| Foreground service, background, home screen, WhatsApp foreground | NOT VERIFIED |
| Screen off/on, reboot recovery | NOT VERIFIED |
| OCR workload per minute (H2 before/after) | NOT VERIFIED |
| DB persistence and notification on a genuine offer | NOT VERIFIED |
| Real acceptance | **Not attempted, by policy**: compliance gate |

## 4. To complete this phase

1. Reconnect the phone and confirm `adb devices` shows `ZN5224DQ2V` as `device`.
2. Either provide the four `SHYBLACK_*` signing variables for the existing `ShyBlack E2E` keystore (in-place upgrade, data kept), or explicitly authorize an uninstall/reinstall with a debug build (driver data on the phone is lost).
3. Enable the accessibility service on the phone (a manual user step), then run the checklist in `.claude/skills/real-device-testing/references/adb-commands.md`. Measure `ocr-start`/min with Uber idle before and after.
