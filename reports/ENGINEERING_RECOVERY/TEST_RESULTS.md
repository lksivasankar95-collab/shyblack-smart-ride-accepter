# Test Results

All commands were run on the Windows host on 2026-12-12. Logs are in `logs/`.

## 1. Automated suites (UNIT)

| Suite | Command | Before this recovery | After | Log |
|---|---|---|---|---|
| Flutter analyze | `flutter analyze` | clean (prior session) | **No issues found** | `logs/flutter_analyze.txt` |
| Flutter/Dart tests | `flutter test` | **283/283** (`logs/baseline_flutter_test.txt`, run before any Dart edit) | **286/286 pass** | `logs/flutter_test.txt` |
| Kotlin JVM tests | `gradlew :app:testDebugUnitTest` | **379/379** per prior session (`ALL_APP_BACKGROUND_IMPLEMENTATION/logs/gradle_test.txt`). This session's own baseline attempt is **invalid**: it compiled mid-edit (`logs/INVALID_baseline_gradle_test_compiled_mid_edit.txt`) | **393/393 pass**, 0 skipped | `logs/gradle_test.txt` |
| Debug APK | `flutter build apk --debug` | — | **Built**; SHA-256 `ed137d41937c26ae39d34c44e99af8b8b4197f644d23a0a34c6ed490bb29b1b3` | `logs/build_debug.txt`, `logs/apk_sha256.txt` |

The final Kotlin run and APK build ran sequentially, after all source edits and with nothing else running. An earlier overlapping run (`logs/gradle_test_run1.txt` and a clobbered first gate run) is superseded.

## 2. New tests (all PASS)

| Test | Layer | Covers |
|---|---|---|
| `DuplicateTapIncidentTest.fixed_nativeRapidoIdentityIsNonEmptyAndMatchesDartInputs` | Kotlin | D1 identity |
| `…fixed_twoFramesOfOneCardAreOneOfferDespiteDifferentText` | Kotlin | D1 dedupe (₹94 frames) |
| `…fixed_sameFareDifferentPickupStaysSeparate_deviceEvidence0946` | Kotlin | pickup rule, device numbers |
| `…fixed_uberIdentityUnchanged` | Kotlin | no Uber regression |
| `…fixed_actionKeyIgnoresPickupAndLabelReadDifferences` | Kotlin | single-flight key; A/B 1.37 s apart → 1 grant |
| `…fixed_claimCodecRoundTripsAndSkipsCorruptLines` | Kotlin | claim persistence format |
| `…fixed_claimsPersistThroughCodecAcrossRecreation` | Kotlin | claim survives process recreation |
| `WindowInspectionPolicyTest` × 5 (`floatingBubbles…`, `everyRejectionHasItsOwnReason`, `acceptedWindowsSayWhy`, `rootBoundsFix…`, `shouldInspectAgreesWithDecide`) | Kotlin | DR1, DR2 |
| `ActionLabelPolicyTest.nodeRepeatingItsLabelInTextAndDescriptionIsRecognised`, `nodeLabelStaysStrict` | Kotlin | U4 |
| `duplicate_tap_incident_test.dart`: `fixed: same fare, different pickup…`, `fixed: a refused duplicate action…`, `pickupCompatible mirrors native tolerance` | Dart (sqflite ffi) | DR5, counters |

Existing tests changed: `DuplicateTapIncidentTest` calls to `OfferActionKey.of` drop the pickup and label arguments (new key definition). Their assertions are unchanged. The `defect_*` tests are kept and still pass; they document the legacy mechanism.

**Experiment reverted:** an S3 change made the existing `ConfirmationWindowPolicyTest.oldScreenStillReportsFailure` fail (394 run, 1 failed). The change and its 3 new tests were removed, and the test file was restored to its committed state. That failing test was **not** modified or skipped.

## 3. Coverage gaps (stated)

- Service-level wiring (O1 persistence, guard call site, DR2 node bounds) has no JVM test: `ShyBlackAccessibilityService` needs Android. O1 and DR1 are checked on the device (`REAL_DEVICE_VALIDATION.md`). The guard refusal path is **NOT VERIFIED** on the device (it needs a real tap).
- No emulator runs.

## 4. Secrets / private-data scan (before commit)

`logs/secrets_scan.txt`: 198 candidate files.
- No keystore, `.env`, `key.properties` or credentials files.
- Pattern hits are placeholders (`<...>`) or the pattern list itself.
- Phone/email hits are synthetic test fixtures (`9876543210`, `example.com`, `a@b.com`).
- All committed logcat files contain only ShyBlack tags with `ocr-text` redacted. The one exception, `phase5_logcat.txt` (system input logs appended by an earlier session), is left unstaged.
