# Notification Device Validation (2026-12-12)

**Build:** debug, SHA-256 `5b97b879643b9c91758521c89302a6d506ab298ca899d351d819550f452d6a06`, installed 19:20:45 with `adb install -r`.
**Device:** moto g57 power (Android 17). Test mode ON, real actions false, production auto-accept false, compliance gate OFF.
**No real platform tap was sent:** 0 `accept-dispatch` lines. Claude made no screen input at all in this validation, because the phone was in live use.
The capture window was short (19:20–19:26) because the user asked to push. One genuine eligible offer arrived in it.

| Check | Result | Evidence | Label |
|---|---|---|---|
| POST_NOTIFICATIONS / app-op | **PASS**: granted, default allow | `dumpsys package`, `cmd appops` | REAL DEVICE |
| Channel `shyblack_eligible` | **PASS**: importance 4 (HIGH), not blocked or deleted | `dumpsys notification` | REAL DEVICE |
| Monitoring after update | **PASS**: MY_PACKAGE_REPLACED → service restored, FGS foreground | `notif_device_capture.txt`, `dumpsys activity services` | REAL DEVICE |
| Genuine eligible offer notified (test mode ON) | **PASS**: Rapido ₹74.00 at 19:23:46.963 → `notify-eligible … status=posted notificationId=697813 recordedOnOffer=true testMode=true`; system `notification_enqueue` at 19:23:46.988 (channel `shyblack_eligible`, `ONLY_ALERT_ONCE|AUTO_CANCEL`, `actions=1`) | `logs/notif_device_capture.txt` | REAL DEVICE |
| One notification per unique offer | **PASS (1/1)**: 1 eligible unique offer → 1 notification. Duplicate frames (`duplicate=true`, 4 lines) and ignored/rejected offers → 0 notifications | same | REAL DEVICE (small sample) |
| Correct platform and fare | **PASS**: rapido / 7400 paise in the log, the system record and the DB row | same + DB | REAL DEVICE |
| Eligibility / block reason | **PASS**: `eligibility=eligible`; action `simulated_not_executed:blocked_by_compliance_gate` | same | REAL DEVICE |
| Delivered while ShyBlack was backgrounded | **PASS**: foreground app at post time was `org.videolan.vlc` | event log `wm_set_resumed_activity` | REAL DEVICE |
| Notification status reaches history | **PASS**: Flutter DB row `notification_status=posted`, `acceptance_state=actionSimulated` | DB copy (schema v7) | REAL DEVICE |
| Tapping the body opens ShyBlack → History | **NOT VERIFIED on device**. The user cleared the notification ("clear all", `notification_canceled` reason 3 at 19:25:28). The ShyBlack start at 19:24:05 was not a notification click. Code path: `historyIntent` → `MainActivity.captureOpenTab` → `consumeLaunchTab` → `HomeShell` | event log | CODE + UNIT |
| "Open Rapido to accept" opens Rapido | **NOT VERIFIED on device** (not tapped). `actions=1` confirms the button was present; its target is the Rapido launch intent | event log | CODE |
| Duplicate accessibility events, no spam | **PASS** in the sample: repeated ₹31 frames → `duplicate=true`, no notify line. UNIT: `duplicateAccessibilityEventsNeverNotify` | capture + UNIT | REAL DEVICE + UNIT |
| Offer history preserved | **PASS**: user_version 6 → **7**; 62 rows before, 66 after; **0 of 62 pre-install ids missing** | DB copies before and after | REAL DEVICE |
| Settings preserved | **PASS**: test mode true, real actions false, auto-accept false, notifications on, minimum 4200 paise, pickup 2.0 km | `logs/notif_preinstall_snapshot.txt` | REAL DEVICE |
| Diagnostics | `diag_notification_count` 2 → 3 | prefs | REAL DEVICE |

## Privacy
The notification shows platform, fare, minimum and pickup km only. The `notify-eligible` log line carries ids, platform, fare and status. No addresses, rider data or screen text appear in notifications or logs. The raw `dumpsys notification` output is not committed (it lists other apps' notifications).

## Not yet verified (needs the driver, phone idle)
1. Tap a ShyBlack offer notification body → ShyBlack opens on **History**.
2. Tap **"Open <Platform> to accept"** → the ride app opens (Rapido, Uber; Ola not installed or observed).
3. More genuine offers (≥ 10) across Rapido and Uber, to confirm one-per-offer at volume.
4. The dashboard and History screens showing the new captions (UI not inspected on device).
