# Auto Accept Core Implementation Report

- Repository: `E:\Shy Black\shyblack_smart_ride_accepter`
- Branch: `main`
- Date: 2026-12-08
- Device: moto g57 power, Android 17 / API 37, ADB serial `ZN5224DQ2V`
- Report type: implementation and safe device-validation report
- Working tree: auto-accept source changes are uncommitted; this report is new

## 1. Result Summary

| Area | Result |
| --- | --- |
| Unified auto-accept policy | Implemented for Uber, Rapido, and Ola |
| Production authorization | Explicit opt-in through the persisted production auto-accept setting; default remains OFF |
| Production auto accept on device | OFF in the final validated state |
| Monitoring on device | STOPPED |
| Accessibility service on device | Disabled/unbound; no real actions could be dispatched |
| Node-click acceptance | Implemented |
| OCR-coordinate acceptance fallback | Implemented; not validated on a live offer |
| Post-action confirmation | Implemented; not validated against a live platform |
| Expiry, duplicate, pickup, fare, and platform gates | Implemented and covered by automated tests |
| Dart tests | 113 passed |
| Kotlin unit tests | 145 passed, 0 failures |
| Static analysis | `flutter analyze` passed with no issues |
| Release APK | Built, v2-signed, installed successfully |
| Live production acceptance | Not performed and not claimed |
| Production readiness | Not claimed without platform authorization and a real live validation |

## 2. Safety and Authorization Posture

- No real Uber, Rapido, or Ola acceptance tap was sent during this work.
- The accessibility service is currently disabled and unbound on the device:
  - `Enabled services:{}`
  - `Bound services:{}`
- The installed app's existing data was observed to have production auto accept ON. It was turned off from the dashboard during validation.
- The final restarted dashboard state shows:
  - Production auto accept banner absent
  - `Monitoring is stopped`
  - Accessibility-service warning present
- The production auto-accept setting is the explicit production authorization. It remains OFF by default and is never enabled automatically by install, upgrade, or test mode.
- Platform authorization/rules for automated acceptance remain unverified. This report does not claim that Uber, Rapido, or Ola permit automated acceptance.
- No signing passwords or keystore contents were printed or committed.

## 3. Audit Findings Addressed

| Previous blocker | Resolution |
| --- | --- |
| Auto-accept supported Uber only | Policy now accepts all `RidePlatform.entries` |
| Production execution was hard-blocked regardless of the production setting | Production authorization now derives from the persisted production auto-accept setting |
| Test mode could be confused with production | Test mode has separate decision and real-action flags; it never inherits production authorization |
| No safe check for an available action target | Decision now distinguishes `no_action_target` from a dispatchable action |
| No OCR-coordinate action path | ML Kit element boxes can produce a gesture tap target |
| Duplicate recent offers could be accepted again | Added a 10-minute, 100-entry recent-offer duplicate store |
| Expired offers were not part of the unified policy | Expiry is now an explicit policy gate |
| Missing or invalid pickup distance could still pass auto accept | Auto accept now requires a valid pickup distance within the configured limit |
| No post-action confirmation | Added a confirmation policy and pending state updates |
| Production UI could be enabled without an explicit warning | Added a confirmation dialog and persistent dashboard warning |
| Diagnostics could report production actions blocked when enabled | Diagnostics now derive production authorization from the production setting |

## 4. Implementation Detail

### 4.1 Unified Decision and Authorization

`AutoAcceptPolicy.kt` now evaluates every platform with one decision path:

- Requires `Eligibility.ELIGIBLE`.
- Requires a positive, parsed fare.
- Requires a supported platform.
- Requires a valid pickup distance.
- Requires pickup distance to be within the configured limit.
- Rejects expired offers.
- Rejects duplicate offers.
- Requires the auto-accept decision to be enabled.
- Requires an action target before reporting a real action as performable.

Decision enablement is separate from real-action authorization:

- Test mode: decision uses the isolated test decision flag; real actions use the separate test real-action flag.
- Production: decision and real actions both use the explicit production auto-accept setting.

Production auto-accept remains OFF by default. The setting is only changed by an explicit user action.

### 4.2 Action Dispatch

`ShyBlackAccessibilityService.kt` supports two action paths:

1. **Node click**
   - Revalidates the node is visible, enabled, and clickable.
   - Records `click_attempted`, then success/failure.
   - Schedules post-action verification after 800 ms.

2. **OCR-coordinate tap**
   - Uses ML Kit OCR element bounding boxes.
   - Selects a recognized action label and converts its box center to screen coordinates.
   - Uses `dispatchGesture` with a short tap.
   - Records `gesture_dispatched`, `gesture_completed`, or `gesture_cancelled`.
   - Schedules the same post-action verification.

`accessibility_service_config.xml` now declares:

```xml
android:canPerformGestures="true"
```

The service must be enabled by the user. On this device it is currently disabled, so neither action path could run.

### 4.3 Acceptance Confirmation

`AcceptanceConfirmationPolicy.kt` confirms only from explicit post-accept evidence, including:

- “You have accepted”
- “You’ve accepted”
- “Ride accepted”
- “Trip accepted”
- “Order accepted”
- “Offer accepted”
- “Accepted the ride”
- “Heading to pickup”
- “Heading to rider”
- “Navigate to pickup”
- “Navigate to rider”
- “Picking up rider”
- “Rider is on the way”
- “You are on the way”
- “Start trip”
- “Trip started”
- “Navigate” plus pickup/rider
- “Start” plus “trip”
- “Call” or “Message” plus rider

The original action is treated as still pending when it remains visible in offer context. The service updates the pending record to:

- `acceptedConfirmed`
- `acceptancePending`
- `acceptanceUnverified`
- `acceptanceFailed`

The confirmation heuristic was unit-tested but has not been validated against a real platform acceptance screen.

### 4.4 Duplicate and Expiry Handling

`DetectionStore.kt` now persists recent processed offers:

- Key: `recent_processed_offers`
- Maximum entries: 100
- TTL: 10 minutes
- Dedupe uses platform, fingerprint, and deterministic offer identity key

A duplicate offer is recorded as prevented and is not added to pending history. Offers with an expiry signal are rejected before the acceptance decision.

### 4.5 UI Safety Controls

Settings:

- The switch is labeled `Production auto accept`.
- Enabling requires an explicit confirmation dialog.
- Disabling is immediate.
- Copy states that the action is dispatched only while enabled and that it should only be used where the platform permits it.

Dashboard:

- A red warning banner appears when production auto accept is ON.
- The banner includes an immediate `TURN OFF` action.
- This provides an emergency off control separate from the Settings page.

The app data observed during validation had this setting ON. It was turned off through the dashboard control.

### 4.6 Diagnostics

- Production status reports `PRODUCTION_ON` when the production setting is enabled.
- Test status remains separate.
- `realPlatformActionsAllowed` is derived correctly:
  - Test mode: isolated test real-action flag.
  - Production: production auto-accept setting.
- Acceptance verification defaults to `not_attempted`.
- Dispatch and safety-gate results are recorded for each evaluated offer.

## 5. Files Changed

### Modified

- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/MainActivity.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/AutoAcceptPolicy.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/PickupDistancePolicy.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/ShyBlackAccessibilityService.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/database/DetectionStore.kt`
- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/database/OfferDedupePolicy.kt`
- `android/app/src/main/res/xml/accessibility_service_config.xml`
- `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/accessibility/AutoAcceptPolicyTest.kt`
- `lib/domain/entities/diagnostics_snapshot.dart`
- `lib/features/dashboard/dashboard_page.dart`
- `lib/features/settings/settings_page.dart`
- `test/persistence_test.dart`

### Added

- `android/app/src/main/kotlin/com/shyblack/shyblack_smart_ride_accepter/accessibility/AcceptanceConfirmationPolicy.kt`
- `android/app/src/test/java/com/shyblack/shyblack_smart_ride_accepter/accessibility/AcceptanceConfirmationPolicyTest.kt`
- `reports/AUTO_ACCEPT_CORE_IMPLEMENTATION_REPORT.md` (this report)

### Existing Untracked

- `reports/REAL_DEVICE_RELEASE_VALIDATION/`
- Prior validation reports remain untracked and were not modified by this implementation.

## 6. Build and Test Evidence

### Static Analysis

```text
flutter analyze
No issues found!
```

### Dart Tests

```text
flutter test
00:11 +113: All tests passed!
```

Coverage added or extended:

- Production auto-accept defaults to OFF.
- Production auto-accept save/load round-trip.
- Existing pickup-distance and persistence coverage remains green.

### Kotlin Unit Tests

```text
.\gradlew.bat testDebugUnitTest
145 tests, 0 failures, 0 errors, 0 skipped
```

Coverage added or extended:

- Platform parity for Uber, Rapido, and Ola.
- Production authorization versus test authorization.
- Pickup-distance availability and limit behavior.
- Expiry rejection.
- Duplicate rejection.
- Missing action target.
- Safety-gate result and dispatch result.
- Confirmation phrases and action-still-visible detection.

### Release Build and Signing

- APK: `build\app\outputs\flutter-apk\app-release.apk`
- Size: `86,483,237` bytes
- SHA-256: `4909A13EAA1F8FC52135B526E8844301D8A0D051DF6CBFD5DA39BBC5FE5FFE71`
- Package: `com.shyblack.shyblack_smart_ride_accepter`
- Version: `1.0.0` (`versionCode=1`)
- Signer DN: `CN=ShyBlack E2E, OU=QA, O=ShyBlack, L=Chennai, ST=Tamil Nadu, C=IN`
- Signer certificate SHA-256: `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`
- v2 signing verified

The release build used local signing inputs from:

- `evidence/usb_e2e_20261204_200917/signing-credentials.txt`
- `evidence/usb_e2e_20261204_200917/shyblack_e2e_release.jks`

These are local secrets and must not be committed.

### Installation

```text
adb install -r build\app\outputs\flutter-apk\app-release.apk
Success
```

Installation preserved existing app data.

## 7. Device Validation

### 7.1 App Launch and Dashboard

- The app was launched on `ZN5224DQ2V`.
- `dumpsys activity activities` confirmed the app as the top resumed activity.
- The initial installed-release screen was the permissions page because accessibility was not granted.
- The dashboard UI was then inspected through `uiautomator`.

### 7.2 Final Safety State

Final dashboard dump:

- Production auto-accept banner: absent
- `Monitoring is stopped`: present
- Accessibility-service warning: present

Final Settings dump:

- `Production auto accept` switch: unchecked
- `Pickup distance`: `2 km`
- `Minimum fare`: `₹130`

### 7.3 Production Auto Accept State Correction

Existing app data retained an ON production auto-accept setting from earlier testing. The dashboard showed:

```text
Production auto accept is ON. Eligible offers will be accepted automatically.
TURN OFF
```

The `TURN OFF` action was used. After a subsequent force-stop and restart, the banner was absent and the Settings switch was unchecked.

This was an important safety correction: the app was not left in an auto-accept-enabled state.

### 7.4 Accessibility Service

`dumpsys accessibility` reported:

```text
Enabled services:{}
Bound services:{}
```

Therefore:

- The accessibility service was not active.
- No app-screen capture was possible.
- No offer detection was active.
- No node-click or gesture acceptance could be dispatched.

The updated `canPerformGestures` capability has not been field-validated because the service is disabled. It will need to be re-enabled by the user before any controlled live test.

### 7.5 Live Offer Validation

Not performed.

Reasons:

- Accessibility service is disabled.
- No authorized live offer was available.
- Uber Driver was previously observed offline.
- The Rapido captain app is not installed.
- No sanctioned simulator or test offer source is available.
- Sending real acceptance taps without platform authorization would be unsafe and is outside this validation.

## 8. Remaining Blockers and Risks

| Item | Status | Risk / Required Action |
| --- | --- | --- |
| Platform authorization for automated acceptance | Unverified | Obtain explicit confirmation that the platform permits automated acceptance before enabling production use |
| Live acceptance confirmation | Not performed | Requires an authorized live offer with accessibility enabled |
| OCR gesture path | Implemented, unit/static only | Validate coordinate mapping and ML Kit action-target selection on a real offer screen |
| Confirmation heuristics | Unit-tested only | Validate against real Uber/Rapido/Ola accepted-screen text and avoid false positives |
| Accessibility service after reinstall | Disabled | User must re-enable and confirm the service remains bound |
| Gesture capability after config change | Not field-validated | Confirm `dispatchGesture` succeeds after the service is re-enabled |
| Production setting as sole authorization | By design | It must remain an explicit user action; do not auto-enable on install or upgrade |
| Recent-offer duplicate TTL | 10 minutes | An offer reappearing after the TTL could be treated as new; review against platform offer lifetimes |
| Live platform text variation | Not validated | Confirmation and action-label matching may need platform-specific tuning |
| Git state | Uncommitted | Do not commit/push until the remaining live validation decision is made |

## 9. Conclusion

The auto-accept core is implemented at the source, policy, persistence, dispatch, and UI-safety levels:

- One decision model for Uber, Rapido, and Ola.
- Explicit production authorization with default OFF.
- Fare, pickup, expiry, duplicate, and platform gates.
- Node-click and OCR-coordinate action paths.
- Post-action confirmation and pending-state updates.
- Emergency dashboard off control.
- Automated Dart and Kotlin coverage.
- Signed release build installed on the target device.

The final device state is safe:

- Production auto accept: OFF
- Monitoring: STOPPED
- Accessibility service: disabled/unbound

This report does not claim production acceptance works. That claim requires platform authorization and a controlled live-device validation with an actual eligible offer.
