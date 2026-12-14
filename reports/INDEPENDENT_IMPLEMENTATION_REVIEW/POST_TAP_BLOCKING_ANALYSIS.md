# Post-Tap Blocking Analysis

## Questions and answers (verified in code unless marked)

| Question | Answer | Source |
|---|---|---|
| Does confirmation run on the main thread? | **Yes.** `verifyAcceptAction` is scheduled with `handler.postDelayed` on the main looper; it calls `inspectRelevantWindows()` (full window read) every attempt; OCR (`ocrRegion`) is asynchronous but its callback and `completeVerify` run on main | `svc.verifyAcceptAction`, `svc.completeVerify` |
| Cadence | 10 fast attempts every 300 ms (`FAST_ATTEMPTS`, `FAST_RETRY_MS`), OCR on attempts 3, 6, 9 (`NODE_OCR_FIRST_ATTEMPT`, `NODE_OCR_EVERY`); late 2 s polls up to 60 s **only when no platform window is visible** | `VerificationRetryPolicy.kt` |
| Is offer detection blocked during confirmation? | **Not blocked, delayed.** Events wait in the main looper behind verification reads, OCR callbacks and the 800 ms periodic pass. Measured hand-over delays 1.5–3.3 s at 07:53:59 and 07:55:37 (REAL DEVICE, L2) | logs |
| Are incoming offers queued or dropped? | **Queued, then coalesced.** Each event replaces the pending `scheduled` capture (`removeCallbacks`), so only the newest screen state is read — an offer is not dropped while it is still on screen, but intermediate frames are | `svc.handleAccessibilityEvent` |
| Can a second offer be dispatched during verification? | **Yes, if it has a different fare.** The single-flight key is `OfferActionKey.of(platform, farePaise)`; the claim for the first offer is held until FAILED or the hold ends. A second offer with the **same fare** on the same platform is refused (`blocked_duplicate_action`) while the first claim is held | `svc` line ~2315, `ActionClaimLifecyclePolicy` |
| Can a background worker handle confirmation? | Window reads and OCR result classification are pure reads and can run on a worker; the final state write already goes through `worker.execute`. Taps must stay on main. Risk: node recycling ownership | design |

## R3 root cause — proven

₹76 at 07:55:35: verify attempts 0–9 all `UNVERIFIED`, `windows=1`, final at attempt 9 (5,567 ms).
The visible Rapido window had 11 characters (a loading/transition screen). Because a platform
window **was** visible, `nextDelayMs` returns `null` after 10 attempts — the 60 s late window is
used only when `platformWindowCount == 0`. Rapido's eventual result (in-order page or failure text)
was therefore never observed.

**Fix direction:** also use late polls when the platform window is visible but its text is neither
offer, confirmation nor failure (or below a minimum length). Keep: UNVERIFIED is never counted as
accepted; claim stays held (no re-tap).

## Same-fare collision (observation, not a proven loss)

A Rapido stack can show several orders; two orders with the same fare inside the claim hold would
make the second one refused as a duplicate. Not observed so far; add a fixture before changing the
key (any change touches duplicate-tap safety and needs approval).
