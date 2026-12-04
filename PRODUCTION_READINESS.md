# Production Readiness

Assessment date: 2026-12-04

## Decision

**Not production-ready for release yet.** The source is measurably safer and more consistent, and all seven confirmed audit defects were fixed, but the acceptance criteria require an executed analyzer, complete automated tests, a successful release APK build, production signing, and real-device validation. Those conditions were not met in this sandbox.

## Status

- Confirmed P0 open: 0.
- Confirmed P1 code defects open: 0.
- Fixed: 7 total (P1: 3, P2: 2, P3: 2).
- Safety separation: preserved; real platform actions remained false and were never executed.
- Secrets/network: none found.
- Persistence: schema/migrations audited; deletion gap fixed; executable database regression tests blocked.
- Android declarations: special-use foreground service, notification permission, overlay, and accessibility binding inspected.
- Release build: not executed successfully.

## Release blockers

1. Restore dependencies in a network-enabled or fully cached environment and execute all 212 discovered automated tests.
2. Run `flutter analyze` and resolve any real analyzer findings.
3. Produce and inspect a release APK with the declared target SDK.
4. Replace debug release signing with authorized production signing outside source control.
5. Validate on physical Android 9 through the configured target version, especially Android 13 notification permission and Android 14+ foreground-service behavior.
6. Validate supported Rapido/Uber/Ola versions using synthetic/test offers only; do not accept real rides.
7. Review Play policy/accessibility declarations and privacy disclosure before distribution.

Background execution and accessibility visibility cannot be guaranteed across every OEM or when ride apps expose no accessible/visible window. This limitation must remain explicit in release documentation.

## PHASE 2 VALIDATION

### Current decision

**Production release remains blocked.** Dependency restoration is incomplete, all 212 tests remain unexecuted, Kotlin/Flutter compilation was not reached, no release APK exists, production credentials were not supplied, and the connected device is not ADB-authorized.

Signing configuration is now structurally ready: release packaging requires external environment credentials and cannot fall back to the debug key. This is preparation, not a signed-build result.

### Physical Android device checklist

Run on an authorized test device with synthetic fixtures only and keep `realPlatformActionsAllowed=false`:

1. Fresh install the verified release candidate and confirm package/signature/version.
2. Launch from a cleared application state and check startup/database initialization.
3. Grant, deny, disable, and re-enable accessibility permission.
4. Grant, deny, and revoke overlay permission; verify fail-closed behavior.
5. Grant, deny, and revoke Android 13+ notification permission.
6. Start/pause/resume/stop the foreground service and inspect its notification.
7. Kill/restart the process and service; record Android/OEM recovery behavior.
8. Revoke each permission while monitoring and verify safe state/error reporting.
9. Validate Rapido driver-package detection using a synthetic fixture.
10. Validate Uber driver-package detection using a synthetic fixture.
11. Validate both supported Ola driver packages using synthetic fixtures.
12. Test integer, decimal, localized, missing, conflicting, and malformed fares.
13. Test one paise below, equal to, and one paise above the minimum fare.
14. Replay simultaneous/repeated events and verify one persisted decision/action boundary.
15. Verify SQLite settings/history, migration backup deletion, and clear-history behavior.
16. Restart the application/device and verify settings/history persistence.
17. Test with and without battery-optimization exemption on representative OEMs.
18. Measure CPU, memory, wakeups, OCR frequency, and 30-minute battery impact.
19. Exercise completed rides, promotions, notifications, history, payment apps, and unrelated screens for false positives.
20. Enable isolated test mode and prove decisions are recorded while real actions remain blocked; disable it and verify production preferences are unchanged.

Do not use a real offer and do not perform or authorize ride acceptance during validation.

## PHASE 3 VALIDATION

**Release remains blocked.** This session did not gain a writable, network-enabled Flutter/Gradle build host. ADB authorization is resolved, but the device cannot be used for application validation until the exact locked dependencies are restored, all tests execute, and a legitimately signed release candidate is built.

Current unresolved gates:

1. Run on a build host with a writable Flutter 3.44.6 SDK and writable Dart telemetry/cache location.
2. Allow HTTPS artifact downloads from pub.dev, Google Maven, Maven Central, and the Gradle Plugin Portal.
3. Restore exact `pubspec.lock` artifacts and Kotlin Android plugin 2.3.20.
4. Execute all 212 tests and both Flutter/Kotlin compilation paths.
5. Supply authorized production signing secrets through the documented environment variables.
6. Build and cryptographically inspect the signed release APK.
7. Install that exact artifact on the now-authorized device and complete the 20-point safe fixture checklist.

No production-readiness authorization is granted.
