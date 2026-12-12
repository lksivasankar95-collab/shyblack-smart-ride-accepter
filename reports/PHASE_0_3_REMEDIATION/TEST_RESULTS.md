# Test results: Phases 0–3

Date: 2026-12-12. All results are **UNIT** (JVM / Dart VM with sqflite ffi) plus a compile check. Nothing is **EMULATOR** or **REAL DEVICE**: no device was attached.

## Suites (final code)

| Suite | Command | Before (baseline) | After | Failures | Skipped | Log |
|---|---|---|---|---|---|---|
| Kotlin JVM | `gradlew.bat :app:testDebugUnitTest --rerun-tasks` | 339 / 35 suites | **351 / 37 suites** | 0 | 0 | `logs/kotlin_test.txt` (counts from JUnit XML) |
| Flutter | `flutter test` | 134 | **274** | 0 | 0 | `logs/flutter_test.txt` |
| Static analysis | `flutter analyze` | no issues | **no issues** | none | none | `logs/flutter_analyze.txt` |
| Build | `flutter build apk --debug` | n/a | **built** (SHA-256 `2ecb0663…d463d7e48b`) | none | none | `logs/build_apk_debug.txt` |

No existing test was edited, skipped or deleted. Baseline logs are in `reports/UNIVERSAL_COMPATIBILITY/logs/`.

## Mission-required tests

| # | Requirement | Tests |
|---|---|---|
| 1 | Every state transition | `lifecycle_contract_test.dart` (100 pairs, Dart); `ContractFixtureTest.everyLifecycleTransitionMatchesTheSharedTable` (100 pairs, Kotlin); same fixture |
| 2 | Invalid transitions | Same 200 checks (69 rejected pairs per language); "terminal states are never left"; `outcome_persistence_test` "invalid native transitions are ignored with their detail" |
| 3 | Manual confirmation after verified acceptance | `outcome_persistence_test` "S1 … after verified acceptance" (confirm and dismiss both keep acceptedConfirmed, method and time) |
| 4 | Dashboard/history count consistency | `offer_outcome_test` (in-memory) and `outcome_persistence_test` (stored rows): per-outcome equality for all 17 outcomes |
| 5 | Kotlin→Flutter serialization / deserialization | `ContractFixtureTest.detectionMapCarriesEveryContractKey`, `stateEventDetailKeysMatchTheContract`, `populatedRecordRoundTripsNewFieldsThroughTheMap`; `bridge_contract_test.dart` (9) |
| 6 | Missing nullable fields | Kotlin: new keys default to null. Dart: legacy detection and legacy event samples, wrong types treated as absent |
| 7 | Blocked action reasons | `OutcomeReportingTest.blockedReasonsCarryTheBlockedStage` (8 native reasons); `offer_outcome_test` "blocked actions"; `outcome_persistence_test` "blocked dispatch reason is persisted" |
| 8 | Tap dispatched but unverified | `offer_outcome_test` "tap dispatched but unverified": attempted/executed are never ACCEPTED_CONFIRMED at 20 s or 5 min |
| 9 | Verification success and failure | `offer_outcome_test` "verification success and failure"; `outcome_persistence_test` full attempted→executed→confirmed chain with verification evidence |
| 10 | Diagnostics export redaction | `diagnostics_export_test.dart` (6) |

## Audit-defect regressions

| Defect | Test |
|---|---|
| U1 "Awaiting driver" hides the outcome | `offer_outcome_test` "driver confirmation pending no longer reads Awaiting driver"; labels test |
| U2/L5 collapse to "Action pending" | `offer_outcome_test` "labels are distinct and truthful" plus the per-state mapping tests |
| U3/L8 Eligible ≠ accepted | `offer_outcome_test` "eligible means fare checks passed, not a tap"; dashboard `eligible` vs `tapSent` |
| L1/L2/L4 pickup, decision and verify source lost | `bridge_contract_test`, `ContractFixtureTest` |
| L3 block reason lost | test #7 above |
| L7 "Verified by Uber" | `offer_outcome_test` "L7: no UI text claims verification by a platform" (scans `lib/`) |
| S1 manual downgrade | test #3 above |
| Decision-reason derivation (external-user hypothesis H1) | `OutcomeReportingTest.unreadablePickupIsReportedNotHidden` (built with the real `AutoAcceptPolicy`) |
| U4 label concatenation | **Not added.** A fix would change tap-target selection (out of scope). Documented in REMAINING_BLOCKERS.md |

## What these results do not show

- That the new screens render correctly on a phone (widget code is compiled and analysed, but no widget test or device run).
- That `getDeviceReport` returns sane values on any OEM.
- Anything about the second user's phone.
- Any acceptance. No real or simulated platform action was performed in this work.
