# Fix 2 — Non-blocking, Reliable Rapido Result Checking

**Evidence level: UNIT only.** Not installed; no main-thread "after" measurement exists yet.

## Execution path traced (before)

1. `executeAcceptAction` (main, `postAtFrontOfQueue`) clicks.
2. `handler.postDelayed(verifyAcceptAction, 200 ms)`.
3. `verifyAcceptAction` runs on **main**: `inspectRelevantWindows()` reads every relevant window
   with node-by-node IPC, then classification, then OCR on attempts 3, 6 and 9.
4. `completeVerify` re-posts on main every 300 ms (10 fast attempts), then 2 s late polls, but
   only when **no** platform window was visible.

Live evidence (REAL DEVICE logs, 07:14–08:00):
* A verification read took 246–456 ms of main-thread time at attempt 0.
* All attempts: n=31, p50 93 ms, p95 613 ms (includes OCR wait).
* The first attempt, scheduled at +200 ms, ran at +216 to +2,339 ms because the main looper was busy.
* Events arrived 1.5–3.3 s late during these windows.

**Conclusion:** result checking does run on the main thread that receives offer events and sends
taps. It is shared with detection, so it delays both.

## Solution

| File | Symbol | Change |
|---|---|---|
| `ShyBlackAccessibilityService.kt` | `verifyThread`/`verifyHandler` (one `HandlerThread`) | Off-main reader |
| | `verifyAcceptAction` | Now a dispatcher. Node-path (Rapido/Ola) non-OCR attempts → `readPlatformTexts` on the verify thread → `onVerificationRead` on main (string classification only) |
| | `readPlatformTexts` | Reads **only** roots whose package is the tapped platform; touches no main-thread state |
| | `verifyOnMain` | The original body, unchanged; used for OCR attempts, the Uber gesture path, and as the fallback when an off-main read fails |
| | `endIfSuperseded`, `finalizeVerification` | Explicit "superseded" ending; the final worker block was extracted with an explicit reason |
| | `destroyed` flag | **Crash guard:** no read result, retry or final record runs after `onDestroy`. `RejectedExecutionException` is caught and logged as `accept-verify-dropped` |
| `VerificationSessions.kt` (new) | `begin/status/end` | One owner per platform; the later tap wins; bounded |
| `VerificationRetryPolicy.kt` | `nextDelayMs`, `LATE_VISIBLE_WINDOW_MS`, `isNodeOcrAttempt`, `finalReason`, `REASON_TIMEOUT/SUPERSEDED` | R3 late phase; honest final reasons |

## Outcomes now recorded (distinct, none of them guessed)

| Situation | Native state | Reason | History text |
|---|---|---|---|
| Platform showed acceptance | `acceptedConfirmed` | `verify_confirmed` | App screen changed to an accepted state |
| Platform showed failure | `acceptanceFailed` | `verify_failed` | App showed a failure — not accepted |
| Check ran out of time | `acceptanceUnverified` | **`verify_timeout`** (new) | Result check timed out — acceptance not confirmed |
| Newer tap took the screen | `acceptanceUnverified` | **`verify_superseded`** (new) | Result unknown — a newer offer was tapped during the check |
| Card still showing | `acceptanceUnverified` | `verify_still_offering` | Offer still showing after the tap |
| Offer expired / no tap / blocked | unchanged existing states | existing | existing |

A timeout is never accepted. `verify_*` reasons keep the action claim (no re-tap), as before.

## Bounds and cancellation

* One thread, one in-flight read per check, at most one active check per platform; superseded
  ids capped at 16.
* Each attempt is scheduled only after the previous one completes, so there is no queue growth.
* Time limits:
  * fast phase: 10 × 300 ms;
  * a visible but inconclusive window: late re-reads every 2 s up to **20 s**;
  * no window: up to 60 s (unchanged).
* Cancellation happens when:
  * a newer tap starts on the same platform (`verify_superseded`);
  * the service is destroyed (all callbacks removed, the thread quit, results dropped).
* Correlation: every step carries `recordId`, and ownership is re-checked at each step on main.

## Tests

* `VerificationSessionsTest` (6): single check; newer tap supersedes; an older tap starting late
  never takes over; platforms are independent; idempotent begin; bounded memory.
* `RapidoVerificationTest`: **one assertion intentionally rewritten**
  (`visibleWindowEndsLatePhase` → `visibleInconclusiveWindowContinuesUpTo20s`, rationale in the
  KDoc), plus 4 new tests: still-offering/final outcomes still end; timeout is never acceptance
  (state + claim kept); only OCR attempts stay on main; the late phase is bounded (≤ 20 attempts,
  ≤ 6 OCR).
* Dart: timeout and superseded rows are explicit and not accepted.

## Remaining limitations (stated, not hidden)

* **OCR attempts (3, 6, 9, 12, 15, 18) and every Uber gesture check still read windows on main.**
  Main-thread work during a Rapido check drops from up to 10 full reads to at most 3 in the fast
  phase. It is not zero.
* The late visible-window phase adds up to about 7 attempts (2 OCR) for an UNVERIFIED tap. They
  are mostly off-main, but this is more total work than before.
* Accessibility node calls from a background thread rely on Android's per-thread interaction
  client. This is standard platform behaviour, but it has **not yet been exercised on the device**.
* No REAL DEVICE "after" numbers exist; see BEFORE_AFTER_COMPARISON.md.
