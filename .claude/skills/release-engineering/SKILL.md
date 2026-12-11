---
name: release-engineering
description: Build, sign, version, verify and document ShyBlack APK releases, covering debug/release builds, environment-based signing, versionName/versionCode in pubspec.yaml, R8/ProGuard checks, APK SHA-256 and signature verification, install/upgrade validation, and release notes/reports. Use when preparing, building, verifying or shipping a build.
---

# Release Engineering

## Objective
A reproducible, correctly signed, correctly versioned APK whose identity (SHA-256, signer, version) is
recorded and whose upgrade path preserves user data, plus an honest release report.

## When to use
"Build a release", "bump version", "sign the APK", "verify the installed build", "prepare release notes",
"is this build safe to distribute".

## Facts (verify before use)
- Version: `pubspec.yaml` `version: X.Y.Z+N` → versionName/versionCode (currently `1.0.0+2`).
- Signing: `android/app/build.gradle.kts` reads `SHYBLACK_KEYSTORE_PATH`, `SHYBLACK_KEY_ALIAS`,
  `SHYBLACK_KEYSTORE_PASSWORD`, `SHYBLACK_KEY_PASSWORD`; `packageRelease`/`bundleRelease` fail if unset.
- Release: `isMinifyEnabled`/`isShrinkResources` true; keep rules in `android/app/proguard-rules.pro`
  (ML Kit keep rules prevent the R8 init NPE).
- Outputs: `build/app/outputs/flutter-apk/app-release.apk`, `app-debug.apk`.
- Known release blockers: B1–B3, P1 in `project-audit/references/known-issues.md`.

## Required inspection steps
1. `git status` must be clean, or list the uncommitted changes in the report. Record commit hash.
2. Confirm signing env vars are present (check presence only; never print values).
3. Check the version bump is monotonic vs. the installed/previous build (`dumpsys package` versionCode).
4. Review open blockers and include them in the report.

## Workflow
1. Pre-flight: `flutter pub get`, `flutter analyze`, `flutter test`, `cd android && ./gradlew :app:testDebugUnitTest`.
   Any failure stops the release.
2. Version bump (only if requested): edit `pubspec.yaml` only; increment versionCode.
3. Build: `flutter build apk --release` (optionally `--split-per-abi`; state which).
4. Verify artifact:
   - `sha256sum build/app/outputs/flutter-apk/app-release.apk`
   - `apksigner verify --print-certs <apk>`: record the cert SHA-256, never debug keys for release.
   - `aapt2 dump badging <apk>`: package, versionCode/Name, min/target SDK, permissions.
   - Confirm `debuggable` is false and that release ignores operator intent extras (`OperatorControlPolicy`).
5. Upgrade validation (tier-1 device approval, see `real-device-testing`): `install -r` over previous
   build; offers count, settings and accessibility enablement preserved; installed APK SHA-256 matches.
6. Report: release notes (user-visible changes only, accurate about auto-accept, screenshots/OCR,
   permissions) plus the verification table, through `engineering-reporting`.

## Safety restrictions
- Never create, overwrite, move, print or commit keystores or passwords; never switch release to debug signing.
- Never change `applicationId`, signing config, min/target SDK, permissions or ProGuard rules without explicit authorization.
- Never enable production auto-accept by default in a release.
- Never publish or upload artifacts anywhere unless the user explicitly asks and names the destination.
- Do not ship with known disclosure mismatches (B1) without calling them out as blockers.

## Validation checklist
- [ ] All pre-flight suites green (counts).
- [ ] APK SHA-256, signer cert SHA-256, versionCode/Name, size recorded.
- [ ] Upgrade preserves data (or marked NOT RUN).
- [ ] Release notes match actual behavior.
- [ ] Open blockers listed with verdict.

## Expected deliverables
Artifact path, verification table, release notes, verdict (`RELEASE CANDIDATE` / `BLOCKED: reasons`).

## Failure handling
- Signing vars missing: stop and tell the user which ones (names only).
- R8/ML Kit runtime crash in release: inspect `proguard-rules.pro` keep rules; reproduce with the release build on device.
- Version not monotonic: stop and ask.

## Example triggers
- "Build a signed release APK and give me its hash."
- "Bump to 1.0.1 and prepare release notes."
- "Verify the APK on my phone is the one we built."
- "Can we ship this build?"
