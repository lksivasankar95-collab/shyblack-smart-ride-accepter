# Test Coverage Gap Analysis

## 1. Baseline (UNIT, run 2026-12-12 on commit `6102402`, no code changes)

| Suite | Result | Log |
|---|---|---|
| Kotlin `:app:testDebugUnitTest` | **339 / 339 passed**, 35 suites, 0 skipped | `reports/UNIVERSAL_COMPATIBILITY/logs/baseline_kotlin_test.txt`, `build/app/test-results/testDebugUnitTest/*.xml` |
| Flutter `flutter test` | **134 / 134 passed** | `reports/UNIVERSAL_COMPATIBILITY/logs/baseline_flutter_test.txt` |

Passing tests prove that pure functions behave as their authors intended. They do not prove
that the device, the ride app or the UI behave that way.

## 2. What the tests actually verify

| Category | Exists? | What it covers | What it misses |
|---|---|---|---|
| Kotlin policy unit tests | Yes (339) | decisions, gates, dedupe, parsing, pickup, label allowlist, verification phrases, retry cadence, freshness, settle | orchestration in svc (3 584 lines): ordering of gates, which node is handed to dispatch, state writes, reason codes |
| Dart unit tests | Yes (134) | persistence, lifecycle mirror, dashboard counter, dedupe, identity | **68 (51 %) test the non-production Detection Lab parser** (`features/fare_detection/*`) |
| Flutter widget tests | **No** | — | label truthfulness (L5–L8), manual-confirm overwrite (S1) |
| Integration tests (`integration_test/`) | **No** | — | bridge round trip, sync loop |
| Instrumented / `androidTest` | **No** | — | AccessibilityService, MainActivity, FGS, receiver |
| Accessibility tree fixtures | **No** | 3–4 hand-typed strings modelled on live cards (`RapidoOfferCardTest`) | node structure, text vs contentDescription (U4), clickable ancestors, depth limits |
| OCR fixtures | **No** | synthetic strings into OCR policies | ML Kit block/line geometry, real misreads |
| Database migration | Partial | `persistence_test.dart` with `sqflite_common_ffi` | per-version upgrade matrix v1→v5 not exhaustive |
| Background service / lifecycle | **No** (only `MonitoringStatusPolicyTest`) | — | restore after reboot/update, heartbeat staleness, forced OFF |
| Release APK tests | **No automated** | manual reports | R8 keeps, `Log.d` stripped, ComplianceGate value, minSdk, a11y config attributes |
| Real-device reports | Yes (16 report dirs) | one Motorola | any other device |

## 3. Highest-value missing tests (ordered)

1. **Svc orchestration.** Extract `evaluateAndRecord`'s decision → dispatch selection into a pure
   `OfferPipeline` and table-test it: every (eligibility, pickup, mode, target, duplicate,
   gate) combination yields exactly one outcome + state + reason.
2. **UI truthfulness (Dart).** For every lifecycle state: row label, detail label, counters.
   Include S1: a verified row must not offer the manual sheet or be downgraded.
3. **A11y tree fixtures.** Sanitised JSON trees (text/desc/clickable/bounds/children)
   captured with a debug-only dumper from real devices. They drive label/target selection,
   including U4.
4. **OCR fixtures.** Recorded ML Kit output (JSON) per platform/language.
5. **`OcrAssistPolicyTest`, `WindowPackageRegistry`, `SecureAppSession`, `DiagnosticsBatcher`**: untested pure-ish units.
6. **Shared lifecycle table** test consumed by both Kotlin and Dart (drift guard).
7. **Release config test**: parse the merged manifest/a11y XML and assert flags; assert
   `ComplianceGate` value matches `kPlatformAcceptanceAuthorized`.
8. **Robolectric** smoke for `MonitoringRestartReceiver` (forced OFF + restore decision).

## 4. Tests that create false confidence

- Detection Lab parser tests (68). Correct for that code, but that code never decides a real
  offer. They should be labelled or moved under `test/detection_lab/`.
- Tests named "mission"/"live" built on hand-typed text. They are real regressions for
  known layouts, but they are **not** evidence that a different Rapido build or device works.
