# Baseline Audit (2026-12-12, before changes)

- Branch `platform-aware-fixes-1.0.14`, HEAD `9db2d1c` (= expected baseline; same as `origin`).
- Uncommitted: only `reports/INDUSTRY_BENCHMARK/logs/phase5_logcat.txt` (from an earlier session; left untouched and not committed).
- Test baseline: Flutter 296/296; Kotlin 431/431; analyze clean.

## Completed and verified modules (not modified by this task)
| Module | Evidence |
|---|---|
| Detection (a11y tree + OCR), shared eligibility (`OfferEvaluator`), fare extraction, pickup distance | REAL DEVICE logs in `reports/RAPIDO_ACCEPTANCE_FIX` and earlier reports; unit suites |
| Duplicate protection (`OfferIdentity`, `OfferDedupePolicy`) | REAL DEVICE `duplicate=true` frames |
| Notifications and History (schema v7) | `reports/ENGINEERING_RECOVERY/NOTIFICATION_*` |
| Rapido limits, exit-frame and fare guards, target diagnostics | commit 9db2d1c |
| Execution gates: `ComplianceGate` (false), `DispatchAuthorizationPolicy`, `PlatformInteractionPolicy`, `AutoAcceptPolicy`, `AcceptancePipeline` | `ComplianceHardBlockTest` |

## Auto-accept dependencies
Settings UI (`settings_page.dart`) → `SettingsController` → `SqliteSettingsRepository` (key/value `settings` table) → `MonitoringController._pushSettingsNow` → `NativeBridge.syncSettings` → `MainActivity "syncSettings"` → `DetectionStore.resolveAutomaticAcceptanceRequest` (M6 arm) / `saveSettings` → `loadSettings().automaticAcceptanceEnabled` → `ShyBlackAccessibilityService.evaluateAndRecord` (`PlatformLimits.productionFlag` → `PlatformInteractionPolicy`) → `AutoAcceptPolicy` → `AcceptancePipeline.dispatchOutcome` → dispatch revalidation (`DispatchAuthorizationPolicy`) → `AcceptanceConfirmationPolicy`. Flutter's `_reconcileAutoAccept` mirrors native OFF back into the stored setting.
