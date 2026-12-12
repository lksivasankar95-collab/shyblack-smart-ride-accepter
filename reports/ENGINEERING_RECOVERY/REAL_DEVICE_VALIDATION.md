# Real Device Validation

Labels:
- **REAL DEVICE** = this phone, natural offers, this session;
- **REAL DEVICE (earlier)** = same phone, earlier build, earlier 2026-12-12 sessions, cited not re-run;
- **UNIT**; **NOT VERIFIED**; **BLOCKED**.

**Device:** moto g57 power, Android 17 / API 37, serial ZN5224DQ2V.
**Builds:** DEBUG, not release.
- Pre-fix: installed 09:27:30, pid 28702.
- Fixed: SHA-256 `ed137d41…b1b3`, `adb install -r` at 18:29:46 with data kept, pid 6132 (`logs/install.txt`). The owner approved the install knowing it forces production auto-accept OFF.

**Safety state, before and after (`logs/preinstall_snapshot.txt`, `logs/postinstall_snapshot.txt`):**
- test mode ON and real platform actions false, throughout;
- production auto-accept: someone turned it on during the session (~18:19, not the operator); the update forced it **OFF** (M6);
- minimum fare ₹42 (changed by someone on the phone at ~18:19, kept); max pickup 2.0 km.

**Operator actions on the phone:**
- reads (`dumpsys`, `run-as cat` of prefs and DB);
- `logcat` (ShyBlack tags only);
- one install;
- opened ShyBlack's own launcher activity for ~8 s at 18:32, then sent the HOME intent (so Flutter drains its queue).

No taps, swipes or input to any ride, payment or other app. No screenshots.

Evidence log: `logs/live_capture_redacted.txt` (ShyBlack tags only, screen text redacted). DB copies were queried on the host and **not committed** (they contain addresses).

## 1. Natural offers, this session

| Time | Build | Platform | Path | Fare | Pickup | Eligibility | Gate | Duplicate frames | In Flutter DB |
|---|---|---|---|---|---|---|---|---|---|
| 18:13:13 | pre-fix | Rapido | node | ₹179 | 1.6 | eligible | blocked | — | **no** (O1) |
| 18:14:32 | pre-fix | Rapido | node | ₹78 | 2.0 | eligible | blocked | — | no |
| 18:14:56 | pre-fix | Rapido | node | ₹31 | 1.2 | ignored | — | — | no |
| 18:17:12 | pre-fix | Rapido | node | ₹41 | 1.0 | ignored | — | — | no |
| 18:17:21 | pre-fix | Rapido | node | ₹38 | 1.5 | ignored | — | — | no |
| 18:18:32 | pre-fix | Rapido | node | ₹68 | 1.2 | eligible | blocked | — | no |
| 18:18:55 | pre-fix | **Uber** | **OCR** | ₹45.04 | 2.4 | rejected (pickup > 2.0) | — | — | no |
| 18:19:51 | pre-fix | Rapido | node | ₹135 | 7.5 | rejected (pickup) | — | — | no |
| 18:30:27 | **fixed** | Rapido | node | ₹31 | 2.3 | rejected (pickup) | — | — | **yes** |
| 18:31:05 | fixed | Rapido | node | ₹132 | 1.2 | eligible | **blocked_by_safety_gate** | **7 re-sightings to 18:31:58, all `duplicate=true`** | **yes**, `actionBlocked` |
| 18:31:30 | fixed | Rapido | node | ₹31 | 1.5 | ignored | — | 1 re-sighting, duplicate | yes (separate from the ₹31 / 2.3 km offer) |
| 18:32:23 | fixed | Rapido | node | ₹65 | 2.3 | rejected (pickup) | — | — | yes |
| 18:32:37 | fixed | Rapido | node | ₹40 | 1.5 | ignored (< ₹42) | — | — | yes |

Every eligibility decision above is consistent with the minimum fare and the 2.0 km limit in force at that moment. Fare accuracy against the screen itself is **NOT VERIFIED**: by privacy choice there are no screenshots.

## 2. Validation items

| Item | Result | Evidence |
|---|---|---|
| Accessibility service connection | **PASS** (REAL DEVICE) | Bound before and after the install; Android re-bound it after the update with no user action |
| Foreground service survival | **PASS** (REAL DEVICE) across the update | `isForeground=true`, `restart-broadcast MY_PACKAGE_REPLACED`, `service-created restart=true` |
| All-app foreground handling | **PASS (REAL DEVICE, earlier)** Chrome, WhatsApp, YouTube, Dialer, locked + screen on; Instagram **BLOCKED** (not installed). This session: launcher in front at 18:32. Not re-run with other apps (it would put apps over the driver's screen mid-shift) | `ALL_APP_BACKGROUND_IMPLEMENTATION/DEVICE_VALIDATION/FOREGROUND_APP_MATRIX.md` |
| Offer candidate detection | **PASS** (REAL DEVICE) | 13 natural offers (table) |
| OCR fallback | **PASS** for Uber (REAL DEVICE, pre-fix build, 18:18:55); not exercised on the fixed build (no Uber offer yet) | capture |
| Fare extraction | Decisions consistent; screen-level accuracy **NOT VERIFIED** | §1 |
| Pickup extraction | **PASS**: present for all 13 offers (`pair_order` on Rapido) | capture, DB |
| Eligibility accuracy | **PASS**: 13/13 consistent with thresholds | §1 |
| **Duplicate offer prevention (fixed build)** | **PASS**: ₹132 card, 8 sightings over 53 s → 1 record. **Different offers with the same fare kept apart**: ₹31 at 2.3 km and ₹31 at 1.5 km → 2 rows (native and Flutter) | capture + DB |
| Action safety gate | **PASS**: eligible offers → `blocked_by_safety_gate`; 0 `accept-dispatch` lines on either build this session | capture |
| Single-flight refusal of a second real tap | **NOT VERIFIED** (needs a real tap; not authorized) | UNIT only |
| **Database persistence (O1, fixed build)** | **PASS**: 5/5 unique offers in `offers` with state, decision code, gate result and pickup. Pre-fix: 0 of 8 | DB queries 18:24 (5 rows total) and 18:32 (10 rows) |
| Precise skip reasons (DR1) | **PASS**: new build 468 `small-ride-window`, 0 `not-visible-ride-window` (old build: 4,631) | capture |
| Dashboard counters | Derived from the DB (today: 10 rows; eligible 2 = ₹94 morning + ₹132; tap sent 1 and accepted 1 = the morning ₹94 software-verified record; `actionBlocked` adds nothing to tap sent). The **on-screen** check is **NOT VERIFIED** (no screenshot) | DB |
| Service recovery after force-stop | **PASS for truthful state (REAL DEVICE, earlier V8)**; recovery needs the user to re-enable accessibility. Not repeated: it would disable monitoring mid-shift | `V8 FORCE_STOP_REPORT.md` |
| Reboot recovery | **BLOCKED**: the phone has a PIN; recovery can only follow a genuine user unlock | — |

## 3. Notes

- In the fixed build, test-mode records go to History as "Tap blocked by safety check" (eligible) or "Not eligible". They are real detections, not taps.
- Native still holds 3 stale `pending_state_events` for the morning record `d56e844b` (record B of the ₹94 incident). They are expected to expire after 24 h ("missing" row). They were not altered.
