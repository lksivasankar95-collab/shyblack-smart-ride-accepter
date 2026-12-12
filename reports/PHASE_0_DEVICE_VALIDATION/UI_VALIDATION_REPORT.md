# UI validation report

Date: 2026-12-12. Evidence level: **REAL DEVICE** where marked. Screenshot: `screenshots/s3_01_dashboard_empty.png` (ShyBlack's own screen only).

## Pre-condition check (08:38 phone time)

The owner reported that permissions were granted and monitoring started. The phone showed otherwise:

| Check | Phone reported |
|---|---|
| `enabled_accessibility_services` | `null`; service not bound |
| Overlay appop | `default` (not granted) |
| `POST_NOTIFICATIONS` | `granted=false` |
| Battery whitelist | absent |
| Foreground service | not running |
| Dashboard | **STOPPED** and "Accessibility service is off" |
| Settings | defaults (minimum ₹50, pickup 2 km, auto-accept off) |

## Results

| Screen / control | Result | Evidence |
|---|---|---|
| Dashboard renders the new cards | **PASS** (empty state) | Detected "0 below minimum • 0 rejected"; Eligible "Passed fare checks — not acceptance"; **Tap sent** "0 blocked • 0 result unknown"; Accepted "Confirmed by the ride app". No "Verified by Uber". Counts 0 = DB 0 offers |
| Dashboard reports the real a11y state | **PASS** | Banner "Accessibility service is off…" matches `settings get secure` = null |
| Monitoring screen | NOT TESTED | Monitoring not running |
| Recent offers / history rows | NOT TESTED | No offers |
| Offer detail sheet, manual confirmation controls | NOT TESTED | No offers |
| Diagnostics screen (Device compatibility, export) | NOT TESTED | See note |
| Outcomes vs logcat and DB | NOT TESTED | No offers |

**Note (operator error, recorded):** two `adb shell input tap` commands meant for ShyBlack's bottom navigation landed on the launcher, because ShyBlack was no longer in the foreground. The phone was in active use. The two resulting screenshots showed the owner's app list and were deleted unreviewed beyond identification. Afterwards a Chrome custom tab was in focus; it is unknown whether a stray tap caused that. No ride or payment app was touched. No further input was sent.

UNIT evidence (separate): `reports/PHASE_0_3_REMEDIATION/TEST_RESULTS.md`.
