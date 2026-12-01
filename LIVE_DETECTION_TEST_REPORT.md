# Live Detection Test Report

Date: 2026-12-01
Device: `moto g57 power` (`ZN5224DQ2V`), Android 17 / API 37
App: debug build, `com.shyblack.shyblack_smart_ride_accepter` `1.0.0`

## 1. Summary

Live detection was partially validated on the physical device. The accessibility service was enabled, bound, and receiving events. The Diagnostics screen reported a recent accessibility event from `com.ubercab.driver` with event type `Window content changed` and an observed event count of 3.

No real ride offer was available while monitoring was running. Therefore, the full live path from offer screen to fare extraction, decision, persistence, and eligible notification is `NOT TESTED`, not `PASS`.

A previous V1.1 observation recorded a real Rapido offer before monitoring started (`₹155`), but that was not a monitored capture and is not counted here.

## 2. Implemented Detection Changes

- Foreground package is read from the accessibility event.
- Only Rapido, Uber, and Ola packages are accepted when enabled.
- Event types are limited to `TYPE_WINDOW_STATE_CHANGED` and `TYPE_WINDOW_CONTENT_CHANGED`.
- Offer screen check:
  - strong offer keywords, or
  - currency signal plus Accept/Match control, or
  - multiple offer indicators plus control.
- Negative and expired signals reject before fare evaluation.
- Fare extraction uses exact paise.
- Missing or ambiguous fare never becomes eligible.
- Fingerprint deduplication prevents repeated processing of the same screen.
- Capture retries up to 3 attempts at 350 ms.
- Accessibility event diagnostics are throttled to 1 second.
- Service errors are written to the diagnostics store.

## 3. State Distinctions

The app now distinguishes:

| State | Meaning |
|---|---|
| `SERVICE_STOPPED` / `STOPPED` | Monitoring is not running |
| `SERVICE_STARTING` / `STARTING` | Service is starting |
| `SERVICE_RUNNING` / `RUNNING` | Service is running; does not imply an offer |
| `OFFER_DETECTED` | Offer-like screen observed |
| `FARE_EXTRACTED` | Fare text parsed |
| `FARE_VALIDATED` | Fare passed safety checks |
| `ELIGIBLE` | Fare meets the minimum |
| `REJECTED` | Fare or screen failed checks |
| `UNKNOWN` | Fare or offer could not be determined |
| `ACCEPTANCE_PENDING` | Eligible offer is awaiting driver action |
| `ACCEPTED_CONFIRMED` | Driver reported acceptance in the ride app |
| `ACCEPTANCE_FAILED` | Driver reported the offer was not accepted |
| `DRIVER_ACTION_REQUIRED` | Eligible offer requires manual acceptance in the ride app |

Only driver-confirmed action can produce `ACCEPTED_CONFIRMED`.

## 4. Device Evidence

| Check | Result | Evidence |
|---|---|---|
| Accessibility service enabled | PASS | Secure setting contains the ShyBlack service component |
| Accessibility service bound | PASS | `dumpsys accessibility` shows the bound service |
| Monitoring start | PASS | Dashboard showed `MONITORING`; foreground service started |
| Foreground service | PASS | `isForeground=true`, notification channel `shyblack_monitoring` |
| Floating control panel | PASS | Visible with `RUNNING`, PAUSE, STOP |
| Accessibility events received | PASS | Diagnostics showed `com.ubercab.driver`, `Window content changed`, 3 events |
| Live offer screen detected | NOT TESTED | No live offer arrived |
| Live fare extracted | NOT TESTED | No live offer arrived |
| Live eligible notification | NOT TESTED | No live offer arrived |
| Live below-minimum rejection | NOT TESTED | No live offer arrived |
| Live Rapido offer | NOT TESTED | No offer available |
| Live Uber offer | NOT TESTED | No offer available |
| Live Ola offer | NOT TESTED | No offer available |

## 5. Automated Detection Tests

Dart:

- Currency plus Accept fallback is recognised.
- Decimal fares keep exact paise.
- Expired screens are rejected.
- Promotional, cashback, wallet, and per-kilometre amounts are rejected.
- Missing and ambiguous fares are rejected.
- Tamil offer text is parsed by the same engine.

Kotlin:

- Currency plus Accept fallback is recognised.
- Decimal fares keep exact paise.
- Paise decision boundaries are exact.
- Platform package mapping is covered.
- Invalid and low-confidence values are rejected.

Result: all Dart and Kotlin tests pass.

## 6. Detection Limitations

- Accessibility text depends on the ride app exposing text nodes. Flutter or custom-rendered ride-app screens may expose little or no text.
- If a ride app changes its wording, offer detection may fail closed until the parser is updated.
- A live offer must be tested with each ride app on the target device before claiming production readiness.
- The V1.1 run was blocked by a Rapido low-wallet state. The current pass had no live offer available.
