# Bug Fix Log

Audit date: 2026-12-04

## SB-001 — Driver report falsely marked verified (P1)

- Root cause: `OffersController` passed `acceptedConfirmed`, and the repository trusted the caller despite its own comment requiring unverified state.
- Before: tapping “I accepted” could increase verified acceptance statistics.
- After: driver confirmation always persists as `acceptanceUnverified`; caller-supplied verified state cannot elevate it.
- Files: `offers_controller.dart`, `sqlite_ride_offer_repository.dart`, `persistence_test.dart`.

## SB-002 — Stale/leaked accessibility action nodes (P1)

- Root cause: traversal stored a child node owned by a root that was recycled before asynchronous evaluation, while action children were intentionally not recycled and earlier candidates were overwritten.
- Before: real action dispatch, if separately authorized, could use an invalid node; repeated traversals could retain nodes.
- After: action candidates use an independent `AccessibilityNodeInfo.obtain` handle; replaced candidates and traversal-owned children are released.
- File: `ShyBlackAccessibilityService.kt`.
- Safety: no action flag was enabled or changed.

## SB-003 — Clear history retained migration backup (P1)

- Root cause: repository deletion targeted only `offers`; the v3 migration backup remained.
- Before: legacy ride records survived the permanent-clear action and retention cleanup.
- After: deletion is transactional across the live table and backup table when present.
- Files: `sqlite_ride_offer_repository.dart`, `persistence_test.dart`.

## SB-004 — Release activity accepted operator extras (P2)

- Root cause: the exported launcher activity processed ADB/test control extras without checking build debuggability.
- Before: another installed app could start/stop monitoring or alter isolated test configuration by explicitly launching the activity.
- After: release builds ignore operator-control extras; debug builds retain test controls.
- Files: `MainActivity.kt`, `OperatorControlPolicy.kt`, `OperatorControlPolicyTest.kt`.

## SB-005 — Monitoring start could leave controls busy (P2)

- Root cause: `_start` did not use `try/finally`.
- Before: a database/provider/platform exception could leave the start button disabled until widget recreation.
- After: the error is surfaced and busy state is always cleared while mounted.
- File: `monitoring_controls.dart`.

## SB-006 — Automation copy overstated behavior (P3)

- Root cause: copy conflated automatic decisions with independently authorized real actions.
- After: settings/dashboard/monitoring copy explicitly describes the separate safety gate.

## SB-007 — Excess package visibility (P3)

- Root cause: manifest queries included passenger apps and an unused process-text query.
- After: visibility is limited to supported driver packages required by notification navigation.

## Mechanical quality

All Dart sources/tests were normalized with the installed Dart 3.12.2 formatter. No feature was removed, and production/test safety settings were not changed.

## PHASE 2 VALIDATION

No new confirmed application defect was exposed because dependency resolution stopped before compilation or test execution. The outstanding release-signing blocker was corrected in `android/app/build.gradle.kts`:

- Debug signing remains available only to debug builds.
- Release signing reads `SHYBLACK_KEYSTORE_PATH`, `SHYBLACK_KEY_ALIAS`, `SHYBLACK_KEYSTORE_PASSWORD`, and `SHYBLACK_KEY_PASSWORD` from the authorized build environment.
- Keystore paths, aliases, and passwords are not stored in source or reports.
- Release packaging fails explicitly when the four values are incomplete.

The seven Phase 1 fixes remain unchanged.

## PHASE 3 VALIDATION

No source bug fix was changed and no new regression was verified because compilation and tests remain blocked before execution. The seven original fixes and the Phase 2 signing preparation remain intact. No dependency substitutions, generated credentials, commits, or pushes were made.
