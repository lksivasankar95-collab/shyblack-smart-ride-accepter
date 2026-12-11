# Final Verdict: Uber physical touch vs accessibility gesture

Date 2026-12-11. Labels: **REAL DEVICE** (logs, window dumps), **CODE**. Items marked [AOSP] are not verified on this device.

## Verdict: ROOT CAUSE LOCALISED, MECHANISM UNCONFIRMED. Live phase incomplete.

| Question | Answer | Status |
|---|---|---|
| Does ShyBlack tap the right place? | Yes. The real Match button centre, in display pixels. | **Confirmed** (screencap of indicator, `accept-target`) |
| Does Android deliver the tap to Uber? | Yes. `input_interaction` shows the Uber window receiving it 2–8 ms after dispatch (08:52, 09:20, 09:28). | **Confirmed** |
| Is it blocked by window flags, overlays, rotation or density? | No. | **Ruled out** |
| Where is it rejected? | Inside Uber's process, after delivery. | **Confirmed by elimination** |
| Why does a finger work? | A hardware touch carries no accessibility-injection marker. Most likely, Uber's views (via Android's accessibility-data-sensitive filter [AOSP]) or Uber's code reject events injected by a non-`isAccessibilityTool` service. | **Unconfirmed** (medium–high confidence) |
| Live read-only observation | 0 offers before the phone disconnected (≤ 09:47). No physical Match tap recorded. | **Incomplete** |

## Is a safe, legitimate fix possible?
**Not for making ShyBlack's tap accept Uber rides.** The two candidate mechanisms are both deliberate protections, and each route around them is out of bounds:
- Declaring `isAccessibilityTool` falsely is a bypass.
- Simulating hardware touches, using root, `input` injection, or faking device ids or pressure is a bypass.
- Retries and alternative stroke shapes would only repeat a rejected event (and would be unlimited tapping).

**Legitimate options:**
1. Treat Uber as **alert-only**: ShyBlack detects the offer, filters it, and alerts or highlights the Match button. The driver taps. This already works.
2. Keep auto-accept only where the platform accepts it. Rapido and Ola have not been tested on this device.
3. Optionally, with approval, run a controlled experiment on a **ShyBlack-owned** test view: one normal button and one `setAccessibilityDataSensitive(YES)` button. This would confirm whether Android 17 drops non-tool a11y gestures on data-sensitive views. It would confirm the mechanism on this OS, not Uber's internals.

## Separate safety fixes recommended (await approval)
1. **No-call gate:** never dispatch while a call is ringing or active.
2. **Dispatch-time freshness:**
   - At 09:36:00 the tap went out about 290 ms after the last screenshot confirmed the card.
   - By then the card was gone; the tap reached no app window.
   - Re-check the card immediately before dispatch, and abort if it is missing.

## Process state
- All 9 obsolete watcher trees, the orphaned tails and the old logcat capture were stopped (PROCESS_CLEANUP.md).
- The investigation capture and observer ended when the phone disconnected. The leftover `tail` (PID 19508) was stopped at 09:48.
- **No investigation process is running now.**
- No production code was changed in this investigation.

## Evidence (all under `reports/UBER_INPUT_INVESTIGATION/`)

**Reports**
- PROCESS_CLEANUP.md
- DEVICE_BASELINE.md
- INPUT_PATH_COMPARISON.md
- WINDOW_FLAGS_ANALYSIS.md
- LIVE_OBSERVATION.md
- ROOT_CAUSE.md

**Logs in `logs/`**
- `process_inventory_before.txt`
- `process_stop_actions.txt`
- `process_inventory_after.txt`
- `device_baseline.txt`
- `dumpsys_input_idle.txt`
- `dumpsys_a11y_idle.txt`
- `investigation_logcat.txt`
- `observe_offer.sh`

**Earlier evidence used**
- `../AUTO_ACCEPT_MISSION/logs/live_logcat.txt`
- `../AUTO_ACCEPT_MISSION/logs/tap_into_dialer_093600.txt`
- `../UBER_VISUAL_MATCH_ACCEPTANCE/logs/card_probe_082245.txt`
