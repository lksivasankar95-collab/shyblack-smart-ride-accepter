# Final Verdict: Industry Benchmark & Platform-Aware Architecture

Date 2026-12-11. Device: moto g57 power, Android 17 / API 37. ShyBlack 1.0.9+11.
Labels: REAL DEVICE / CODE / *(docs)* / *(press)*.

## What competitors actually demonstrate
- **Verifiable:** only Jeeny Auto-Clicker's source.
  - It reads accessibility nodes and clicks with `ACTION_CLICK`, on an app that exposes them (Jeeny, not Uber, Rapido or Ola).
  - Its extra "1 ms stroke" is an evasion of touch validation and is excluded.
- **Claims only:** RideClicker, Muver, Maxymo.
  - RideClicker's Uber testimonial sits under the site's own note "Sample feedback … Real reviews to be added".
  - Maxymo needs manually configured fixed tap locations.
- **Unknown:** Auto Ride Accepter and Driver Accept. Their Play pages returned only titles.
- **No competitor provides evidence of legitimate automated acceptance on Uber**, or addresses Android 16/17 accessibility-sensitivity rules.

## Platform classification (Phase 6)

| Platform | Classification | Shipping workflow |
|---|---|---|
| **Uber** | **3. Blocked by Android/platform restrictions.** 4 (official integration) would be the only route. | **Manual confirmation:** detect → filter → green highlight on the real Match → alert → driver taps → verify |
| **Rapido** | **5. Insufficient evidence.** It exposes a11y text, so a supported interaction *may* work. | Manual by default; AUTO only after a confirmed live acceptance |
| **Ola** | **5. Insufficient evidence.** No offers observed. | Manual by default |

## Phase 5 live validation status

| Check | Uber | Rapido | Ola |
|---|---|---|---|
| Detection | PASS | PASS (1 offer) | no data |
| Fare / distance | PASS (4/4 checked against screenshots); some first-frame pickups unreadable, fail-closed | UNIT only | UNIT only |
| Button bounds / green target | PASS | not implemented / unverified | not implemented / unverified |
| Platform identification | PASS | PASS | no data |
| No notification acceptance | PASS | PASS (CODE) | PASS (CODE) |
| Duplicate protection | PASS | UNIT | UNIT |
| Expiration handling | PASS (21:27 cancel) | UNIT | UNIT |
| Phone-call safety | **FAIL** (no gate; 09:36 dispatch during a call reached no window) | same gap | same gap |
| Manual acceptance result | driver-reported, not captured | not tested | not tested |
| Automatic acceptance | **BLOCKED (0/11)** | not tested | not tested |

- The Phase 5 log-only capture has run since 21:31 (`logs/phase5_logcat.txt`, task `b28uqe99i`). No new offer had arrived by 21:33.
- **No platform has an independently confirmed accepted ride from ShyBlack. Overall SUCCESS: none.**

## What is technically achievable on this Android 17 device
1. A correct, safe **manual-confirmation workflow for all three platforms**: detection, fare/pickup filtering, a green highlight on the real button, an alert, and verified history. Uber's parts of this are already proven live.
2. **Safety fixes:** a call-state gate and dispatch-time re-confirmation.
3. **Per-platform interaction mode,** so Uber stops receiving futile taps.
4. **Possibly** genuine automated acceptance on **Rapido** (and maybe Ola) through `ACTION_CLICK` on exposed nodes. This must be proven on a genuine offer and independently confirmed.
5. **Not achievable legitimately:** automated acceptance on Uber.

## Caveats
- On Android 17, turning on Advanced Protection revokes accessibility access for non-tool apps, ShyBlack included *(press)*. It is currently off on this device.
- Using automation may conflict with each platform's terms (all competitors carry such disclaimers). That decision is the driver's.

## Code changes
None in this phase (research and read-only audit). The roadmap in IMPLEMENTATION_ROADMAP.md awaits approval.

## Reports in `reports/INDUSTRY_BENCHMARK/`
- ROOT_CAUSE.md
- COMPETITOR_COMPARISON.md
- ANDROID_INPUT_RESEARCH.md
- SHYBLACK_ARCHITECTURE_GAP.md
- UBER_FINDINGS.md
- RAPIDO_FINDINGS.md
- OLA_FINDINGS.md
- RECOMMENDED_ARCHITECTURE.md
- IMPLEMENTATION_ROADMAP.md
- FINAL_VERDICT.md

Logs are in `logs/`.
