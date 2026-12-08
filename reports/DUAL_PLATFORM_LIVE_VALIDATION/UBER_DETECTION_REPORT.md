# Uber Detection Report

- Window: 2026-12-08 08:26:36 → 08:58:03 IST (≈31.5 min)
- Package: `com.ubercab.driver` 4.608.10001 — **online**
- Evidence: `evidence/dual_platform_20261208_081958/live_logcat.txt`,
  `uber_foreground.xml`, `history_final.xml`

## Availability
- Foreground check showed **"You're online"** (and "Unable to go offline").
- The accessibility service continuously inspected the Uber window
  (`pkg=com.ubercab.driver platform=uber` on every tick).

## Detection results (window)
- Detection events: **17**
- Unique offer fingerprints: **15**
- Duplicate notifications suppressed: **9**
- Fare range: **Rs 36.04 – Rs 163.20**
- Action target resolved: **17 / 17** (`actionTarget=true`, `action=MATCH`)
- Pickup distance available: **0 / 17** (`pickupKm=null`)

### Sample offers
| Time | Fare | Action target | Pickup | Decision | Dispatch |
|---|---|---|---|---|---|
| 08:37:13 | Rs 75.48 | yes | null | false | not_reached |
| 08:42:22 | Rs 131.69 | yes | null | false | not_reached |
| 08:44:17 | Rs 140.68 | yes | null | false | not_reached |
| 08:55:44 | Rs 36.04 | yes | null | false | not_reached |
| 08:56:32 | Rs 46.04 | yes | null | false | not_reached |

Additional real Uber offers were detected earlier in the day (07:11 Rs 154.08, 07:13 Rs 36.00,
07:57 Rs 56.46, 08:04 Rs 36.37).

## Verdict
**PASS** for live Uber offer detection: offers were recognized, fares extracted, and the accept
target was located. No acceptance was attempted (production auto accept OFF; and `pickupKm` was
always null, so the auto-accept decision stayed false).
