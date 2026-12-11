---
name: android-native-engineering
description: Kotlin/Android work on ShyBlack, covering the AccessibilityService lifecycle and config, the foreground service and heartbeat, the boot/update restore receiver, the overlay panel, notifications, permissions, the manifest, DetectionStore (SharedPreferences), MainActivity MethodChannel handlers, threading, and ProGuard/R8. Use for any change under android/.
---

# Android Native Engineering

## Objective
Change the native layer safely, preserving lifecycle correctness, thread safety, the bridge
contract and every safety gate, and keeping manifest and user-facing disclosures truthful.

## When to use
- Edits to `android/app/src/main/**` (Kotlin, manifest, res/xml, strings) or `build.gradle.kts`/`proguard-rules.pro`.
- Service start/stop/restore problems, permissions, overlay, notification behavior.
- New MethodChannel methods (pair with `flutter-development`).
- Detection-specific logic: use `ride-detection-engine`. Tap/dispatch: `auto-accept-engine`.

## Component map
| Component | File (`android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/`) | Key facts |
|---|---|---|
| Accessibility service | `accessibility/ShyBlackAccessibilityService.kt` | main-looper `handler`; single-thread `worker`; `applyServiceInfo()` resets `packageNames=null`; static `instance` + `eventSink` |
| Store | `database/DetectionStore.kt` | prefs `shyblack_detection_store`; `@Synchronized` is per instance, and several instances exist |
| FGS | `service/MonitoringForegroundService.kt` | `specialUse`; heartbeat every 5 s; `START_STICKY`; owns `FloatingControlPanel` |
| Restore | `service/MonitoringRestartReceiver.kt` | BOOT_COMPLETED / QUICKBOOT / MY_PACKAGE_REPLACED; exported |
| Bridge | `MainActivity.kt` | `com.shyblack.ride/control`; debug-only intent extras via `OperatorControlPolicy` |
| Notifications | `service/NotificationHelper.kt` | channels `shyblack_monitoring` (low), `shyblack_eligible` (high) |

Status model: `stopped | starting | running | paused | error`. `isMonitoringActive()` = status
running and no UPI/secure lock. `effectiveStatus()` additionally requires a heartbeat ≤ 90 s.

## Required inspection steps
1. Read the file(s) end-to-end plus their unit tests in `android/app/src/test/java/...`.
2. Identify the thread each touched method runs on (main looper, worker, ML Kit callback, binder).
3. Identify all `DetectionStore` keys touched and every reader/writer of them.
4. Check `references/known-issues.md` (H5, H6, M1, M6, M8, P1) for overlap.

## Workflow
1. Put decision logic in pure, JVM-testable objects (`*Policy.kt` pattern) and keep Android APIs thin.
2. Threading: post Android UI/accessibility node work to `handler`; keep heavy parsing on `worker`;
   mark cross-thread fields `@Volatile` or confine them; never block the main looper with I/O.
3. Persistence: prefer `apply()`; avoid writes on every accessibility event (throttle); read-modify-write
   of JSON arrays must be guarded process-wide (e.g. a shared lock/singleton), not per instance.
4. Lifecycle: every `postDelayed` must be cancelled in `onInterrupt`/`onDestroy`; recycle
   `AccessibilityNodeInfo` you obtained (`obtain`, `getChild`, `window.root`).
5. Manifest/permissions: any new capability (gesture, screenshot, permission, exported component)
   requires matching updates to `strings.xml` accessibility description, notification copy and
   FGS subtype text. Disclosure must match behavior (known issue B1).
6. Release: R8 is on; add keep rules for anything instantiated reflectively or by the framework.
7. Run `cd android && ./gradlew :app:testDebugUnitTest`, then `flutter build apk --debug` when Kotlin compiles are affected.

## Safety restrictions
- Never weaken: `DispatchAuthorizationPolicy`, `SecureAppPolicy` checks, `isSelfPackage` exclusion,
  `OperatorControlPolicy` (debug-only intent controls), `enableAutoAcceptTestMode` forcing real actions off,
  release signing check in `build.gradle.kts`.
- Do not add network permissions, remote logging, or uploads of screen content.
- Do not log rider PII (addresses, phone numbers) at any level; existing violations are P1.
- Do not change `applicationId`, `namespace`, signing, `minSdk`/`targetSdk` without authorization.

## Validation checklist
- [ ] Gradle unit tests pass, with the count reported.
- [ ] Debug APK builds.
- [ ] Threading of new code stated explicitly in the summary.
- [ ] Disclosures still accurate after the change.
- [ ] Lifecycle verified on device when service/receiver behavior changed (see `real-device-testing`).

## Expected deliverables
Changed files, rationale per change, thread/lifecycle notes, test and build output summary,
device verification (labeled) or the explicit statement "not verified on device".

## Failure handling
- Gradle failure from environment (Kotlin incremental, cross-drive pub cache): see `android/gradle.properties`
  workarounds; do not change them casually. Report the exact error.
- Behavior only reproducible on device: switch to `real-device-testing` / `debugging-root-cause`.

## Example triggers
- "Monitoring stops after reboot on my Xiaomi."
- "Add a MethodChannel method to export diagnostics."
- "The overlay panel covers the Accept button."
- "Fix the race between addPending and removePending."
