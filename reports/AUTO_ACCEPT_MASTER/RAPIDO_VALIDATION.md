# Rapido Validation

REAL DEVICE (ZN5224DQ2V, Rapido Captain live). Build `e0a472fc…` installed with `adb install -r` at 20:34:55. Claude sent **0 taps**. Evidence: `logs/device_offers.txt`, `logs/*_snapshot.txt`.

| Check | Result | Evidence |
|---|---|---|
| Upgrade kept data/settings | PASS | offers 93 → 93, DB v7, test mode ON, real actions OFF, native auto-accept OFF, min ₹42/2.0 km unchanged |
| Monitoring restored after upgrade | PASS | `restart-broadcast MY_PACKAGE_REPLACED status=running`, FGS foreground, a11y enabled |
| Genuine offers detected (4 unique) | PASS | 20:38:43 ₹142/1.8 km, 20:38:58 ₹31, 20:40:19 ₹40, 20:40:27 ₹40 |
| Shared eligibility with Rapido limits (₹50/2.0 km) | PASS | ₹142 eligible; ₹31/₹40 ignored |
| Duplicate frame blocked | PASS | 20:40:21 `duplicate=true` |
| Accept target identified (single node) | PASS | `rapido-target result=selected … clickable=true bounds=174,650,1038,749` |
| Execution authorization | BLOCKED (by design) | `accept-simulated … simulated_not_executed:blocked_by_compliance_gate`; `accept-dispatch` = 0 |
| Notification for eligible offer | PASS | `notify-eligible … status=posted` |
| Rapido auto-accept switch editable on device | NOT VERIFIED | Needs the owner to use the Settings screen. Claude does not tap the live phone (in active use with Rapido). UNIT/widget: PASS |
| ON/OFF survives app restart on device | NOT VERIFIED | Same reason. UNIT (SQLite reopen): PASS |
| Actual acceptance independently confirmed | BLOCKED | No authorized execution path |

> **Superseded 2026-12-12:** per-platform auto-accept flags were removed at the owner's request. See `CORRECTION_ORIGINAL_FLAG.md`.
