# Foreground and Background Test Report

Date: 2026-12-01
Device: `moto g57 power` (`ZN5224DQ2V`), Android 17 / API 37

## 1. Summary

Foreground monitoring, the foreground service, the floating control panel, process restart recovery, and manual UPI protection pause/resume were validated on the physical device.

Background offer processing could not be validated with a real offer because no offer arrived while monitoring was running. The results below separate verified behaviour from untested scenarios.

## 2. Required Scenario Matrix

| Scenario | Expected | Result |
|---|---|---|
| Foreground, fare above minimum | Eligible processing | NOT TESTED, no live offer |
| Foreground, fare equal to minimum | Eligible processing | NOT TESTED, no live offer |
| Foreground, fare below minimum | Rejected | NOT TESTED, no live offer |
| Background, fare above minimum | Eligible processing | NOT TESTED, no live offer |
| Background, fare equal to minimum | Eligible processing | NOT TESTED, no live offer |
| Background, fare below minimum | Rejected | NOT TESTED, no live offer |
| App process recreation | Safe recovery | PASS, service restored after force-stop and relaunch |
| Service restart | No duplicate processing | PASS by code inspection and restart check; live offer duplicate test NOT TESTED |
| Configuration changed | New offers use new setting | PASS, ₹35 to ₹80 changed on device and synced |
| Monitoring paused | No new offer processing | PASS for manual UPI pause; live offer test NOT TESTED |
| Monitoring resumed | Correct recovery | PASS, UPI protection cleared and monitoring resumed |
| Screen lock | Service remains alive where permitted | NOT RETESTED in this pass; V1.1 observed foreground service survival with screen off |

## 3. Device Results

| Check | Result | Evidence |
|---|---|---|
| Start monitoring | PASS | Dashboard changed to `MONITORING` |
| Foreground service started | PASS | `MonitoringForegroundService`, `isForeground=true` |
| Persistent notification | PASS | Channel `shyblack_monitoring`, `ONGOING_EVENT` |
| Floating overlay | PASS | `RUNNING`, PAUSE, STOP visible |
| Pause from overlay | PASS in V1.1; current pass not re-run | Prior device validation |
| Resume from overlay | PASS in V1.1; current pass not re-run | Prior device validation |
| Stop from overlay | PASS in V1.1; current pass not re-run | Prior device validation |
| Manual UPI protection pause | PASS | Overlay hidden, status text reported `UPI protection active` |
| Foreground service during UPI pause | PASS | Service remained foreground with one action |
| Manual UPI protection resume | PASS | Overlay returned and snackbar reported `UPI protection cleared. Monitoring resumed.` |
| Configuration restart persistence | PASS | Dashboard showed ₹80 after force-stop and relaunch |
| Accessibility after force-stop | PASS after re-enable | Android clears accessibility enablement on force-stop; it was re-enabled for the test |
| Live background offer | NOT TESTED | No offer available |
| Live duplicate event | NOT TESTED | No live offer available |

## 4. Restart Behaviour

A deliberate force-stop was used to simulate process death. Android cleared the accessibility-service enablement, as expected. After re-enabling accessibility and relaunching:

- The saved minimum was restored as ₹80.
- The monitoring foreground service was present and foreground.
- The overlay was visible.
- The dashboard reported monitoring.

This confirms recovery of persisted configuration and service start, but it does not prove duplicate-free live offer handling because no offer was processed.

## 5. Battery and Background Limits

- The app uses a foreground service for permitted background monitoring.
- Battery optimisation exemption was not granted on this device in the V1.1 pass.
- Android and OEM battery policies can stop or delay background work.
- No claim is made that the service can run indefinitely on every device.

## 6. Limitations

- Live foreground and background offer processing remains unverified until a real offer is captured for each supported app.
- Screen-lock behaviour was not re-run in this pass.
- Notification action buttons were not exercised with a live offer.
