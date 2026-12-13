# ComplianceGate Investigation (2026-12-13)

Scope: locate and classify every restriction that disables automatic acceptance; remove app-owned restrictions
**only where the resulting action is officially authorized and supported**. Code at HEAD `3b82a0d`.

**Result: NO CODE CHANGED.** The removal condition is not met: no Uber, Rapido or Ola authorization for automated
acceptance exists in the repository or has been provided. Files changed: this report only.

## 1. ComplianceGate implementations

| Location | Role |
|---|---|
| `android/.../platform/ComplianceGate.kt` | `PLATFORM_ACCEPTANCE_AUTHORIZED = false`, `permits()`, `BLOCKED_REASON`, `STATUS_LABEL` |
| `lib/core/compliance.dart:9` | Dart mirror `kPlatformAcceptanceAuthorized = false`; `Disclosures` text |
| `test/compliance_gate_test.dart` | Dart↔Kotlin sync guard |
| `android/app/src/test/.../ComplianceHardBlockTest.kt` (+ AcceptancePipeline, AutoAcceptMission, AutoAcceptPolicy, DispatchAuthorizationPolicy, RapidoAcceptanceFix tests) | Hard-block regression guards |

### Enforcement points (each one alone prevents a real tap)
| File | Check |
|---|---|
| `accessibility/AutoAcceptPolicy.kt:55–58` | `realActionsAuthorized` → `ComplianceGate.permits(requested, …)` |
| `accessibility/PlatformInteractionPolicy.kt:31–45` | `autoSupported` / `productionEnabledFor` / `mode` → MANUAL for every platform |
| `accessibility/DispatchAuthorizationPolicy.kt:44–48` | dispatch-time re-check returns false |
| `accessibility/AcceptanceLifecycle.kt:88–96` | initial/dispatch state → `blocked_by_compliance_gate` |
| `database/DetectionStore.kt:489, 496, 554, 601` | `automaticAcceptanceEnabled` and `realPlatformActionsAllowed` forced false on load, sync and test mode |
| `accessibility/ShyBlackAccessibilityService.kt:3155, 3339` | `executeAcceptAction` / `executeAcceptGesture` return before any click or gesture |

### Display-only references (no decision effect)
`OfferEvaluator.kt:96` (Detection Lab label), `NotificationHelper.kt:88,169` (notification text),
`MainActivity.kt:259,620`, `DetectionStore.kt:1521` (status to Flutter), Dart `dashboard_page.dart:88,416`,
`settings_page.dart:181,198` (switch disabled + "Execution BLOCKED"), `ride_history_page.dart:399`,
`monitoring_controller.dart:255` (keeps the stored choice while the gate is off), `native_bridge.dart`, `diagnostics_export.dart`.

## 2. Every condition that disables automatic acceptance

| # | Condition | Owner | Classification |
|---|---|---|---|
| C1 | `ComplianceGate` = false | App (owner decision 2026-12-12, commit `8e4115e`) | App-owned **encoding of a missing external authorization** |
| C2 | Production flag `automatic_acceptance_enabled` default OFF; ON only via confirmed Settings dialog; `AutoAcceptEnablePolicy` 60 s arming; reboot/update restore forces OFF | App | App-owned safety invariant (CLAUDE.md) |
| C3 | Test mode forces `realPlatformActionsAllowed = false` | App | App-owned safety invariant (CLAUDE.md) |
| C4 | `PlatformInteractionPolicy.MANUAL_ONLY = {UBER}` | App | App-owned, reflects an external fact: Uber ignored 17/17 delivered accessibility taps |
| C5 | Dispatch re-validation: monitoring active, secure-app/UPI, foreground platform, covering window, node freshness (`DispatchAuthorizationPolicy`) | App | App-owned safety invariant (CLAUDE.md) |
| C6 | `CallSafetyPolicy` (no tap during a call), `DispatchFreshnessPolicy` (≤100 ms label re-capture), `GestureSettlePolicy`, `ActionSingleFlightGuard` (one tap per offer), `ActionLabelPolicy` allowlist | App | App-owned safety (prevent wrong/duplicate taps) |
| C7 | Fail-closed eligibility: missing pickup, ambiguous fare, expired offer, duplicate | App | App-owned safety invariant (CLAUDE.md) |
| E1 | Platform permission for automated acceptance (Uber/Rapido/Ola terms) | Third party | **External; none documented.** Rapido Captain offers its own in-app Auto Accept setting (the only official route found) |
| E2 | Uber discards accessibility-dispatched taps (likely Android 16+ `accessibilityDataSensitive` or equivalent) | Uber / Android | External; bypassing it is prohibited |
| E3 | Google Play Accessibility API policy on autonomous actions by non-accessibility tools (`isAccessibilityTool` false) | Google | External |
| E4 | User must enable the AccessibilityService; sideloaded apps need "Allow restricted settings" (Android 13+) | Android | External, user-controlled |

## 3. Redundancy assessment
C1 is checked at seven layers on purpose (defence in depth, documented in `ComplianceGate.kt` and guarded by
`ComplianceHardBlockTest`). Removing the duplicate checks while the constant is false changes no behaviour; it only
weakens protection against a future regression (CLAUDE.md rule 6). Any real behaviour change requires setting the
constant to true, which needs E1. C2–C7 are CLAUDE.md safety invariants and do not depend on authorization.

**Removable restrictions found: none.** Nothing was removed, renamed or weakened.

## 4. Tests
No source file changed (`git status -- lib android test pubspec.yaml` empty at `3b82a0d`). The tree's results from today
(UNIT, `logs/`): `flutter analyze` 0 issues; Flutter 302/302; Kotlin 434/434 (43 suites, 0 skipped, forced `--rerun-tasks`).

## 5. Release build
Not rebuilt: no authorization check passes, and the code is unchanged. The installed release APK
(`274ecf53…30645e`, 1.0.14+16) is identical to what this tree builds.

## 6. What would legitimately change C1
Written permission or an official integration from a specific platform (e.g. a partner API), recorded in the repo, and the
owner's decision. Then set the constant for that platform only, keep C2–C7, and validate only with tier-3
authorization. Uber would also need E2 resolved by Uber. For Rapido, the official option today is Rapido Captain's own Auto Accept.

Automatic acceptance: **NOT AUTHORIZED, NOT ENABLED, NOT VERIFIED** in this build.
