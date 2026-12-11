# Phase 0: Baseline Report

Date: 2026-12-10 · Repository HEAD: `14f6310` (working tree clean apart from untracked `.claude/` and `CLAUDE.md`; see §8)
Labels: **UNIT** = JVM/Dart unit tests · **REAL DEVICE** = observed over ADB on the physical phone.

## 1. Architecture inventory (verified from source)

| Layer | Location | Verified role |
|---|---|---|
| Flutter UI/state | `lib/features/*`, `lib/core/*`, `lib/domain/*`, `lib/data/*` | Riverpod 3 notifiers; SQLite `shyblack_smart_ride.db` schema v5 |
| Bridge | `MainActivity.kt`, `lib/core/services/native_bridge.dart` | MethodChannel `com.shyblack.ride/control`; EventChannel `com.shyblack.ride/events` had **no Dart listener** |
| Detection | `accessibility/ShyBlackAccessibilityService.kt` (2,244 lines at baseline) | Event-driven + fixed 800 ms periodic tick; window-tree text; screenshot + ML Kit OCR fallback |
| Decision policies | `accessibility/*Policy.kt`, `UberOrderDetectionEngine.kt`, `platform/FareExtractor.kt`, `platform/RupeeMisreadRecovery.kt` | Production decision logic (pure Kotlin) |
| Native state | `database/DetectionStore.kt` | SharedPreferences `shyblack_detection_store`; **four separate instances** (service, FGS, MainActivity, restart receiver) |
| Lifecycle | `service/*` | `specialUse` FGS, 5 s heartbeat, boot/update restore receiver |

The Dart `lib/features/fare_detection/*` parser powered only the Detection Lab and is **not** the production path.

## 2. Functionality at baseline

- Offers detected from accessibility text, or from OCR when the tree is empty.
- Fare, pickup distance and expiry rules applied; eligible offers notified.
- Optional production auto-accept: node `ACTION_CLICK` or OCR coordinate `dispatchGesture`, enabled through a Settings switch with a confirm dialog.
- The service performed **real taps** whenever `automaticAcceptanceEnabled=true` and every gate passed. There was no compliance gate.

## 3. Audit findings verified against source

Every finding in `.claude/skills/project-audit/references/known-issues.md` was re-checked against source before any change:

| ID | Verified? | Evidence at baseline |
|---|---|---|
| B1 | **Confirmed** | `strings.xml:4` said "does not take screenshots … or accept rides automatically", while the config had `canTakeScreenshot="true"` and `canPerformGestures="true"`. The FGS subtype mentioned only "filtering". |
| B2 | **Confirmed** | `executeAcceptAction` (`performAction(ACTION_CLICK)`) and `executeAcceptGesture` (`dispatchGesture`) were reachable once production auto-accept was on. |
| B3 | **Confirmed** | No `accept-dispatch`/`accept-verify` evidence exists in `evidence/`. |
| H1 | **Confirmed** | `packageName = root?.packageName` (~l.1438), so the branch `root == null && platform != null` (l.1488–1507) was unreachable. |
| H2 | **Confirmed** | Fixed 800 ms tick for `RIDE_CONTEXT_TTL_MS = 3_600_000` (1 h). Unchanged non-offer windows were re-OCR'd every `OCR_MIN_INTERVAL_MS = 1.5 s`. `ocrInFlight` had no timeout. |
| H3 | **Confirmed** | State `acceptanceUnverified` was stored before any tap (l.1184–1191). The notification required `!autoAccept.realPlatformActionPerformed` (l.1354–1365), so a tap that was later blocked or failed suppressed it. |
| H4 | **Confirmed** | `updatePendingAcceptanceState` patched only the pending JSON, which Flutter removes about 1 s after ingestion. Later verification states were therefore lost. |
| H5 | **Confirmed** | Four `DetectionStore(...)` instances, so `@Synchronized` was per-instance. Plain `var securePackage`/`ocrInFlight` were shared between the main and worker threads. `executeAcceptGesture` ran on the worker thread. |
| H6 | **Confirmed** | `recordAccessibilityEvent` did `prefs.edit()…apply()` for every event from every app. `DIAG_EVENT_THROTTLE_MS` was unused. |
| M1 | **Confirmed** | Protection checked heartbeat-based `effectiveStatus()` (l.204), while detection used `isMonitoringActive()` (l.236). |
| M2 | **Confirmed** | The spaced regex was accepted unconditionally (`RupeeMisreadRecovery.kt`) and applied to accessibility text as well. `nonFareKeywords` contains `"min"`, which was matched on the fare's own line. |
| M3 | **Confirmed** | `labelFor` matched any ≤24-char label containing confirm/accept/match ("Confirm cancel" qualified). `onActionNode` replaced earlier candidates (last wins). OCR used `maxByOrNull { y }`. |
| M4 | **Confirmed** | "call"/"message" + "rider" counted as confirmation. Verification scanned every ride window. |
| M5 | **Confirmed** | `dropLabelRegex` had no word boundaries. A single unlabeled distance was inferred as pickup. |
| M6 | **Confirmed** | `_invoke` swallowed `PlatformException`. Boot/update restore resumed with the stored auto-accept flag. |
| M7 | **Confirmed** | 10-minute `PROCESSED_OFFER_TTL_MS` measured from first detection, plus a 120 s Dart window, so legitimate re-dispatches were dropped. |
| M8 | **Confirmed** | `startMonitoringInternal` returned early on `STARTING`, and `refresh()` never set `RUNNING`. |
| P1 | **Confirmed** | `Log.d` emitted `pickupRawText` and `dedupeKey` (addresses). `dumpAutoAcceptState` was callable from release builds. |
| P2 | **Confirmed** | `deleteOlderThan` was never called, and addresses were kept indefinitely. |

## 4. Safety gates at baseline

- `automaticAcceptanceEnabled` defaulted to false (native and Dart). ✔
- Test mode forced `realPlatformActionsAllowed=false`. ✔
- Intent controls were debug-only. ✔
- `DispatchAuthorizationPolicy` re-validated monitoring, secure-app state, foreground app, node freshness and window ownership. ✔
- **Missing:** any compliance gate. A user switch alone enabled real taps in Uber/Rapido/Ola.

## 5. Test baseline (UNIT), before any change

| Suite | Result | Evidence |
|---|---|---|
| `flutter analyze` | No issues, exit 0 | `evidence/baseline/flutter_analyze.txt` |
| `flutter test` | **122 passed**, 0 failed, exit 0 | `evidence/baseline/flutter_test.txt` |
| `./gradlew :app:testDebugUnitTest` | **181 passed**, 0 failed, 0 skipped, exit 0 | `evidence/baseline/gradle_test.txt`, `evidence/baseline/kotlin-test-results/` (XML timestamps 19:30, before the first edit at 20:48) |

## 6. Build and signing baseline

- Local `build/app/outputs/flutter-apk/app-release.apk`: 86,499,645 bytes, SHA-256 `2b950efac7d944b92daa9e99ec166cd306bae8fe426b4c5d3366d754d14f9c24`. Signer `CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN`, certificate SHA-256 `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`.
- Local `app-debug.apk`: 205,823,025 bytes.
- Signing variables `SHYBLACK_KEYSTORE_PATH`, `SHYBLACK_KEY_ALIAS`, `SHYBLACK_KEYSTORE_PASSWORD` and `SHYBLACK_KEY_PASSWORD` are **all unset** (process and User scope). By decision, keystore files were not searched for.

## 7. Device baseline (REAL DEVICE, 2026-12-10 20:44 IST)

- `ZN5224DQ2V`, motorola moto_g57_power, Android 17 / SDK 37.
- Installed ShyBlack: versionCode 2 / versionName 1.0.0, installed 19:39:47. The installed `base.apk` SHA-256 equals the local `app-release.apk`.
- `enabled_accessibility_services` was **empty**, so the ShyBlack accessibility service was off and no ShyBlack foreground service was running.
- Ride and payment apps present: `com.ubercab.driver`, `com.olacabs.oladriver`, `com.rapido.rider`, `com.ubercab`, GPay, Paytm, WhatsApp.
- Evidence: `evidence/baseline/device.txt`.

## 8. Conflicting documentation and pre-existing state

- Many root-level reports contradict the code. For example, `ACCEPTANCE_INTEGRATION_REPORT.md` says auto-accept is "NOT IMPLEMENTED" while `executeAcceptAction` exists, and `PRODUCTION_READINESS.md` is dated 2026-12-04. None were deleted; they are superseded by this folder.
- At baseline the only uncommitted files were the untracked `.claude/` and `CLAUDE.md` from the earlier skills task. No application source had been modified when the baseline suites ran: the Kotlin result XMLs are timestamped 19:30, and the first source edit was at 20:48. HEAD `14f6310` is therefore the code under test. All later modifications are listed in the phase reports.
