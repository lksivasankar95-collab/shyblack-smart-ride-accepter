# Live Auto-Accept Device Validation Report

- Date: 2026-12-08 (IST)
- Device: moto g57 power, Android 17 / API 37, serial `ZN5224DQ2V`
- App: `com.shyblack.shyblack_smart_ride_accepter` 1.0.0 (versionCode 1)
  - APK SHA-256 `2FA760B9CED87FBBE6A4CA3BE9B8593E66F8C1FBBDBCC042C1196DD3C7290782`
  - Signer `CN=ShyBlack E2E`, cert SHA-256 `cbec742107f930552f4725dfb2876d82e8c37d92b5af7df2825a0b5c643463a6`
- Evidence: `evidence/live_auto_accept_20261208_071109/` and
  `evidence/dual_platform_20261208_081958/`

## Objective
Validate auto-accept behavior on a real device against live Uber offers, without performing any
unauthorized platform action and without claiming acceptance that the platform did not confirm.

## Safety configuration
- Production auto accept: **OFF** for the validation window (verified `checked=false` and persisted).
- Real platform actions: **BLOCKED**.
- Accessibility service: CONNECTED; monitoring: RUNNING (during detection windows).

## Real Uber offers observed
| Time | Fare | Fingerprint | Action target | Pickup | Decision | Dispatch |
|---|---|---|---|---|---|---|
| 07:11 | Rs 154.08 | `uber\|5408\|f09df79016d7ec54` | yes | null | false | not_reached |
| 07:13 | Rs 36.00 | `uber\|3600\|1f3f08b53345f32b` | yes | null | false | not_reached |
| 07:57 | Rs 56.46 | — | yes | null | false | not_reached |
| 08:04 | Rs 36.37 | — | yes | null | false | not_reached |

All four were categorized `eligible` (Bike, MATCH, Cash, 90% confidence) and recorded as
`state=acceptancePending` / **"Awaiting driver"**.

## Result
- **Acceptance result: Not attempted.**
- Dashboard ACCEPTED count: **0**.
- Diagnostics: `Last dispatch result = not_reached`, `Safety gate result = not_reached`,
  `Auto Accept outcome = PRODUCTION_OFF`.
- No accessibility click or gesture was dispatched; no platform confirmation was received.

## Root cause the decision never fires
Every detected offer had `pickupKm=null`. `AutoAcceptPolicy.evaluate` requires a valid pickup
distance (`pickupDistanceAvailable && pickupWithinLimit`), so `autoAcceptDecision=false` regardless
of the production toggle. This is fail-closed (safe) but means the current build's auto-accept cannot
reach dispatch for real Uber/Rapido offers.

## Incidental observation
During a rebuild/reinstall, the Flutter-persisted production toggle was briefly observed ON. It was
turned OFF immediately and verified to persist across a relaunch. No detection in the entire history
reached a real action (`dispatch=not_reached` for all), because pickup distance was always null.

## Verdict
**Auto-accept live validation: NOT TESTED / BLOCKED.** No acceptance was attempted, dispatched, or
confirmed. The pipeline correctly fails closed due to missing pickup distance. Do not describe any of
these offers as accepted.
