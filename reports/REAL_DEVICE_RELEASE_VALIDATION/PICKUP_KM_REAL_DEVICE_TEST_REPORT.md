# Pickup KM Real-Device Test Report

Date: 2026-12-08 (Asia/Kolkata)
Device: moto g57 power, Android 17 / API 37
Installed package: `com.shyblack.shyblack_smart_ride_accepter` versionCode `1`, versionName `1.0.0`
APK: release-signed `app-release.apk` (SHA-256 `8FE7CC321377AB0C0B85B1B89D2D735760B67C151F9D5191FF143B85E676F8A7`)

## Result: PARTIAL PASS

- Pickup setting UI and persistence on the real device: **PASS**
- Automated pickup boundary/eligibility checks: **PASS**
- On-device distance filtering through a live offer: **BLOCKED**
- On-device background detection with a live offer: **BLOCKED**

## Scenario results

| # | Scenario | Status | Evidence |
|---|---|---|---|
| A | Default pickup distance is 2 km | PASS | Settings row showed `Pickup distance 2 km`; page showed `ACTIVE PICKUP RANGE 2 km`; input value `2`. |
| B | Change pickup distance to 5 km | PASS | Tapped `5 km`, then `Apply & save`; snackbar `Pickup distance saved: 5 km. New detections use it immediately.`; page showed `ACTIVE PICKUP RANGE 5 km`; input value `5`. |
| C | Persistence across app restart | PASS | Force-stopped and relaunched the app; Settings showed `Pickup distance 5 km`; page showed `ACTIVE PICKUP RANGE 5 km`. |
| D | Boundary 4.99 / 5.00 / 5.01 km | PASS on host, BLOCKED on device | Host tests passed: 4.99 eligible, 5.00 eligible, 5.01 rejected. On-device sample path could not reach the pickup gate because ML Kit did not recognize the synthetic fare currency glyph (see below). |
| E | Background detection uses the latest saved value | BLOCKED on device; static verification PASS | Native service calls `store.loadSettings()` per detection and logs `pickupKm` / `maxPickupKm`. Accessibility was not enabled and no authorized live offer was available. |
| F | Regression on accessibility/OCR/adapter tests | PASS on host; partial on device | 111 Dart tests passed; 135 Kotlin tests passed with 0 failures; release app launches and all relevant settings/diagnostics screens render on device. |

## On-device UI evidence

Initial state, before changing:

```text
Settings -> Pickup distance
Pickup distance
2 km

Pickup distance page
ACTIVE PICKUP RANGE
2 km
EditText: 2
Default is 2 km
```

After changing to 5 km:

```text
ACTIVE PICKUP RANGE
5 km
EditText: 5
Pickup distance saved: 5 km. New detections use it immediately.
```

After force-stop and relaunch:

```text
Settings -> Pickup distance
ACTIVE PICKUP RANGE
5 km
```

After restoring the final device state to the default:

```text
ACTIVE PICKUP RANGE
2 km
Pickup distance saved: 2 km. New detections use it immediately.
```

## Boundary evidence (host, current run)

Current temporary harness run:

```text
2 km boundary: 1.99 eligible, 2.00 eligible, 2.01 rejected
5 km boundary: 4.99 eligible, 5.00 eligible, 5.01 rejected
All tests passed!
```

Log: `E:\Shy Black\pickup-final-boundaries-all.log`

The temporary harness file was deleted after the run. No test-only source remains in the working tree.

## Detection Lab and on-device OCR observation

The release app's bundled Detection Lab screens contain synthetic pickup text, for example:

```text
OLA
RIDE REQUEST
42
TOTAL FARE
Ola ride offer
Pickup 2.1 km away
Drop 6.4 km trip
ACCEPT RIDE
ShyBlack validation screen
Synthetic test data
DRIVER APP
```

```text
RAPIDO
NEW RIDE REQUEST
7 58
TOTAL FARE
Rapido ride offer
Pickup 2.1 km away
Drop 6.4 km trip
ACCEPT RIDE
ShyBlack validation screen
Synthetic test data
DRIVER APP
```

On this device, ML Kit recognized the pickup text but not the `₹` currency symbol as a currency amount. The engine therefore rejected the samples before the pickup gate:

```text
REJECTED
0% confidence - No currency-denominated fare found
```

This is fail-closed behavior, but it prevents using the bundled synthetic samples to exercise the pickup-distance boundary on this device. It is not evidence that the pickup policy failed. The boundary policy itself passed on the host harness and in the Kotlin unit tests.

## Background detection and live platform status

- Accessibility service was OFF.
- Tapping `Start monitoring` produced:

```text
Monitoring could not start
Accessibility permission is required to detect ride offers.
```

- Accessibility was not enabled because no authorized live offer was available and enabling it would not produce a testable pickup decision without a live/synthetic accessibility surface.
- The Uber Driver app was observed in the `You're offline` state. It was not put online. No real ride requests were requested, received, or accepted.
- No taps were sent to a real ride offer.
- No offer data or distances were fabricated.

## Safety flags on device

Before correction, the installed app's persisted state showed:

```text
Production auto accept: ON
Real platform actions: BLOCKED
Auto Accept outcome: PRODUCTION_DECISION_ON_ACTIONS_BLOCKED
```

The production auto-accept decision was turned OFF through the app's own Settings switch. After the change:

```text
Production auto accept: OFF
Test decision flag: OFF
Real platform actions: BLOCKED
Auto Accept outcome: PRODUCTION_OFF
```

- `realPlatformActionsAllowed` remained BLOCKED throughout.
- No real platform action was performed.
- Final app pickup setting was restored to the default `2 km`.

## Automated regression evidence

| Suite | Result | Log |
|---|---|---|
| `flutter analyze` | PASS - no issues | `E:\Shy Black\push-analyze.log` |
| `flutter test` | PASS - 111 tests | `E:\Shy Black\push-flutter-test.log` |
| `gradlew :app:testDebugUnitTest` | PASS - 135 tests, 0 failures/errors/skipped | `E:\Shy Black\postbuild-kotlin-test.log` |
| Pickup boundary harness | PASS - 2 tests covering 2 km and 5 km boundaries | `E:\Shy Black\pickup-final-boundaries-all.log` |

## Unverified on device

- Acceptance/rejection of a real offer at 4.99, 5.00, and 5.01 km.
- Background accessibility detection against a live Uber/Rapido/Ola driver offer.
- Native service pickup value read-back after app restart (the UI/SQLite persistence is confirmed; native SharedPreferences was not directly inspectable in the non-debuggable release build).
