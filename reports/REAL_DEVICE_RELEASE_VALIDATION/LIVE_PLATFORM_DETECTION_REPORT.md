# Live Platform Detection Report

Date: 2026-12-08 (Asia/Kolkata)
Device: moto g57 power, Android 17 / API 37
Installed app: release-signed `com.shyblack.shyblack_smart_ride_accepter` 1.0.0 (versionCode 1)

## Result: NOT TESTED

No authorized live ride offer was available during this validation. No live platform detection claim is made.

## What was checked

| Item | Observation |
|---|---|
| Ride driver packages installed | `com.ubercab.driver`, `com.olacabs.oladriver` present. Rapido captain package was not present; only the Rapido rider package was installed. |
| Uber Driver state | App opened and displayed `You're offline`. It was not put online. |
| Live offers received | None. No ride request was generated or observed. |
| Accessibility service | OFF. |
| Monitoring | Could not start: `Accessibility permission is required to detect ride offers.` |
| Real offer taps | None. |
| Auto-accept of real offers | None. |
| Fabricated offers/distances | None. |

## Why live testing was not performed

- Putting a driver account online can receive real ride requests and affect the driver's account, earnings, and acceptance metrics. That action was not explicitly authorized for this validation.
- With no live request on screen, the accessibility/OCR path has no authorized offer to evaluate.
- The bundled Detection Lab samples are synthetic and were already observed to fail currency-symbol OCR on this device; they are not a live platform test.
- Enabling accessibility and monitoring without a live offer would only show service connectivity, not pickup-distance filtering.

## Safety state

The installed app's persisted production auto-accept decision was found ON from prior app data. It was switched OFF through the app's own Settings UI. Final observed state:

```text
Production auto accept: OFF
Test decision flag: OFF
Real platform actions: BLOCKED
Auto Accept outcome: PRODUCTION_OFF
```

- `realPlatformActionsAllowed` remained BLOCKED.
- No production acceptance was enabled.
- No real platform action was dispatched.

## What is required to complete this phase

1. Explicit authorization to use a driver account for live testing.
2. A controlled live offer or a sanctioned simulator that produces a real offer screen inside a monitored driver package.
3. Enable the ShyBlack accessibility service and start monitoring.
4. Set pickup distance to 5 km, then observe 4.99 / 5.00 / 5.01 km offers and confirm the recorded decision reasons.
5. Confirm `pickupKm` and `maxPickupKm` in the diagnostics/logcat output for each offer.

Until those conditions are met, live platform detection remains **NOT TESTED**.
