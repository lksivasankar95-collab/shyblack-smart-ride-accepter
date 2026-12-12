# Test Results

All **UNIT** (JVM / sqflite ffi), with synthetic offer text. They are not real-device proof.

## Full suites

| Suite | Before | After | Result |
|---|---|---|---|
| `flutter analyze` | clean | clean | No issues (`logs/flutter_analyze.txt`) |
| `flutter test` | 274 | **278** | All passed (`logs/flutter_test.txt`) |
| `gradlew :app:testDebugUnitTest` | 351 | **361** | 0 failures, 0 errors, 0 skipped (`logs/gradle_test.txt`) |

## New tests

`android/app/src/test/java/.../accessibility/DuplicateTapIncidentTest.kt` (10) and `test/duplicate_tap_incident_test.dart` (4).

| # | Scenario | Test | What it shows |
|---|---|---|---|
| — | Root cause | `defect_nativeRapidoIdentityIsEmpty` | Native Rapido key is `""` |
| — | Root cause | `defect_emptyKeyFallsBackToTextFingerprint…` | Two frames 1.26 s apart are not duplicates: **reproduces the second dispatch** |
| — | Root cause | `defect_flutterIdentityDiffersFromNative…` | Dart key is non-empty for the same offer |
| 1 | Repeated a11y events | `t1_repeatedAccessibilityEventsYieldOneAction` | 50 sightings → 1 grant (proposed guard) |
| 2 | Simultaneous callbacks | `t2_simultaneousCallbacksYieldExactlyOneGrant` | 64 threads × 20 runs → exactly 1 grant |
| 3 | OCR + a11y same offer | `t3_ocrAndAccessibilityReadings…` | Different fingerprints, same action key → refused |
| 4 | Duplicate MethodChannel messages | `t4 duplicate MethodChannel delivery is idempotent` | Current code OK |
| 5 | Delayed DB writes | `t5 state events that arrive before the row…` | `missing` then `applied`: current code OK |
| 6 | Timeout and retry | `t6_timeoutDoesNotRetry…` | Pending, failed or timed-out claims block; no retry |
| 7 | Process recreation | `t7_claimsSurviveProcessRecreation` | New guard instance on the same store refuses |
| 8 | History dedupe vs action events | `defect t8` (Dart) + `t8_everyAttemptHasAUniqueActionEventId` (Kotlin) | **Current: record B and its events are hidden.** Proposed: unique ids, refusals reference the holder |
| 9 | Counter reconciliation | `defect t9` (Dart) + `t9_grantsReconcileWithDistinctOffers` (Kotlin) | **Current: dashboard 1 vs 2 native taps.** Proposed: grants = distinct offers |

**How to read `defect` tests:** they *pass* because they assert today's defective behaviour, which keeps the incident reproducible. They must be inverted when the fix lands. They do not mean the defect is fixed.

Scenarios 1, 2, 3, 6 and 7 are tested only against the **proposed, unwired** guard. Today's production dispatch has no equivalent guard (see the audit).
