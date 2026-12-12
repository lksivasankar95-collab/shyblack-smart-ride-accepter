# Development Roadmap

Root-cause fixes before features. Each phase is one reviewable change set: run the full
Kotlin + Flutter suites before and after, review independently, then install on a device.
Complexity: S (≤1 day), M (2–4 days), L (1–2 weeks). This roadmap supersedes the step order
in `reports/UNIVERSAL_COMPATIBILITY/IMPLEMENTATION_PLAN.md`; that plan's content is folded in.

## Phase 0: External evidence and product decisions (no code)

- **Objective:** close the unknowns that code cannot.
- **Actions:**
  1. Collect the external user's History detail sheets, Diagnostics screen, device
     make/model/OS, Rapido language, whether another ride app was open, whether the overlay
     said "TAP … YOURSELF (auto-accept off)", and whether Rapido actually assigned the rides.
  2. Owner decisions: (a) restate the Uber requirement as manual-assist; (b) the Ola
     disclosure until verified; (c) a distribution channel given the Play Accessibility policy;
     (d) reviewing Rapido/Ola/Uber terms.
- **Risks:** user unavailable. **Done when:** answers recorded in the known-issues register.
- **Complexity:** S.

## Phase 1: Truthful UI and state integrity (Flutter only)

- **Objective:** the screen never misstates what happened.
- **Modules:** `ride_offer.dart`, `dashboard_stats.dart`, `dashboard_page.dart`, `ride_history_page.dart`, `monitoring_page.dart`, `sqlite_ride_offer_repository.dart`, `offers_controller.dart`, `settings_page.dart` (copy only).
- **Changes:** fix L5–L8 (labels, counters Detected / Fare-eligible / Approved / Dispatched / Verified, remove "Verified by Uber"); **S1**: hide the manual sheet on natively terminal rows, and stop `updateDriverConfirmation` writing `acceptance_state`; Ola disclosure; label the confidence setting as having no effect (or remove it).
- **Dependencies:** none. **Risks:** migration of existing rows' display (no schema change).
- **Tests:** Dart unit tests per state → label/counter; S1 regression; widget test for the detail sheet.
- **Done when:** a verified row reads "Accepted (verified)" and cannot be downgraded; all suites green.
- **Complexity:** S–M.

## Phase 2: Structured stage trace across the bridge (schema v6)

- **Objective:** every offer carries why it stopped where it stopped.
- **Modules:** svc `evaluateAndRecord`, `recordDispatchBlocked`, verify; `DetectionStore` (record + state event payload); `native_bridge.dart`; `detection_event.dart`; `app_database.dart` (v6 additive: pickup_km, pickup_status, pickup_source, decision, interaction_mode, dispatch_path, reason, verify_source + `offer_events`).
- **Dependencies:** Phase 1 vocabulary.
- **Risks:** migration; payload size (bounded, no text).
- **Tests:** Kotlin reason-code mapping (every existing `failed_*`); sqflite v5→v6 migration; Dart parse.
- **Done when:** the History detail shows reason, pickup and verify source for every offer, and nothing is lost when Flutter restarts.
- **Complexity:** M.

## Phase 3: Device capabilities, health and PII-free export

- **Objective:** a remote user can send one file that identifies the failing stage and device constraints.
- **Modules:** new `DeviceCapabilities.kt`; `MainActivity` (`getDeviceReport`); a11y bind/unbind tracking in svc; Diagnostics page section; share-sheet export.
- **Dependencies:** Phase 2 traces.
- **Risks:** PII leakage, guarded by a deny-list test.
- **Tests:** unit tests for capability classification PASS/PARTIAL/BLOCKED; export PII test.
- **Done when:** the export from the dev phone contains all 15 mission fields and passes the PII test.
- **Complexity:** M.

## Phase 4: Testability refactor (behaviour-preserving)

- **Objective:** make orchestration testable before changing behaviour.
- **Modules:** svc → `CaptureLayer`, pure `OfferPipeline` (decision→dispatch selection), `ActionExecutor`, `Verifier`; no policy changes.
- **Dependencies:** Phases 1–3 merged (to avoid conflicting edits).
- **Risks:** regressions in a safety-critical path. Mitigation: golden tests from recorded `detect`/dispatch decisions before and after; device re-validation.
- **Tests:** `OfferPipeline` table tests; Robolectric smoke for receiver; shared lifecycle table test (Kotlin + Dart).
- **Done when:** svc < 1 500 lines, identical decisions on golden inputs, all suites green, REAL DEVICE Rapido tap re-verified (with authorization).
- **Complexity:** L.

## Phase 5: Platform adapters + fixtures

- **Objective:** independent Rapido / Uber / Ola adapters; fixture-driven parsing and targeting.
- **Modules:** `PlatformAdapter` + three implementations reusing existing policies; debug-only a11y tree dumper (sanitised JSON); fixture loader under `src/test/resources/fixtures/`.
- **Dependencies:** Phase 4.
- **Risks:** fixtures containing PII: sanitiser + review.
- **Tests:** fixture tests per adapter; U4 label test.
- **Done when:** no `RidePlatform.UBER/RAPIDO/OLA` branches remain in common code; Uber MANUAL_ONLY and Ola UNVERIFIED are adapter properties.
- **Complexity:** M–L.

## Phase 6: Evidence-driven fixes

- **Objective:** fix what Phase 0/3 data proves on the external device.
- **Candidates:** U4 label concatenation; non-English labels/phrases from captured fixtures; pickup layout variants; S3 FAILED restricted to confirmable/new windows; S2 EXPIRED timeout state.
- **Risks:** widening allowlists. Rule: exact-match only, captured strings only, negative-word rule intact.
- **Tests:** fixture + unit per fix. **Done when:** the external device reaches VERIFIED or shows an honest BLOCKED reason.
- **Complexity:** M.

## Phase 7: Multi-device validation

- **Objective:** execute `DEVICE_COMPATIBILITY_AUDIT.md` §4.
- **Dependencies:** Phases 1–3 (diagnostics) at minimum.
- **Risks:** device access; real taps need explicit per-session authorization per device owner.
- **Done when:** exit rule met, or devices classified PARTIAL/BLOCKED with reasons.
- **Complexity:** L (calendar-bound).

## Phase 8: Release gate

- **Objective:** a release that claims only what is evidenced.
- **Changes:** release-config tests; release notes with per-platform, per-device classification; archive stale root reports (move, never delete).
- **Done when:** `RELEASE_READINESS_REPORT.md` signed off; no "universal" claim.
- **Complexity:** S.

## Order and parallelism

`0 → 1 → 2 → 3` is the critical path to diagnosing the external user (≈1–1.5 weeks).
Phase 4 can start after 3. Phases 5–6 follow 4. Phase 7 can begin with any device as soon as
Phase 3 ships.
