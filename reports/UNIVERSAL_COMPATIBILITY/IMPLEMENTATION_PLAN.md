# Implementation Plan: Universal Device Compatibility

Date: 2026-12-12. Inputs: `UNIVERSAL_COMPATIBILITY_AUDIT.md`, `RAPIDO_EXECUTION_ROOT_CAUSE.md`.
**No production code has been changed yet.** Each step below ships separately: tests run,
evidence recorded, then the next step starts.

## Baseline (UNIT, before any change)

| Suite | Result | Log |
|---|---|---|
| Kotlin JVM `:app:testDebugUnitTest` | 339 / 339 passed, 35 suites, 0 skipped | `logs/baseline_kotlin_test.txt`, `build/app/test-results/testDebugUnitTest` |
| Flutter `flutter test` | 134 / 134 passed | `logs/baseline_flutter_test.txt` |

## Guiding decisions

1. **Observe before fixing.** The other phone's failing stage is unknown (root-cause §5).
   Steps 1–3 make it visible and change **no** decision, dispatch or safety logic.
2. **Reuse, don't duplicate.** The mission's state machine maps onto the existing
   `AcceptanceLifecycle` + dedupe/freshness guards (audit §3). No parallel engine.
3. **No safety gate is relaxed.** The foreground-platform conflict, call gate, freshness
   bound, fail-closed pickup and label allowlist stay. Where a gate blocks, the change is to
   *report* it, not to bypass it.
4. **No guessed strings.** Non-English labels or confirmation phrases are added only from
   captured real screens (fixtures), never invented.

## Step 0: Evidence from the other phone (no code, needs the user)

Collect what `RAPIDO_EXECUTION_ROOT_CAUSE.md` §6 lists: History detail sheets of both offers,
the Diagnostics screen, make/model/Android version, Rapido language, other ride apps open,
and whether Rapido actually assigned the rides. This may identify the cause today, before
Steps 1–3 are installed on that phone.

## Step 1: Truthful UI states (Flutter only; no native change)

| Change | Files | Fixes |
|---|---|---|
| Row label shows the native lifecycle state ("Accepted (verified)", "Tap delivered (unverified)", "Action failed", "Not auto-accepted: pickup unreadable"…); "Awaiting driver" only while no automatic decision exists | `ride_offer.dart`, `ride_history_page.dart`, `monitoring_page.dart` | U1 |
| `resolvedAcceptanceState()` keeps `acceptanceAuthorized`, `driverActionRequired`, `actionBlocked`, `actionSimulated`, `actionExecuted` instead of collapsing them to "Action pending" | `ride_offer.dart:211` | U2 |
| Show the stored failure reason (e.g. `failed_foreground_platform_conflict`) in the detail sheet, as a plain-language sentence | `ride_history_page.dart` | U2 |
| Dashboard counters: Detected → Fare-eligible → Auto-approved → Dispatched → Verified (+ Blocked) | `dashboard_stats.dart`, `dashboard_page.dart` | U3, Phase 5 counters |

Behaviour change: display only. The dashboard "Accepted" semantics (verified only) are kept.
Tests: Dart unit tests for every lifecycle state → label/counter, including a verified offer
no longer reading "Awaiting driver".

## Step 2: Per-offer stage trace (native + bridge + schema v6)

A pure `OfferStageTrace` (Kotlin) records, per offer id, one entry per stage from
root-cause §3: `stage`, `outcome` (`OK`, `SKIPPED`, `FAILED`), `reason` code, `ms`. It holds
**no screen text, no addresses, no fares beyond paise already stored.** It is built from
values the `detect`, `accept-dispatch(-blocked)` and `accept-verify` lines already compute,
carried on the existing durable `pending_state_events` path, and stored in a new nullable
column `pipeline_trace TEXT` (SQLite schema v5 → v6, additive migration).

Key reason codes, mapped from existing logic: `pickup_unreadable`, `pickup_over_limit`,
`decision_disabled_native_off`, `no_action_target`, `ocr_unsupported_api`,
`blocked:<existing failed_* reason>`, `click_returned_false`, `verify_unverified`,
`verify_failed`, `verify_confirmed`.

Tests: Kotlin unit tests (trace builder; every existing `failed_*` reason maps to one
code), sqflite migration test v5→v6 with `sqflite_common_ffi`, Dart parse test.

## Step 3: Device diagnostics + PII-free export (Phase 4)

Writes `DEVICE_DIAGNOSTICS_DESIGN.md` first, then implements:

- `DeviceProfile` (native): manufacturer, model, Android release, API level, screen px,
  density dpi, font scale; capabilities (`screenshotApi = SDK ≥ 30`, gestures,
  `isBackgroundRestricted`, standby bucket, battery optimization, overlay, notifications);
  a11y service bound + last unbind time; foreground package **as platform/launcher/other
  category only**.
- Last detection / eligibility / authorization / dispatch / verification results = the last
  `OfferStageTrace`.
- Export: JSON through the Android share sheet, user-initiated only. PII rules: no
  addresses, screen text, rider data, account ids, phone numbers or exact timestamps
  (minute resolution, relative). Offer ids replaced by sequence numbers. A unit test checks
  the export against a deny-list of patterns (digits ≥ 8, `@`, address tokens).
- Diagnostics page section "Device compatibility" with PASS / PARTIAL / BLOCKED per
  capability.

## Step 4: Graceful degradation (display + guidance; no decision change)

- API 28–29: the enable dialog and Diagnostics state that Rapido acceptance **cannot be
  verified** on this Android version (no screenshot API) and that the OCR fallback is
  unavailable. Auto-accept stays available, and outcomes are shown as "unverified".
- OEM profiles (by `Build.MANUFACTURER`): only *guidance text* and a deep link to the
  relevant system settings screen where a public intent exists. No silent setting changes.
- A11y unbind detection: if the service was bound earlier and is now unbound, show a
  notification. Recovery stays user-driven (Android forbids re-enabling a11y
  programmatically).

## Step 5: Targeted fixes, gated on evidence

Only after Step 0 or Step 3 data shows which hypothesis applies:

| If evidence shows | Fix | Safety note |
|---|---|---|
| U4: node has both `text` and `contentDescription` | Evaluate each field separately with `labelFor`; a negative word in **either** field disqualifies | Narrower than today's free concat for negatives; must keep "Confirm cancel" etc. rejected (existing M3 tests) |
| Non-English Rapido (U5) | Add exact accept labels and in-order phrases **captured from that build** as fixtures | Exact-match allowlist only; 2-hit rule for platform phrases kept |
| Pickup unreadable (hyp. 1) | Extend `PickupDistancePolicy` from the captured card text, with fixture tests | Missing/ambiguous pickup still never accepts |
| Gesture path fails freshness (U7) | Measure screenshot latency on that device first; only then discuss the bound with the user | The 100 ms bound is a safety gate: no change without the user's explicit decision |
| Foreground conflict (hyp. 4a) | Report it clearly ("Uber was in front, so ShyBlack did not tap Rapido") | Gate unchanged |

## Step 6: State machine formalisation (Phase 5)

A pure `OfferStateMachine` with a transition table covering IDLE → MONITORING →
OFFER_DETECTED → OFFER_PARSED → ELIGIBLE → AWAITING_USER_OR_AUTHORIZED_ACTION →
ACTION_DISPATCHED → PLATFORM_RESPONSE_PENDING → VERIFIED_ACCEPTED | REJECTED | FAILED |
EXPIRED, mapped 1:1 onto existing `AcceptanceLifecycle` wire names so stored data and the
Dart mirror stay compatible. Exhaustive transition tests (every illegal transition rejected,
no path to VERIFIED_ACCEPTED without a CONFIRMED verification). Existing guards remain the
enforcement points.

## Step 7: Fixtures and device matrix (Phases 6–7)

- Debug-only a11y tree capture → sanitized JSON fixtures (text replaced except labels,
  distances and amounts), committed under `android/app/src/test/resources/fixtures/<oem>/`.
  Fixture tests run the real `collectText`-equivalent pure logic and the policies.
- OCR fixtures: recorded ML Kit `Text` output as JSON (not images) through `OcrOfferPolicy`.
- `DEVICE_COMPATIBILITY_MATRIX.md`: one row per device with the Phase 6 metrics, every
  cell labelled UNIT / EMULATOR / REAL DEVICE. Today it has exactly one REAL DEVICE row.
- Release-config tests: `minSdk`, `canTakeScreenshot`/`canPerformGestures` present,
  `Log.d` stripped, `ComplianceGate` value asserted explicitly.

## Step 8: Release gate

`RELEASE_READINESS_REPORT.md` classifies each device/config PASS / PARTIAL / BLOCKED.
"Universally verified" is never claimed. Minimum before calling Rapido auto-accept
multi-device: REAL DEVICE PASS on ≥ 3 manufacturers including one API 28–29 device and
one non-English Rapido build, each with ≥ 3 verified acceptances and 0 false acceptances.

## Deliverables status

| File | Status |
|---|---|
| UNIVERSAL_COMPATIBILITY_AUDIT.md | Done (Phase 1) |
| RAPIDO_EXECUTION_ROOT_CAUSE.md | Done (Phase 2) |
| IMPLEMENTATION_PLAN.md | Done (this file) |
| DEVICE_DIAGNOSTICS_DESIGN.md | Step 3 |
| DEVICE_COMPATIBILITY_MATRIX.md | Step 7 |
| REGRESSION_TEST_REPORT.md | After each step (baseline above) |
| RELEASE_READINESS_REPORT.md | Step 8 |

## Operational note

Installing any new build forces native auto-accept OFF (`AutoAcceptEnablePolicy`, M6/N6).
The other user must re-enable it through the Settings dialog after each install. If that
step is missed, the outcome is hypothesis 6.
