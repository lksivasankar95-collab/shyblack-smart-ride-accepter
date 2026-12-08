# Pickup Distance Root Cause

Prepared: 2026-12-08
Scope: Blocker 1 (pickup distance extraction). Evidence-based only; no live
auto-accept session, no real platform taps, Production Auto Accept OFF.

## Symptom

In the 30-minute dual-platform window (2026-12-08 08:26:36–08:58:03) every
detection logged:

```
pickupKm=null maxPickupKm=3.0 ...
```

48/48 detections (25 Rapido, 17 Uber, plus 6 pre-window) had `pickupKm=null`.
Automated acceptance therefore never became reachable (`decision=false`,
`gate=not_reached`, `dispatch=not_reached`).

## What was ruled out

1. **Not the configured limit.** `maxPickupKm=3.0` is the setting. A
   case-insensitive search for `pickupKm=` also matches `maxPickupKm=`; the
   observed `3.0` is the limit, not a reading.
2. **Not a 0-coercion bug.** The previous resolver returned `null` (it never
   wrote 0). The problem is upstream: no pickup distance reached the parser.
3. **Not the per-km earning rate.** Uber `dedupeKey` for the 08:27:12 offer:

   ```
   uber␟7548␟bike␟cash␟-␟-␟13 01 km␟match␟-
   ```

   `OfferIdentity` field order is
   `platform | fare | category | payment | pickupAddress | dropAddress |
   earningPerKm | action | premium`. Field 7 is `earningPerKm`
   (normalised from `₹13.01/km`). Pickup and drop fields are `-` (absent).
   Treating that `km` token as pickup would have produced a fabricated
   distance — explicitly forbidden.

## Root cause

The pickup distance is **not present in the OCR text or the accessibility
node tree that reaches the pipeline**.

- Uber is detected from OCR of a **bottom-region crop** only. Distinct crops
  observed were `Rect(0,1080 - 1080,2400)`, `Rect(0,1391 - 1080,2350)`,
  `Rect(0,1393 - 1080,2350)`, `Rect(0,1408 - 1080,2359)`, `Rect(0,1472 -
  1080,2383)`, `Rect(0,1855 - 1080,2350)`, i.e. every top edge is ≥ 1080 px.
  The successful offer read at 08:24:02 (`rawLen=268`, `cleanLen=236`,
  `label=MATCH`, `confirm=true`) contained fare, category, payment,
  per-km rate and the Match button — but no pickup/drop route summary. The
  route/pickup region is above the crop.
- Both parsers are label-anchored and therefore cannot fire:
  - `UberOrderDetectionEngine.findPickup` requires literal `pickup` followed
    within 30 chars by `<number> km`.
  - `PickupDistancePolicy.fromText` requires `pickup|pick up|pick-up` on the
    same line within 60 chars of `<number> km`.
  When neither label nor distance is in the crop, both correctly return null.
- Rapido's accessibility tree exposes no usable text either. A read-only
  `uiautomator dump` of the current `com.rapido.rider` `OrderAcceptanceActivity`
  (captain shell) returned 37 nodes / 7 text nodes:
  `Services`, `Go To`, `Searching for orders...`, `Refresh`, `0 Orders`,
  `Home`, `Orders`; **0 content-descriptions**; clickable nodes are
  `android.view.View` with empty text/desc/id; a `ComposeView` is present.
  There is no pickup distance in the node tree.

## Correct status for the observed live data

With no pickup label visible:

- `PickupDistanceStatus.DISTANCE_NOT_VISIBLE` (not `INVALID_DISTANCE`, not a
  numeric failure). `distanceKm` stays `null`.

## Why the earlier parser looked like it worked in tests

Unit fixtures contain idealised lines such as `Pickup: 7 min (0.6 km)`
(`UberOrderDetectionEngineTest`, `OcrOfferPolicyTest`). Those lines are valid
fixtures, but the live crop did not contain the analogous line, so the
fixtures did not reflect the deployed crop region. Fixtures remain useful for
parser correctness; the deployment gap is the crop/region, not the regex.

## Conclusion

Blocker 1 is **not** a mis-parse of a visible value; it is an evidence
visibility gap. The extraction contract has been made explicit and safe (see
`PICKUP_DISTANCE_IMPLEMENTATION.md`), but a live `KNOWN_DISTANCE` still
requires the pickup/route region to be captured. That capture change is not
enabled in this task because it needs controlled, detection-only live
validation.
