# Regression Test Results (UNIT / widget; 2026-12-12)

| Suite | Before (9db2d1c) | After | Log |
|---|---|---|---|
| flutter analyze | clean | **clean** | `logs/flutter_analyze.txt` |
| Flutter tests | 296/296 | **309/309** | `logs/flutter_test.txt` |
| Kotlin JVM tests | 431/431 | **437/437, 0 skipped** | `logs/gradle_test.txt` |

All existing detection, eligibility, fare, pickup, duplicate, notification, History and gate suites (`ComplianceHardBlockTest`, `compliance_gate_test.dart`) pass **unchanged**, with three exceptions:

## Tests changed (intentional behaviour change, not weakened)
| Test | Old expectation | New expectation | Why |
|---|---|---|---|
| `persistence_test.dart` "production auto accept opt-in cannot persist with the gate off" | preference ON saved → reads OFF | renamed "…preference persists independently of the gate"; reads ON, OFF round-trip kept | This assertion *was* the read-only bug the owner asked to fix. Execution blocking is still tested elsewhere |
| `persistence_test.dart` "a stored opt-in follows the build compliance switch" | legacy key true → reads `kPlatformAcceptanceAuthorized` | renamed "a legacy stored opt-in is never read as a preference"; reads false | Legacy key is no longer a preference source (prevents silent ON after upgrade) |
| `RapidoAcceptanceFixTest` productionFlag cases | Uber/Ola flag = master only | every platform needs master ∧ selected ∧ own preference | Required per-platform independence |

## New tests
- `test/auto_accept_config_test.dart` (13):
  - defaults OFF;
  - Rapido, Uber and Ola each ON → restart → ON, others OFF → OFF → restart → OFF;
  - master persists while the legacy execution key stays gated;
  - legacy opt-in ignored;
  - controller: independent switches, read-back equals storage, editable both ways (read-only regression), and platform selection and limits untouched;
  - status: preference ON ⇒ "Execution BLOCKED … authorization required" for every platform; order of blocks (platform disabled, master off, test mode, Uber manual-only) under hypothetical authorization;
  - **widget**: the Settings master and Rapido switches have `onChanged != null`; switching Rapido shows "Preference ON" + "Execution BLOCKED" while Uber stays OFF.
- `PlatformAutoAcceptConfigTest.kt` (6):
  - each platform reads only its own preference;
  - OFF disables only that platform;
  - platform selection still gates;
  - master OFF disables all;
  - **all preferences ON still give MANUAL mode, `isAuthorized=false` and `simulated_not_executed:blocked_by_compliance_gate`** for every platform;
  - Uber manual-only and test mode MANUAL even with hypothetical authorization;
  - preference OFF at dispatch blocks a pending action.

Existing coverage reused (unchanged): duplicate (`OfferDedupePolicyTest`, `DuplicateTapIncidentTest`), stale (`DispatchFreshnessPolicy` tests, `RapidoAcceptanceFixTest`), wrong button (`ActionLabelPolicy` tests), independent confirmation (`AcceptanceConfirmationPolicy` tests, `ConfirmationWindowPolicyTest`).

> **Superseded 2026-12-12:** per-platform auto-accept flags were removed at the owner's request. See `CORRECTION_ORIGINAL_FLAG.md`.
