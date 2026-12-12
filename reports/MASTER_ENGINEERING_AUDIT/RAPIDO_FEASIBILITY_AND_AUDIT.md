# Rapido: Feasibility and Audit

Packages: `com.rapido.rider` (current combined captain app, observed), `com.rapido.captain`
(legacy, never observed) — `RidePlatform.kt`.

## 1. Feasibility

| Question | Answer | Evidence |
|---|---|---|
| Technically possible on Android? | **Yes, on the tested device.** Rapido acts on an accessibility `ACTION_CLICK` of its Accept node. | REAL DEVICE: 9 node clicks, 5 accepted by Rapido (screenshots in `reports/PLATFORM_AWARE_FIXES/shots/`) |
| Official API for automated acceptance? | None found in this audit. | Web search 2026-12-12 found no Rapido captain terms on automation |
| Permitted by Rapido terms? | **Unknown.** Not found; must be checked by the owner. Treat as an external dependency and a risk to the driver's account. | — |
| Permitted by Google Play? | Autonomous Accessibility actions are prohibited for non-accessibility tools. Sideload distribution only, unless policy review says otherwise. | Google Play Accessibility API policy (answer 10964491) |
| Durable? | No guarantee. If Rapido marks its Accept view `accessibilityDataSensitive` (Android 16+) or `filterTouchesWhenObscured`, non-tool services lose the ability to act on it, as observed for Uber. | Android Developers Blog, Dec 2025 |

## 2. Real-device record (moto g57 power, API 37; 2026-12-11)

| Time | Fare / pickup | Dispatch | Rapido result (screenshots) | ShyBlack verify |
|---|---|---|---|---|
| 22:21:07 | ₹70 / 0.3 km | node, +182 ms | lost to another captain | FAILED ✓ |
| 22:21:54 | ₹103 / 0.5 km | node, +236 ms | **accepted** | UNVERIFIED ✗ (keyguard; fixed 1.0.12/13) |
| 22:32:56 | ₹150 / 1.2 km | node, +137 ms | lost to another captain | FAILED ✓ |
| 22:35:15 | ₹77 / 0.2 km | node, +150 ms | not accepted | FAILED ✓ |
| 22:35:16 | — | node, +177 ms | not accepted | FAILED ✓ |
| 22:47:24 | ₹73 / 0.2 km | node, +112 ms | **accepted** | UNVERIFIED ✗ (fixed 1.0.13) |
| 22:56:24 | ₹211 / 1.3 km | node, +206 ms | **accepted** | CONFIRMED (OCR) ✓ |
| 23:00:07 | — | node, +157 ms | **accepted** | CONFIRMED (OCR) ✓ |
| 23:08:02 | ₹50 / 1.4 km | node, +140 ms | **accepted** | CONFIRMED (OCR) ✓ |

Unique lines de-duplicated across all `reports/` and `evidence/` files. Acceptance rate 5/9 (4 lost
to faster captains: platform competition, not a tap defect). Verification: precision 3/3, 0
false CONFIRMED; recall 3/5 overall, 3/3 on ≥1.0.13. Sample size is far too small for rates.

## 3. Implementation audit

| Aspect | Status | Notes |
|---|---|---|
| Offer recognition | OK (English + Tamil keywords) | `FareExtractor.looksLikeOffer`, `RidePlatform.RAPIDO` |
| Fare | OK | base fare only, `+₹bonus` excluded (N17) |
| Pickup | **Fragile** | relies on `pair_order`: two unlabelled distances, first = pickup (`OfferEvaluator.kt:41-46`). Any layout change → unreadable → fail closed (correct, but silent to the driver) |
| Accept target | **Fragile** | found only as a node in 9/9; label must equal an English allowlist entry or the Tamil token; `text+contentDescription` concatenation risk (U4) |
| Gesture fallback | **Unexercised on Rapido** | 0 Rapido gesture dispatches anywhere |
| Verification | **Narrow** | Rapido in-order screen confirms only through OCR (a11y text never confirmed); English phrases only; API ≥30 required |
| External user failure | **Cause undetermined** | `reports/UNIVERSAL_COMPATIBILITY/RAPIDO_EXECUTION_ROOT_CAUSE.md` §5 |

## 4. Verdict

Detection PASS (1 device) · Parsing PASS (1 device, English) · Authorized execution **PASS on
1 device, unverified elsewhere** · Verification PASS on 1 device for ≥1.0.13 (n = 3) ·
Multi-device **FAIL (REPORTED)** · Terms/permission **BLOCKED (external)**.
