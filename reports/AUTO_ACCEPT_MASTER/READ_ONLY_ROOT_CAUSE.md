# Why the Auto-accept toggle was read-only (exact cause)

Cause: the **owner decision of 2026-12-12 (commit 8e4115e)**. It made `kPlatformAcceptanceAuthorized = false` (`lib/core/compliance.dart:9`) a build-level hard block, and that block was applied to the **preference** as well as to execution, in five places:

| # | File : location | Condition | Effect |
|---|---|---|---|
| 1 | `lib/features/settings/settings_page.dart` (Automatic acceptance `_SwitchTile`, former line 183) | `onChanged: !kPlatformAcceptanceAuthorized ? null : …` | Switch disabled (read-only); `value` also forced `false` |
| 2 | `lib/features/fare_settings/settings_controller.dart` `setAutomaticAcceptanceEnabled` | `automaticAcceptanceEnabled: kPlatformAcceptanceAuthorized && enabled` | Any ON request saved as OFF |
| 3 | `lib/data/repositories/sqlite_settings_repository.dart` `load()` | `kPlatformAcceptanceAuthorized && values['automatic_acceptance_enabled'] == 'true'` | Stored ON read back as OFF |
| 4 | same file, `save()` | writes `kPlatformAcceptanceAuthorized && …` | ON never persisted |
| 5 | `lib/features/monitoring/monitoring_controller.dart` `_reconcileAutoAccept` | native `productionAutoAcceptEnabled` is always false under the gate (`DetectionStore.loadSettings`/`saveSettings` AND the gate) | Would reset a stored ON to OFF on every 1 s sync |

Not the cause: missing callbacks, state binding, the persistence mechanism, test mode, or `DispatchAuthorizationPolicy`. Those only block **execution**, which is correct and remains.

There were also no per-platform auto-accept controls. Only a Rapido-only native pref (`rapido_auto_accept_enabled`) existed, with no UI.
