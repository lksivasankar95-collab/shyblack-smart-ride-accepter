# Configuration Implementation

**Principle:** the switches store the driver's **preference**. **Execution** is computed separately and shown next to it. Nothing in execution was relaxed.

## State model (four states kept apart)
| State | Where | Changed by this task? |
|---|---|---|
| Production monitoring (running/paused) | Dashboard monitoring controls, native status | No |
| Test mode | native pref `auto_accept_test_mode` (debug intent only) | No |
| Auto-accept preference | master `automatic_acceptance_preference` + per-platform `auto_accept_platforms` (SQLite `settings`); mirrored natively as `rapido_/uber_/ola_auto_accept_enabled` | **Yes: now editable and persisted** |
| Execution authorization | `ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = false` / `kPlatformAcceptanceAuthorized = false` | **No: still false** |

Effective production flag per platform (native, `PlatformLimits.productionFlag`) = master preference AND platform selected AND that platform's preference. Execution additionally needs `ComplianceGate`, test mode OFF, `PlatformInteractionPolicy` (Uber manual-only) and `DispatchAuthorizationPolicy`. The native `automatic_acceptance_enabled` execution pref is still stored gated (false).

## Behaviour
- **Settings → Automatic acceptance** (master): always editable. Turning it ON still uses the confirmation dialog (safety invariant) and the M6 arm. The dialog now says plainly that this saves a preference only and that execution is BLOCKED.
- **Settings → Rapido / Uber / Ola auto-accept**: three independent switches. Each change is saved, then **read back from SQLite**, and the switch shows the stored value. The subtitle shows `Preference ON/OFF · Execution BLOCKED: <reason>` (`lib/core/auto_accept_status.dart`).
- **Switching OFF**: saved immediately. The next 1 s sync writes the native pref, and the dispatch revalidation re-reads it, so a pending action for that platform is blocked. History is untouched.
- **Dashboard banner**: no longer says "Eligible offers will be accepted automatically" unless execution is really allowed. It now says the preference is ON but execution is BLOCKED.
- **Legacy key**: an `automatic_acceptance_enabled=true` from an older build is **not** read as a preference (new keys), so nothing turns ON silently after upgrade.
- `_reconcileAutoAccept` no longer clears the preference while the gate is off (native OFF then means "not authorized", not "the driver turned it off"). With the gate on it still mirrors native kill-switch OFF.
- **Defaults**: master OFF, every platform OFF. Uber/Ola now need their own opt-in (previously the master alone). Today this is execution-neutral because the gate is false.
- **No DB schema change** (key/value rows). No change to detection, eligibility, fare, pickup, dedupe, notifications or History.

## Files changed
Dart: `lib/core/auto_accept_status.dart` (new), `lib/domain/entities/app_settings.dart`, `lib/data/repositories/sqlite_settings_repository.dart`, `lib/features/fare_settings/settings_controller.dart`, `lib/features/settings/settings_page.dart`, `lib/features/dashboard/dashboard_page.dart`, `lib/features/monitoring/monitoring_controller.dart`, `lib/core/services/native_bridge.dart`.
Kotlin: `platform/RapidoConfig.kt` (`PlatformLimits.productionFlag`), `database/DetectionStore.kt` (`isAutoAcceptPreferred`, `saveAutoAcceptPlatforms`), `MainActivity.kt` (sync + debug dump fields), `accessibility/ShyBlackAccessibilityService.kt` (two call sites).
Tests: `test/auto_accept_config_test.dart` (new, 13), `test/persistence_test.dart` (2 tests updated, see `REGRESSION_TEST_RESULTS.md`), `PlatformAutoAcceptConfigTest.kt` (new, 6), `RapidoAcceptanceFixTest.kt` (productionFlag calls updated).

> **Superseded 2026-12-12:** per-platform auto-accept flags were removed at the owner's request. See `CORRECTION_ORIGINAL_FLAG.md`.
