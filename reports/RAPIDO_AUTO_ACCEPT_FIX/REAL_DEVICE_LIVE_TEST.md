# Rapido Real-Device Live Test (REAL DEVICE)

Device ZN5224DQ2V, moto g57 power, Android 17. ShyBlack 1.0.14+16 release, QA-signed, APK SHA-256
`274ecf5330946afd95f3215dcaa09cf0f4abb8d7d3b9339cbb48b8cce430645e` (= HEAD build; no repaired APK exists because no code changed).
Rapido Captain `com.rapido.rider` 5.103.0 installed and running (pid present). Logs:
`reports/USB_E2E_LIVE_20261213/logs/live_logcat.txt` (07:47–08:08) and `…/run_20261213_0803/logs/live_logcat.txt` (08:08 onward).
Settings in effect (owner-saved): minimum ₹42.00, max pickup 2.5 km, auto-accept switch ON / execution BLOCKED by ComplianceGate.

## Preflight
| Item | Result |
|---|---|
| Rapido Captain installed, version | **PASS**: 5.103.0 (label verified with aapt2) |
| ShyBlack accessibility bound, FGS, overlay, notifications | **PASS** (read from `dumpsys`/appops) |
| Official Rapido Auto Accept setting | **NOT VERIFIED**: it lives inside Rapido Captain. Claude does not operate ride-app UI; the owner must check it |
| Signing / install | **PASS**: same QA certificate, `install -r` 08:08:53, hash match |

## Genuine Rapido offers (distinct cards; fare-less frames listed separately)
| # | Detected | Fare | Pickup | Decision | Notification | Highlight on Rapido Accept | Card closed after | Rapido acceptance |
|---|---|---|---|---|---|---|---|---|
| 1 | 07:51:30.911 | ₹33 | 1.2 km | IGNORED (< ₹42) | none (correct) | none (correct) | n/a | n/a |
| 2 | 07:52:30.105 | ₹113 | 0.5 km | ELIGIBLE | posted +12 ms | shown +124 ms | 4.8 s | NOT CONFIRMED |
| 3 | 07:53:06.225 | ₹58 | 1.1 km | ELIGIBLE | posted +14 ms | shown +287 ms | 7.9 s | NOT CONFIRMED |
| 4 | 07:55:44.412 | ₹71 | 1.6 km | ELIGIBLE | posted +16 ms | shown +459 ms | 5.4 s | NOT CONFIRMED |
| 5 | 07:57:28.528 | ₹108 | 1.3 km | ELIGIBLE | posted +15 ms | shown +87 ms | 6.5 s | NOT CONFIRMED |
| 6 | 07:57:41.814 | ₹67 | 1.5 km | ELIGIBLE | posted +39 ms | shown +301 ms | 6.6 s | NOT CONFIRMED |
| 7 | 08:00:24.484 | ₹115 | 0.9 km | ELIGIBLE | posted +11 ms | shown +57 ms | 3.4 s | NOT CONFIRMED |
| 8 | 08:09:12.982 | ₹139 | 2.0 km | ELIGIBLE | posted +7 ms | shown +190 ms (screenshot) | 25.4 s (timeout) | **NOT ACCEPTED** (driver in another app) |
| 9 | 08:12:08.634 | ₹91 | 2.4 km | ELIGIBLE | posted +17 ms | shown +73 ms | 25.2 s (timeout) | **NOT ACCEPTED** |
| 10 | 08:12:58.897 | ₹91 | 2.4 km | ELIGIBLE (re-offer after 50 s, new record per M7) | posted +10 ms | shown +50 ms | 5.1 s | NOT CONFIRMED (VLC in front afterwards; no Rapido in-ride screen) |
| 11 | 08:14:18.588 | ₹164 | 1.3 km | ELIGIBLE | posted +15 ms | shown | 4.7 s | NOT CONFIRMED (VLC in front afterwards) |

- Detection and decision ran on accessibility node text (`ocr=false`) for every genuine card, including in the background: ChatGPT, VLC and ShyBlack itself were in front.
- Duplicate protection: offer 8 produced 3 more frames, all `duplicate=true` (no second record or notification).
- Pickup filter: every eligible offer was within 2.5 km. No offer over the limit arrived, so the >2.5 km rejection path is **not observed live** (UNIT only).
- History: the dashboard counter (15) equals the logcat `detect` count for session 1.
- Dispatch: **0** `accept-dispatch` lines. Every eligible line reads `mode=manual decision=false gate=not_reached dispatch=not_reached` (ComplianceGate).
- Cards closing in 3–8 s could mean the driver accepted, another captain took the ride, or Rapido withdrew it. ShyBlack cannot observe a manual accept, and the owner did not report one. **No Rapido confirmation was observed.**

## Fare-less frames stored as "rejected" (findings F1/F2)
12 rows: 07:52:32, 07:52:33, 07:53:11, 07:57:32, 07:57:34, 07:57:46, 07:57:47, 08:00:27, 08:13:01, 08:13:03, 08:14:21, 08:14:22 (closing frames, OCR, no fare/no pickup) and
08:09:11, 08:09:12 (entry frames before the fare was drawn). One closing frame was correctly skipped by R1 (07:53:13, pickup matched).
No tap risk. History counts are inflated.

## Result
| Stage | Result |
|---|---|
| Rapido detection | **PASS** |
| Fare filtering | **PASS** (₹33 ignored; ₹58–₹164 eligible at ₹42 minimum) |
| Pickup filtering | **PASS** for in-limit offers; over-limit rejection NOT OBSERVED live |
| Duplicate protection | **PASS** |
| Notification | **PASS** (10/10 eligible offers, `status=posted`) |
| Manual handoff (highlight on the real Rapido Accept) | **PASS** (10/10 `indicator=shown`; screenshot 08:09) |
| Acceptance dispatch | **NOT TESTED**: blocked by ComplianceGate (no authorization) |
| Actual Rapido acceptance confirmation | **NOT CONFIRMED** |

## After the F1/F2 fix (REAL DEVICE)
`adb install -r` 08:27:47 (same QA certificate, data kept). The device APK hash equals the build (`2342ccea…`). `MY_PACKAGE_REPLACED` restored monitoring 08:27:48; accessibility bound; FGS running (`logs/apk_and_install_fix.txt`).

| Card | Fare / pickup | Closing frames | Before fix | After fix |
|---|---|---|---|---|
| 08:29:29.991 | ₹55 / 0.8 km, eligible, notified | +3.2 s, +5.2 s (no fare, no pickup) | 2 "rejected" rows | **2 × `rapido-exit-frame-skipped pickupKm=null`** |
| 08:30:33.981 | ₹134 / 1.7 km, eligible, notified | +2.5 s, +4.6 s (pickup 1.7) | skipped (R1) | skipped (R1, unchanged) |
| 08:31:54.523 | ₹136 / 1.4 km, eligible, notified | +2.9 s, +4.9 s (no fare, no pickup) | 2 "rejected" rows | **2 × skipped** |

Totals 08:27:47–08:32: 3 cards, 6 closing frames skipped, **0 fare-less rows persisted**, 0 crashes. Before the fix (07:51–08:27): 18 rows from fare-less frames.
**F1: PASS (REAL DEVICE).** **F2 (opening frames): no opening frame occurred after the install, so it is NOT OBSERVED live and PASS only at UNIT level.** Watching continues.
