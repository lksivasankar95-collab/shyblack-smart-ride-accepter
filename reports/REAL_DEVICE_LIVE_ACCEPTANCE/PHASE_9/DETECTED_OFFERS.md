# Phase 9 — Detected Offers

Session: 2026-12-09, device `ZN5224DQ2V`. Uber-only (Rapido Captain not installed).

## Summary

| Metric | Count |
| --- | --- |
| Distinct genuine offers observed | **1** |
| OCR `offer=true` detections (same offer re-scanned) | 8 |
| `detect` decision records | 5 |
| Fare-eligible offers (>= ₹30) | 1 |
| Offers with **known** pickup distance | **0** |
| Ineligible offers | 0 |
| Auto-accept attempts / dispatches | **0** |
| Platform-confirmed acceptances | **0** |

## Offer O-1 (Uber)

| Field | Value |
| --- | --- |
| Platform | Uber (`com.ubercab.driver`) |
| First detected | 2026-12-09 **21:27:58.453** IST |
| Re-detected | 21:27:59, 21:29:18, 21:29:19, 21:29:21, 21:29:23, 21:29:24, 21:29:27, 21:29:28 |
| Fare | **₹162.17** (`farePaise=16217`) |
| Minimum fare | ₹30.00 (`minimumPaise=3000`) |
| Action label | **MATCH** (`confirm=true`) |
| Eligibility (fare/action) | `eligible` |
| Pickup distance | **`pickupKm=null`** |
| Pickup limit | 3.0 km |
| Duplicate | false on first; true on re-detections |
| `decision` | **false** |
| Safety gate | `not_reached` |
| Dispatch | **`not_reached`** |
| Recorded state | `acceptancePending` (misleading — see note) |
| Reason string | "Fare ₹162.17 meets minimum ₹30.00" |

Raw evidence: `evidence/phase9_20261209_2111/offer_detection_evidence.log`,
`offer_212758.log`, `logcat_shyblack.txt`.

### Why it was not accepted

`AutoAcceptPolicy.evaluate` requires a known positive pickup distance
(`pickupKm != null && pickupKm > 0 && within 3 km`) before `decision` can be
true. The installed build reported `pickupKm=null`, so `decision=false` and the
action was never dispatched. This gate was **not** bypassed.

### State-labelling defect observed

The app records `acceptanceState="acceptancePending"` whenever the fare is
eligible (`eligibility == ELIGIBLE`) even when the decision is false
(`ShyBlackAccessibilityService.kt:1182`). The History screen therefore shows this
offer as **"ELIGIBLE / Awaiting driver"** although it was blocked by the pickup
gate and no action occurred. This is misleading for operators.

## Rapido

- `com.rapido.captain` is not installed (only `com.rapido.rider`), so no Rapido
  live offers could be received. Operator chose Uber-only for this session.
- A prior, out-of-session Rapido ₹150 detection (06:17 AM) remains in History;
  it is **not** part of this session.

## Non-offers correctly rejected

During the session the idle Uber map / overlay windows were classified
`reason=not-offer`, `skip=short-text`, `reason=not-visible-ride-window`, and
`ocr-no-offer` — i.e., the detector did not invent offers.
