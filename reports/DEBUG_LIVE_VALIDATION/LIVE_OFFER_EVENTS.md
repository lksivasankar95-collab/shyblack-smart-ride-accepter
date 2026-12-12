# Live offer events

**DEBUG BUILD — NOT RELEASE.** Evidence level: **REAL DEVICE**. These are genuine Rapido offers that arrived while the owner was online, 08:48–08:50 phone time. Sources: the device database (pulled 08:53) and the native SharedPreferences queues. The logcat buffer had already rolled past these offers (it starts at 08:53:48), so per-offer native log lines are **not available** for them. Continuous capture has been running since about 08:55 (`logs/logcat_live_raw.txt`).

## 1. Offers

| # | Time | Fare | Pickup | Confidence | Eligibility | Decision code | Safety gate | Dispatch | Outcome (canonical) |
|---|---|---|---|---|---|---|---|---|---|
| 1 | 08:48:23 | unread | 1.1 km | 0.32 | rejected | fare_unreadable_or_low_confidence ("Multiple conflicting fare amounts") | not_reached | not_reached | INELIGIBLE |
| 2 | 08:48:39 | ₹43 | 1.3 km | 0.70 | ignored | fare_below_minimum | not_reached | not_reached | INELIGIBLE |
| 3 | 08:49:34 | ₹31 | 2.1 km | 0.70 | rejected | pickup_over_limit (2.10 > 2.00) | not_reached | not_reached | INELIGIBLE |
| 4 | 08:50:32 | ₹94 | 1.7 km | 0.70 | eligible | approved | allowed | real_action_dispatched | ACCEPTED_CONFIRMED (OCR verify, attempt 3, 3075 ms) |

All four offers had pickup read from `pair_order`, interaction mode `auto` and action label `CONFIRM`.

## 2. The four stages, kept separate

| Stage | Count | Basis |
|---|---|---|
| Detected | 4 | DB rows |
| Eligible (fare checks passed) | 1 | #4 |
| Tap dispatched | **2 native dispatches**, both for #4's offer (see §3); the dashboard shows 1 | `diag_auto_accept_dispatch_count=2` |
| Platform-confirmed acceptance | software verification CONFIRMED (OCR); **independent confirmation from Rapido pending** (ACCEPTANCE_VERIFICATION.md) | |

## 3. FINDING F1: a second dispatch on the same offer (open, not root-caused)

The native state-event queue still holds 3 unacknowledged events for a second record, `d56e844b…`:

| Time | State | Stage / reason | Method |
|---|---|---|---|
| 08:50:33.969 | actionAttempted | dispatch / click_started | node |
| 08:50:33.987 | actionExecuted | dispatch / click_executed | node |
| 08:50:37.233 | acceptedConfirmed | verification / verify_confirmed, OCR, attempt=3, 2704 ms | none |

Record #4 (`2e4712d9`) was executed at about 08:50:33.0, so the second click came about 1 s later. Its detection record was ingested and acknowledged, but **it is not in the Flutter DB**. Flutter's 30 s `insertIfNew` dedupe dropped it, which means it had the **same dedupe key** as #4 and was very likely the same offer. Its events stay "missing" and are kept for 24 h.

**Implications:**
- Native duplicate-dispatch suppression did not stop a second real click on the same offer within about 1 s.
- The dashboard's "Tap sent 1" under-reports the native count of 2.

The native log lines that would show which path created the second record were lost to the logcat ring buffer. **No code was changed** (mission rule). This needs a debugging-root-cause session with continuous capture.

## 4. FINDING F2: Phase 2 action method lost for pre-advanced records (data flow)

Row #4 has verification fields, but `action_method` and `acceptance_attempted_at` are **NULL**. Because the real dispatch happens before the disk write, the queued detection already carries an advanced state when Flutter inserts it. The later `actionAttempted`/`actionExecuted` events are then *ignored* as non-forward, and their detail is dropped with them. UNIT tests did not cover this ordering.
