# Phase 10 — Pickup Data Diagnostics

Date: 2026-12-09

## Objective

Determine why Phase 9 recorded `pickupKm=null` for a genuine eligible Uber offer, add non-destructive diagnostics, and make pickup extraction robust without ever coercing an unknown distance to zero or bypassing the pickup/fare safety gates.

## Phase 9 evidence reviewed

- Genuine Uber offer at `2026-12-09 21:27:58.453`: `₹162.17`, `farePaise=16217`, `confirm=true`, `label=MATCH`, `offer=true`.
- Detection line: `pickupKm=null`, `eligibility=eligible`, `decision=false`, `gate=not_reached`, `dispatch=not_reached`, `state=acceptancePending`.
- `dedupeKey=uber16217savercash---match-` — category `Saver`, payment `Cash`, no pickup address, no drop address, no earning-per-km value.
- The Uber offer window’s accessibility text was only `18` characters; the offer was actually detected from OCR (`rawLen=219`, `cleanLen=219`).
- The installed Phase 9 APK predated `b588f3a`, so it did not log `pickupStatus` or `pickupSource`.
- Phase 9 correctly failed safe: no acceptance decision, no dispatch, no platform action.

## Root-cause assessment

The Phase 9 OCR text did not contain a parseable pickup label/distance pair, and the installed APK had no pickup diagnostics. The likely formats are:

1. The card rendered pickup/drop as unlabelled time/distance rows, for example `3 min (0.4 km)` and `18 min (8.1 km)`.
2. The accessibility tree exposed almost no text, so OCR was authoritative.
3. The old parser only looked for the literal word `pickup` within the same line as a distance.

This produced `DISTANCE_NOT_VISIBLE`/`null`, which correctly blocked auto acceptance.

## New diagnostics

Detection log now emits:

- `offerId` — the persisted `DetectionRecord.id`
- `pickupKm`
- `pickupStatus` — `KNOWN_DISTANCE`, `DISTANCE_NOT_VISIBLE`, `EXTRACTION_FAILED`, `INVALID_DISTANCE`, or `NOT_REQUIRED`
- `pickupDiagnostic` — `VALID_DISTANCE`, `DISTANCE_UNAVAILABLE`, `PARSE_FAILED`, or `NOT_REQUIRED`
- `pickupSource` — `extracted`, `text`, `away`, `pair_order`, or `none`
- `pickupRawText` — bounded, whitespace-collapsed snippet around the matched pickup row (max 120 chars)
- `pickupParseError` — e.g. `no_pickup_signal`, `pickup_label_without_distance`, `ambiguous_pickup_distance`, `non_positive_distance`
- `decisionReason` — also retained as `reason`

Acceptance logs now include `offerId` for dispatch and verification:

- `accept-dispatch offerId=... action=... path=node|gesture`
- `accept-verify offerId=... confirmed=... stillShowing=... state=... verifyMs=...`

## Parser behavior

Resolution order:

1. Platform-extracted pickup field (when present), with per-km rate rejection.
2. Same-line explicit `Pickup` label plus distance.
3. Line-aware label association (same line before/after, or the previous label-only line).
4. `away` cue (for example `3 min (0.4 km) away`).
5. Uber-only unlabeled pair inference: first non-rate, non-drop/trip distance; explicit drop/trip rows are excluded.
6. Fail-safe statuses when no trustworthy pickup distance exists.

Safety invariants preserved:

- Never coerce missing pickup distance to `0`.
- Never reuse the drop/trip distance as pickup.
- Never treat `₹13.01/km` or `13.01 km / km` as pickup distance.
- Never make an automatic acceptance decision without a validated positive pickup distance.
- `pickupRawText` is diagnostic only and is not used to expand the pickup radius.

## Test coverage

`PickupDistancePolicyTest`: 24 tests, all passing.

New coverage:

- Unlabeled Uber pair order (`3 min (0.4 km)` / `18 min (8.1 km)` → `0.4 km`, `pair_order`)
- Unlabeled inference disabled by default
- Explicit `Drop` row excluded during inference
- Drop-only pair does not become pickup
- `away` cue
- Pickup label on the previous line
- Pickup label without a distance → `EXTRACTION_FAILED` / `PARSE_FAILED`
- `NOT_REQUIRED` classification when the pickup gate is disabled
- Per-km rate never inferred as pickup
- Existing valid, invalid, missing, Tamil-unit, drop-only, and extracted-field cases

## Remaining uncertainty

The actual Phase 9 OCR string was not stored, so the exact Uber card layout is not yet proven. The new `pickupRawText` field will reveal the real format on the next authorized live detection. If the real card exposes no numeric pickup distance at all, the correct behavior remains a fail-safe block rather than a guess.

## Runtime verification status

Pending. The fresh APK is installed and the device is disarmed. A live Uber-only detection is required to confirm the new fields appear and whether the unlabeled-pair fallback produces a valid `pickupKm`.
