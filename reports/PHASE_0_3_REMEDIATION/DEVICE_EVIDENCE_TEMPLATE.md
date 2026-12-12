# Second-device evidence procedure (Phase 0)

**Status: BLOCKED.** The second user's phone is not available to this session. On 2026-12-12, `adb devices` listed no device at all, not even the developer's moto g57. No second-device result is claimed anywhere in this package.

This template defines exactly what to collect, so the next run can settle the "2 detected, 2 eligible, 0 accepted" report. It uses only the privacy-safe export built in Phase 3.

## A. Rules

- Do **not** collect account credentials, phone numbers, customer or driver names, exact pickup or drop addresses, or account ids.
- Screenshots: only of ShyBlack's own screens (History detail sheet, Diagnostics). Never of the ride app's offer card if it shows names or addresses. If a ride-app screenshot is unavoidable, crop to the button area.
- Real acceptance taps happen only with the device owner's explicit permission for that session (CLAUDE.md rule 7). A detection-only run is enough for most of the questions below.
- Label every result **REAL DEVICE** and attach the export file. Without the file, the result is unverified.

## B. Install

1. Install the build that contains Phase 0–3 (version noted in the export as `appVersionName`).
2. Grant Accessibility, overlay and notifications as usual. Do not change the user's minimum fare (₹30), pickup limit (2 km) or confidence (60 %).

## C. Run

1. Start monitoring. Leave the Rapido driver app online for at least 3 offers.
2. Do not use other ride apps at the same time. If they are open, note which.
3. After each offer, note what Rapido did: assigned, expired or nothing.

## D. Collect (fill one row per offer)

| # | Time (to the minute) | Outcome in History (label) | "What happened" | "Auto-accept decision" | "Pickup distance" | Tap method | Verification | Rapido assigned the ride? (Y/N/unknown) |
|---|---|---|---|---|---|---|---|---|
| 1 | | | | | | | | |
| 2 | | | | | | | | |
| 3 | | | | | | | | |

Then on **Diagnostics → Export redacted diagnostics → Share**, save the JSON as `evidence/second_device/diagnostics_<date>.json`.

## E. Device facts (taken from the export; do not retype by hand)

`device.manufacturer`, `device.model`, `device.androidRelease`, `device.sdkInt`, `device.fontScale`, `device.densityDpi`, `device.accessibilityEnabled`, `device.accessibilityConnected`, `device.backgroundRestricted`, `device.standbyBucket`, `device.batteryOptimizationIgnored`, `device.productionAutoAcceptEnabled`, `platforms[rapido].appVersion`.

Also record by hand: the Rapido app language (English / Hindi / Tamil / other) and the phone's system language.

## F. How the answers decide the root cause

These are the ranked hypotheses from `reports/UNIVERSAL_COMPATIBILITY/RAPIDO_EXECUTION_ROOT_CAUSE.md`:

| Export / History shows | Conclusion |
|---|---|
| `decisionCode = auto_accept_off` | H5: production auto-accept is off on that phone. A settings issue, not a defect |
| `decisionCode = pickup_unreadable`, `pickupStatus = DISTANCE_NOT_VISIBLE/EXTRACTION_FAILED` | H1: pickup not read. A fail-closed by design; needs a parser fix for that layout |
| `dispatchResult = no_action_target`, `actionLabel` in a non-English script | H2 / U5: button label not recognized |
| outcome ACTION_BLOCKED, reason `failed_foreground_platform_conflict:*`, `failed_phone_call_active`, `failed_stale_*` | H3: dispatch safety gate. The reason names which one |
| outcome VERIFICATION_UNKNOWN / NOT_ACCEPTED with `actionMethod` set | H4: tap delivered; the platform did not accept or verification could not tell |
| `accessibilityConnected = false` or `backgroundRestricted = true` | OEM or background restriction |

## G. Pass criteria for closing Phase 0

- The export file exists and passes `DiagnosticsRedactor.findLeaks` (the app checks this before offering Share).
- At least 3 Rapido offers recorded, each with a non-null `decisionCode`.
- The root-cause row in F is identified from recorded codes, not inferred.
