# Device Preflight

Session: 2026-12-08, ~20:52–20:55 +05:30
Objective: real-device end-to-end live auto-accept verification (Uber + Rapido).

## Result: DEVICE_CONNECTED (unstable)

The target device connected and the app state was read, but the USB/adb link
was intermittent and the device was in active use, so a live test could not be
authorized (see Phase 2 result in the platform reports).

## Device identity

| Field | Value |
| --- | --- |
| Serial | `ZN5224DQ2V` |
| Model | moto g57 power |
| Product / device | `mumba_gp` / `mumba` |
| Android version | 17 |
| API level | 37 |
| Transport | `transport_id:154`, later `155` (link changed → unstable) |

Connection history this session: present → `device 'ZN5224DQ2V' not found` →
reconnected (`transport_id:155`) → present. The link is not stable.

## Installed application

| Field | Value |
| --- | --- |
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| versionName | `1.0.0` |
| versionCode | `1` |
| minSdk / targetSdk | 28 / 36 |

(`com.shyblack.finance` is also installed; unrelated.)

## Persisted Production Auto Accept — verified ON

Read through the app's legitimate UI (uiautomator dump of `MainActivity`). Exact
on-screen semantic text:

```
"Production auto accept is ON. Eligible offers will be accepted automatically."
Button: "TURN OFF"
```

So `automaticAcceptanceEnabled = true` (persisted). This was **read-only**; I did
not enable it.

## Monitoring / accessibility / service

| Check | Result |
| --- | --- |
| Monitoring | **STOPPED** — UI: `STOPPED`, "Monitoring is stopped." |
| Accessibility | **OFF** — `accessibility_enabled=0`, `enabled_accessibility_services` empty; UI: "Accessibility service is off. ShyBlack cannot read offer screens until it is enabled." |
| Foreground service | **none** — `dumpsys activity services ...` returned no `MonitoringForegroundService` |
| App process (at start) | not running (`pidof` empty) |

Dashboard stats shown: 47 DETECTED, 45 ELIGIBLE, 0 ACCEPTED.

## Actions taken

- Launched `MainActivity` only to read the persisted state via its UI dump.
- No settings enabled or changed by design; no accessibility or monitoring
  started; no Uber/Rapido app opened; no offer triggered.

## Final OFF attempt

Phase 6 requires Production Auto Accept OFF. I invoked the app's own `TURN OFF`
control, but could not confirm the change: the device screen locked/disconnected
and, when online, was in active use by another app (Google Drive viewer in the
foreground). The **last confirmed state remained ON** with monitoring STOPPED.
Per the rules this is reported as **NOT_VERIFIED** for the OFF requirement, not
as success.

## Safety note

Because accessibility is OFF and monitoring is STOPPED, the app cannot read any
offer or dispatch any acceptance in this state. The persisted Production flag
should be turned OFF manually at the next opportunity.

---

# Preflight — 2026-12-09 session

Session window: 2026-12-09 ~20:14–20:23 +05:30
Objective: real-device live auto-accept verification only.
Result: **BLOCKED at preflight — authorization required before any device change.**

ADB device `ZN5224DQ2V` is present and stable throughout this session
(`adb devices -l` → `device`, `transport_id:157`; a re-check also returned
`device`). No connection drop occurred. No settings were changed; no monitoring
was started; no acceptance action was issued.

## Device identity / stability

| Field | Value |
| --- | --- |
| Serial | `ZN5224DQ2V` |
| Model | moto g57 power |
| Product / device | `mumba_gp` / `mumba` |
| Android | 17 |
| Transport | `transport_id:157` (stable across checks) |
| Battery | 82%, USB powered, `status: 2` |
| Network | Wi-Fi `Airtel_Shyblacktrader`, validated/connected |
| Current screen state | unlocked, app foreground during readout |

## Installed application

| Field | Value |
| --- | --- |
| Package | `com.shyblack.shyblack_smart_ride_accepter` |
| versionName / versionCode | `1.0.0` / `1` |
| minSdk / targetSdk | 28 / 36 |
| firstInstallTime | 2026-12-04 21:05:53 |
| lastUpdateTime | 2026-12-08 08:12:29 |
| Debuggable | **No** (`flags=0x0`, no `DEBUGGABLE`) → SharedPreferences not
  readable via `run-as`; config read through the legitimate app UI instead |

## Persisted configuration (read-only via app UI `uiautomator` dump)

| Setting | Value | Source |
| --- | --- | --- |
| Production auto accept | **ON** | Settings switch checked; banner
  "Production auto accept is ON. Eligible offers will be accepted automatically."
| Test mode | **OFF** | Diagnostics "Test mode: OFF" |
| Test decision flag | **OFF** | Diagnostics "Test decision flag: OFF" |
| Real platform actions | **ALLOWED** | Diagnostics "Real platform actions: ALLOWED"
  (in production mode this is derived from `automaticAcceptanceEnabled=true`) |
| Auto Accept outcome | `PRODUCTION_ON` | Diagnostics |
| Minimum fare | **₹30.00** | Dashboard/Settings |
| Pickup distance limit | **3 km** | Settings |
| Enabled platforms | **Rapido, Uber, Ola** | Dashboard |
| Eligible offer alerts | ON | Settings switch |
| Floating control panel | ON | Settings switch |
| Protected/UPI mode | ON, 3 protected apps | Settings |
| Monitoring intent | **STOPPED** | Dashboard "STOPPED"; Diagnostics "Monitoring intent: STOPPED" |

Note on the mandatory gate: `AutoAcceptPolicy.evaluate` requires a **known,
positive pickup distance** (`pickupWithinLimit`) for `autoAcceptDecision=true`
(`android/.../accessibility/AutoAcceptPolicy.kt:55-66`). This is relevant because
prior live evidence recorded `pickupKm=null`.

## Service / permission state

| Check | Result | Evidence |
| --- | --- | --- |
| Accessibility service | **NOT GRANTED (required)** | `settings get secure enabled_accessibility_services` → empty; `accessibility_enabled` → `0`; `dumpsys accessibility` → `Enabled services:{}`, `Bound services:{}`; UI Permissions → "Not granted"; UI Diagnostics → "DISCONNECTED" |
| Foreground / monitoring service | **NOT RUNNING** | no `com.shyblack...` process before launch; `dumpsys activity services` shows no `MonitoringForegroundService`; Diagnostics "Foreground service: NOT RUNNING", "Monitoring service: Stopped" |
| Display over other apps | **Granted (optional)** | Permissions UI "Granted"; appops `SYSTEM_ALERT_WINDOW: allow` |
| Notifications | **Granted (optional)** | Permissions UI "Granted"; `POST_NOTIFICATIONS: granted=true` |
| Battery optimisation | **Granted (optional)** | Permissions UI "Granted"; deviceidle whitelist contains the package |
| App process | Running only because this session launched `MainActivity` for readout | `ps -A` |

## Driver apps

| App | Package | Installed | Running | Version |
| --- | --- | --- | --- | --- |
| Uber Driver | `com.ubercab.driver` | Yes | Yes (pid observed) | `4.608.10001` |
| Ola Driver | `com.olacabs.oladriver` | Yes | Yes (pid observed) | `9.9.2.7.2` |
| Rapido **Captain (driver)** | `com.rapido.captain` | **NO** (`cmd package resolve-activity` → "No activity found") | N/A | — |
| Rapido Rider | `com.rapido.rider` | Yes | Yes | `5.103.0` |
| Porter Driver | `com.theporter.android.driverapp` | Yes | Not observed | — |

Consequence: a genuine **Rapido driver** offer cannot be produced on this device
because the Rapido Captain driver app is not installed. Only the Rapido rider app
is present. Uber and Ola live offers are theoretically possible.

## Historical (pre-existing) evidence — not part of this session

- Dashboard today panel: `1 DETECTED`, `1 ELIGIBLE`, `0 ACCEPTED (Verified by Uber)`.
- Diagnostics last offer pipeline: Rapido ₹50, confidence 70%, decision `eligible`,
  total 125 ms.
- Counts: eligible/ignored/rejected = 140/0/3; detected/persisted/notified =
  143/110/108; duplicates prevented = 1458.
- Last acceptance verification = `blocked_by_safety_gate`.
- Latency history: last 110 ms; p50/p95/p99 = 200/413/640 ms; max 827 ms.
- These are **historical**, not live results produced by this session, and must
  not be counted as live auto-accept confirmation.

## Preflight blockers requiring authorization

1. **Accessibility service is not granted.** It is required for any detection or
   action. Enabling it is a device-settings change → explicit authorization
   required (the task forbids silently changing device settings).
2. **Monitoring is stopped.** Starting it is required to observe live offers.
   Because Production auto accept is already **ON**, starting monitoring would
   arm automatic acceptance of whichever eligible offer arrives. This is real
   ride acceptance → explicit operator authorization required.
3. **Genuine live offers are operator-dependent.** No offer may be fabricated.
   A driver account must be online and receive real offers.
4. **Rapido driver app is absent.** Rapido live acceptance cannot be tested on
   this device unless the Rapido Captain app is installed by the owner.
5. **Mandatory pickup-distance gate.** Even with accessibility on, offers whose
   pickup distance cannot be extracted will be filtered (`pickupKm=null` →
   decision false). This will be reported, not bypassed.

## Actions taken this session

- Read device identity, package state, permissions, services, and installed apps.
- Launched `MainActivity` only to read persisted configuration through its UI.
- Navigated read-only to Settings / Diagnostics / Permissions screens.
- **No** accessibility enablement, **no** monitoring start, **no** configuration
  change, **no** acceptance tap, **no** ride accepted, **no** data cleared.

## Conclusion

Preflight is complete. Live auto-accept verification **cannot proceed** until the
operator explicitly authorizes enabling the accessibility service and starting
monitoring (which arms production auto-accept), and confirms genuine offers can
be generated. Verdict remains **BLOCKED** until then.

---

## Execution addendum — 2026-12-09 ~20:23–20:30 IST

After operator authorization, this session proceeded past preflight:

- **Accessibility enabled and verified:** `enabled_accessibility_services` set to
  `com.shyblack.shyblack_smart_ride_accepter/com.shyblack.shyblack_smart_ride_accepter.accessibility.ShyBlackAccessibilityService`,
  `accessibility_enabled=1`; `dumpsys accessibility` showed the service bound and
  in `Enabled services`.
- **Monitoring started** from the dashboard at 20:25:55 IST;
  `MonitoringForegroundService` running with `isForeground=true foregroundId=1001`.
- **Uber Driver foregrounded** for a genuine-offer attempt. Detection ran but all
  captured screens were non-offers (`len=126` → `reason=not-offer`; OCR
  `len=64` → `confirm=false fare=null offer=false` → `ocr-no-offer`).
- **Zero genuine offers** observed; zero decisions, dispatches, or confirmations.
- **Device disconnected at 20:29:42;** five disarm commands failed
  (`device 'ZN5224DQ2V' not found`) and ~60 s of polling found no device.

**Safety incident:** the device was likely left ARMED (accessibility ON,
monitoring ON, production auto accept ON, real actions ALLOWED) when the link
dropped. See `FINAL_VERDICT.md` for the manual disarm procedure. The owner was
also in active personal use (live call, then a Paytm payment); no automated taps
were issued for that reason.

Outcome: **BLOCKED** — details in `LIVE_AUTO_ACCEPT_TEST_REPORT.md`,
`ACCEPTANCE_EVENT_LOG.md`, `FAILURE_ANALYSIS.md`, `PERFORMANCE_METRICS.md`,
`FINAL_VERDICT.md`.
