# Correction: reuse the original Auto-accept flag only (2026-12-12)

The owner rejected the per-platform flags from commit `00824f2`. This correction removes them and restores manual ON/OFF on the **original** flag. The earlier reports in this folder describe `00824f2`. Where they conflict with this file, **this file is current**.

## Original flag (from Git history and source)
| Item | Value |
|---|---|
| Introduced | `01dfd9a` (2026-12-01, "Add universal Uber Confirm and Match handling") |
| Dart | `AppSettings.automaticAcceptanceEnabled` |
| Flutter storage key | SQLite `settings` table, key **`automatic_acceptance_enabled`** (`SqliteSettingsRepository.load/save`) |
| Native storage key | SharedPreferences `shyblack_detection_store`, **`automatic_acceptance_enabled`** (`DetectionStore.KEY_AUTOMATIC_ACCEPTANCE`) |
| State management | `SettingsController.setAutomaticAcceptanceEnabled` → `_persist`; `MonitoringController._pushSettingsNow` → `NativeBridge.syncSettings('automaticAcceptanceEnabled')` → `MainActivity "syncSettings"` → `DetectionStore.resolveAutomaticAcceptanceRequest` (M6 arm) → `saveSettings`; `_reconcileAutoAccept` mirrors native OFF |
| Execution wiring | `loadSettings().automaticAcceptanceEnabled` → `PlatformInteractionPolicy.productionEnabledFor/mode`, `DecisionReason`, dispatch revalidation `DispatchAuthorizationPolicy.isAuthorized`, `AutoAcceptPolicy`, `AcceptancePipeline` |
| UI | Settings → "Automatic acceptance" `_SwitchTile` (confirmation dialog + `armAutomaticAcceptance`); dashboard banner |

## Redundant flags removed
| Flag / symbol | Added in | References removed |
|---|---|---|
| `automatic_acceptance_preference` (Dart key) | 00824f2 | repository |
| `autoAcceptPlatforms` / `auto_accept_platforms`, `isAutoAcceptPreferred`, `setPlatformAutoAccept`, 3 per-platform switches | 00824f2 | app_settings, repository, controller, settings_page, native_bridge, monitoring_controller |
| `lib/core/auto_accept_status.dart` (`AutoAcceptStatus`) | 00824f2 | settings_page, dashboard_page (file deleted) |
| native `rapido_/uber_/ola_auto_accept_enabled`, `isAutoAcceptPreferred`, `saveAutoAcceptPlatforms` | 9db2d1c (rapido) / 00824f2 | DetectionStore, MainActivity (sync + debug dump) |
| `RapidoConfig.autoAcceptEnabled`, `PlatformLimits.productionFlag` | 9db2d1c / 00824f2 | RapidoConfig, two service call sites (restored to `settings.automaticAcceptanceEnabled`, exactly as before 9db2d1c) |
| Tests of the removed flags | 00824f2 / 9db2d1c | `PlatformAutoAcceptConfigTest.kt`, `test/auto_accept_config_test.dart` (deleted), one Rapido opt-in test |

Kept: Rapido limits (₹50 / 2.0 km), exit-frame and fare guards, target diagnostics. Those are not auto-accept flags. Platform selection (`enabled_platforms`) is unchanged.

**Device note:** the test phone's SharedPreferences may still hold the unused `*_auto_accept_enabled` keys from the earlier build. Nothing reads them now. Device data was not modified or reset.

## Why the original flag shows "Execution BLOCKED"
`ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED` / `kPlatformAcceptanceAuthorized` = **false** (owner decision `8e4115e`; it was `true` in `e1edc2a`). Before this correction the gate was ANDed into the **stored choice** too:
- Dart repository load and save;
- the controller;
- the settings switch (`onChanged: null`);
- `_reconcileAutoAccept`, which reset the choice to OFF because native reports OFF under the gate.

That was the read-only defect, and it is fixed. Natively, `DetectionStore.loadSettings/saveSettings` still AND the gate, so the execution path receives `false`. That is the platform-authorization block itself, not a wiring defect, so it is **unchanged** (no bypass).

## Changes (smallest possible)
- `sqlite_settings_repository.dart`: the original key is loaded and saved as-is.
- `settings_controller.dart`: saves the choice as-is.
- `settings_page.dart`: the single switch is always editable (ON still via the confirmation dialog). Subtitle: `Switch ON/OFF · Execution BLOCKED: platform authorization required`. The dialog states that execution stays blocked.
- `dashboard_page.dart`: the banner no longer claims automatic acceptance while unauthorized.
- `monitoring_controller.dart`: `_reconcileAutoAccept` does not clear the choice while the gate is off.

## Tests (UNIT / widget)
flutter analyze clean. Flutter **297/297**. Kotlin **430/430**, 0 skipped. Three existing assertions encoded the read-only behaviour and were changed to the requested behaviour:
- `compliance_gate_test.dart` "an existing opt-in is not honoured…" became "the original flag keeps the stored choice…". It now checks ON/OFF round-trip on the original key **and exactly one auto-accept key** in storage. Its history and fare-floor checks are unchanged.
- `persistence_test.dart`: two tests now expect the original key to persist ON and OFF.

New: `test/automatic_acceptance_switch_test.dart` (widget). It checks that there is exactly one "Automatic acceptance" switch and no other auto-accept setting; that it is editable; that ON goes through the dialog, persists `true` and shows "Execution BLOCKED"; and that OFF persists `false`. All execution-gate tests (`ComplianceHardBlockTest`, Rapido unauthorized-dispatch test, gate-mirror tests) pass unchanged.
