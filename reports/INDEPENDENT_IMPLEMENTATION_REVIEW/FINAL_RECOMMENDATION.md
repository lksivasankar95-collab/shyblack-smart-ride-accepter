# Final Recommendation

## Verified facts

1. None of the FULL_PROJECT_AUDIT fixes is implemented; `reports/FULL_PROJECT_AUDIT/IMPLEMENTATION/`
   does not exist; `P1_node_prefetch.diff` is not applied, compiled or tested.
2. The installed build (07:50:25) = `0d05526` + diagnostics L1–L3 (uncommitted). Tests: Kotlin
   528/528, Flutter 354/354, analyze clean.
3. History drops event detail when an offer row is inserted after its native state changed
   (code-proven; ₹83 row matches the terminal case).
4. Verification stops after 5.6 s when Rapido shows a non-informative screen (code + ₹76 log).
5. Window reads on the main thread cost 50–607 ms and delay events and taps (device-measured).
6. No safety check blocked an eligible offer in the captured logs; all protections are intact.
7. No ride platform has authorized automated acceptance; the gate is ON only by the owner's
   decision of 13 Dec.

## Hypotheses (not yet proven)

* Rapido stacked cards can hide an eligible fare (R4) — needs one screenshot.
* Node prefetch will materially shorten window reads — needs device A/B.
* Entitlement verification is a meaningful part of the 56 ms pre-tap time — needs one timing line.
* Same-fare orders in one stack could collide on the single-flight key — needs a fixture.

## Recommendation

1. **Compliance:** per this review's rule, automatic acceptance is **BLOCKED** on all three
   platforms for lack of platform authorization. The compliant workflow (notification +
   highlight + manual tap) already exists — the owner decides whether to keep the switch ON.
2. **If the owner keeps it ON**, implement in this order (NEXT_IMPLEMENTATION_PROMPT.md):
   Fix 1 (History) → Fix 2 (verification window) → Fix 4 (logging) → Fix 3 (prefetch A/B) →
   Fix 6 (stacked card, after the screenshot) → Fix 5 (post-tap threading).
3. Commit or revert the L1–L3 diagnostics deliberately; do not leave them uncommitted in the
   installed build indefinitely.

Faster taps do not guarantee acceptance: Rapido's server allocates each order.
