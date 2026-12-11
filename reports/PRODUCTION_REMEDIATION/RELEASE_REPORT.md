# Phase 6: Release Report

**Release verdict: BLOCKED.** No remediated APK was produced. This is **not** a production-ready release, and could not be one while compliance authorization is unresolved.

## 1. Build attempts

| Step | Result | Evidence |
|---|---|---|
| `flutter analyze` | PASS, no issues | `evidence/final/flutter_analyze.txt` (exit=0) |
| `flutter test` | PASS, **134/134** | `evidence/final/flutter_test.txt` (exit=0) |
| `./gradlew :app:testDebugUnitTest` | PASS, **236/236**, 0 skipped | `evidence/final/gradle_test.txt` (exit=0), `evidence/final/kotlin-test-results/` |
| `flutter build apk --debug` | **NOT COMPLETED.** Claude Code stopped the background shell because the system was critically low on memory, during `assembleDebug`. It was not restarted automatically. | `evidence/final/build_debug.txt` |
| `flutter build apk --release` | **NOT RUN** (same stop). Even if run, it would be **BLOCKED**: `SHYBLACK_KEYSTORE_PATH/_KEY_ALIAS/_KEYSTORE_PASSWORD/_KEY_PASSWORD` are unset, and `packageRelease` is configured to fail without them. | `BASELINE_REPORT.md` §6 |

Kotlin compilation of the remediated code succeeded: the unit-test task compiles `compileDebugKotlin`.

## 2. Not done (and why)

- **No APK, so no SHA-256, size or signature check of a remediated artifact.** The only release APK on disk is the pre-remediation baseline: SHA-256 `2b950efa…9c24`, 86,499,645 bytes.
- **Version not bumped.** `pubspec.yaml` is still `1.0.0+2`. A bump should go with a real signed release, which is blocked.
- **No install or update on the device.** ADB is unavailable, and a debug-signed build cannot upgrade the release-signed install without deleting user data (see `DEVICE_VALIDATION_REPORT.md`).
- **Signing credentials were not searched for or overwritten.**

## 3. Release notes (draft, for when unblocked)

- Automatic acceptance is disabled by a compile-time compliance gate, and the gesture capability is removed.
- Disclosures accurately describe OCR screenshots and the absence of automatic acceptance.
- Detection reliability:
  - root-less overlay windows are attributed;
  - adaptive inspection cadence, unchanged-screen OCR suppression and an OCR timeout;
  - durable state delivery to Flutter;
  - a process-wide native store with batched diagnostics.
- Fare accuracy: misread recovery is OCR-only, with context rules; Uber duration handling; strict accept-label matching with ambiguity rejection; word-bounded pickup labels.
- Privacy: no PII in logs (`Log.d` stripped in release), hashed offer identity, 30-day retention and 7-day address redaction, backup/transfer exclusion.
- Known size issue: the APK is about 82 MB because ML Kit is bundled; unchanged.

## 4. To unblock

1. Re-run `flutter build apk --debug` and `flutter build apk --release` when the machine has free memory.
2. Supply the four `SHYBLACK_*` variables for the existing keystore.
3. Bump the version in `pubspec.yaml`.
4. Verify with `apksigner verify --print-certs` that the certificate matches `cbec7421…63a6`, and record the SHA-256 and size.
5. Install with `adb install -r` on a reconnected device and run the Phase 5 checklist.
