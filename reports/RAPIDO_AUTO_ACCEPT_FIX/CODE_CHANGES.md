# Code Changes

## Part 1: auto-accept investigation (earlier today): **no code change**
The only cause of the stopped Rapido acceptance is `ComplianceGate = false` (`8e4115e`, owner decision). It was not reverted (no
authorization). The ₹50 Rapido minimum was a hidden override the owner had removed (`3b82a0d`); ₹42 is the saved setting.

## Part 2: F1/F2 fix (owner request 2026-12-13: "fix the fare-less Rapido frames saved as rejected")
Intentional behaviour change, **Rapido only**: fare-less Rapido frames that belong to a fare-bearing card no longer become "rejected"
history rows. Uber/Ola source and behaviour: **unchanged** (every new branch requires `platform == RAPIDO`). Fare-bearing frames,
eligibility, dedupe, notifications, highlight, dispatch, ComplianceGate, database and UI: **unchanged**.

| File | Change |
|---|---|
| `android/.../accessibility/RapidoExitFramePolicy.kt` | **F1:** `isExitFrame` also matches a frame with no fare AND no pickup when a fare-bearing Rapido offer was seen within `NO_PICKUP_WINDOW_MS = 8_000` (measured from its last sighting). The pickup-known rule is unchanged (30 s, compatible pickup). **F2:** new `ENTRY_HOLD_MS = 3_000`, `shouldDefer(platform, farePaise, alreadyDeferred)`, `isEntryFrame(platform, farePaise, pickupKm, frameAtMs, nowMs, recent)` (fare-bearing Rapido offer with a compatible pickup seen at or after the frame). Shared helper `fareBearingRapido` (non-blank dedupe key = a fare was read) |
| `android/.../database/DetectionStore.kt` | New `isRapidoEntryFrame(farePaise, pickupKm, frameAt, now)`. `isRapidoExitFrame` and it share a new private `recentAndTestEntries()` (same entries as before) |
| `android/.../accessibility/ShyBlackAccessibilityService.kt` | `evaluateAndRecord` gets `deferredFrameAt: Long? = null`. After the R1 exit check, a fare-less Rapido frame is held: its signature is committed (identical repeats stay suppressed), the node is recycled, and `holdRapidoFarelessFrame` re-runs it on the worker after 3 s with `deferredFrameAt`. On release: skips the signature check and the detected/extracted counters (already counted), keeps its original detection time, re-checks monitoring/secure-app/platform as usual, and is **dropped** (`rapido-entry-frame-skipped`, duplicate-prevented counter) if `isRapidoEntryFrame`; otherwise it is **persisted exactly as before**. Logs: `rapido-fareless-frame-held`, `rapido-entry-frame-skipped`; F1 reuses `rapido-exit-frame-skipped` |
| `android/app/src/test/.../RapidoAcceptanceFixTest.kt` | One assertion changed on purpose: `exit(null, null, +2 s)` was `false` ("nothing to match on"), now `true` (F1). Added: false beyond the 8 s window |
| `android/app/src/test/.../RapidoFarelessFrameTest.kt` | **New, 9 tests**, replaying REAL DEVICE timings: live closing frames (07:57:28, 08:15:38 cards); window from last sighting; no recent card / fare-less-only / Uber entry / card seen later → not exit; readable fares and Uber/Ola never exit; pickup-known rule unchanged; only fare-less Rapido frames are held, never twice; live opening frames 08:09:11/12 dropped once ₹139 appears; an unreadable card keeps its row (no fare ever, different pickup, card before the frame, card after the hold); entry rule ignores readable fares and other platforms |

Trade-offs (stated):
- A fare-less Rapido row is persisted 3 s later than before (its stored detection time is unchanged).
- A held frame's row records `actionTarget=false`, because the node is not kept. It is never dispatchable anyway.
- A genuinely unreadable new Rapido card that appears within 8 s of the previous card's last sighting AND shows no pickup is no longer recorded. It could never be accepted or notified.
