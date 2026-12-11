# Phase 1: Compliance and Safety Report

**Compliance verdict: BLOCKED (COMPLIANCE).** There is no documented authorization from Uber, Rapido or Ola, and no legal review. Production automated acceptance therefore remains disabled. This cannot be resolved technically.

## 1. Gate implemented

| Control | Implementation | Can it be overridden at runtime? |
|---|---|---|
| Compile-time compliance gate | `platform/ComplianceGate.kt`: `const val PLATFORM_ACCEPTANCE_AUTHORIZED = false` | No. Changing it requires a code change and a new release. |
| Decision layer | `AutoAcceptPolicy.realActionsAuthorized(...)` ANDs with the gate in **both** test mode and production mode | No |
| Dispatch layer | `DispatchAuthorizationPolicy.isAuthorized(...)` returns false first when the gate is off | No |
| Executors | `executeAcceptAction` / `executeAcceptGesture` return `blocked_by_compliance_gate` before any window query, `performAction` or `dispatchGesture` | No |
| Native settings | `DetectionStore.loadSettings/saveSettings/autoAcceptTestConfig` force `automaticAcceptanceEnabled=false` and `realPlatformActionsAllowed=false`, even for stored legacy `true` values | No |
| Boot/update | `MonitoringRestartReceiver` calls `forceAutomaticAcceptanceOff()` | No |
| Flutter | `lib/core/compliance.dart` `kPlatformAcceptanceAuthorized = false`. The settings repository and controller refuse to persist `true`. The Settings switch is replaced by a read-only "Automatic acceptance: disabled" tile. | No |
| Capability | `canPerformGestures` removed from `res/xml/accessibility_service_config.xml`, so the OS refuses `dispatchGesture` even if code were changed | No (manifest-level) |

The required configuration state is satisfied: `productionAutoAcceptEnabled = false` and `realPlatformActionsAllowed = false` (native snapshot and settings). No real acceptance gestures or clicks are possible.

## 2. Simulated acceptance pipeline (what still runs)

`AcceptancePipeline` (in `accessibility/AcceptanceLifecycle.kt`) maps each decision to a lifecycle state. While the gate is off, an authorized decision ends as either:
- **`actionSimulated`**: a target existed. The mock dispatcher records `simulated_not_executed:blocked_by_compliance_gate target=<node|ocr label@x,y>` and nothing is tapped.
- **`actionBlocked`**: no target was found.

All results are **SIMULATED**. Real-tap code paths (`ACTION_REQUESTED`) are covered only by unit tests using a hypothetical `complianceAuthorized = true` argument.

## 3. Disclosures corrected (B1)

| Location | Before | After |
|---|---|---|
| `res/values/strings.xml` (accessibility description) | "does not take screenshots … or accept rides automatically" | Describes text reading, transient on-device OCR screenshots that are discarded, local-only storage and protected payment apps, and states that ShyBlack does not tap/accept/decline |
| `AndroidManifest.xml` FGS `specialUse` subtype | "filtering of ride-offer fare text" | Adds OCR screenshots and notification, and states it does not accept rides |
| `NotificationHelper.kt` eligible-offer text | "Automatic Confirm/Match runs only when you opt in." | "ShyBlack never taps Accept, Match or Confirm for you." |
| `NotificationHelper.kt:83` (monitoring) | "Automatic acceptance is not performed." | Unchanged: now accurate |
| Flutter screens (dashboard, diagnostics, monitoring ×2, permissions ×2, platform selection ×2, ride history, settings ×3) | Claimed "no screenshots" and "auto accept opt-in" | Replaced with the shared `Disclosures` constants in `lib/core/compliance.dart` |

`AndroidManifest.xml` also gains `android:dataExtractionRules` (see the Phase 4 report).

## 4. Offer must never vanish because an action was blocked (H3 safety requirement)

The offer is persisted (`addPending`, synchronous `commit()`) before any action processing. The eligible-offer notification is then raised by `AutoAcceptPolicy.shouldNotifyEligible`, which depends only on eligibility, fare, the notification setting, test mode and monitoring. It **does not** look at any action outcome. Unit test: `eligible notification is independent of the action outcome`.

## 5. Tests (UNIT)

- `AcceptancePipelineTest` (9 tests): compliance gate off; simulated/blocked outcomes; forward-only lifecycle; confirmation impossible without an executed action.
- `AutoAcceptPolicyTest`:
  - `shipped build never authorizes real actions in any mode` covers all 8 mode combinations.
  - Two existing mode-logic tests now pass `complianceAuthorized = true` explicitly. Their assertions are unchanged.
- `DispatchAuthorizationPolicyTest`:
  - New: `shipped build blocks every dispatch through the compliance gate`.
  - The test helper now passes `complianceAuthorized = true` so the existing monitoring/secure-app/foreground assertions still test those gates.
- Dart `persistence_test.dart`:
  - **Behaviour change (intentional):** `saves and reloads production auto accept opt-in` became `refuses to persist production auto accept opt-in`. A saved `true` now reloads as `false`.
  - New: `a legacy stored opt-in is never honoured`.
- Dart `acceptance_lifecycle_test.dart`: `this build has no platform acceptance authorization`.

## 6. What would be required to lift the block (not done)

1. Written authorization from each ride platform for automated acceptance through accessibility, or an official partner API.
2. Legal review of the platform terms and of the Play policy for the Accessibility API and `specialUse` FGS.
3. A code change to `ComplianceGate` and `kPlatformAcceptanceAuthorized`, restoring `canPerformGestures`, and a new reviewed release.
4. Real-device evidence that `accept-verify` reports CONFIRMED only for genuinely accepted rides (B3).

## 7. Unresolved

- **B2 (BLOCKED, COMPLIANCE):** authorization is absent. This is by design and cannot be fixed in code.
- **B3 (NOT VERIFIED):** there is no real-device evidence of acceptance. It cannot be produced without authorization, and must not be.
