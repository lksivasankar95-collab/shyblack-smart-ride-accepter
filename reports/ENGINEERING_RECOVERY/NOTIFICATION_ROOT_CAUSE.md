# Notification Root Cause: "Ride offer notifications are missing"

**Date:** 2026-12-12. **Device:** moto g57 power, Android 17. **Base commit:** `8e4115e`.
**Verdict: ROOT-CAUSED and FIXED.** Notifications were lost at the **notification decision** stage. `AutoAcceptPolicy.shouldNotifyEligible` returned `false` whenever **test mode** was ON, and test mode has been ON since about 09:00 (owner order: "keep Test Mode ON"). So no eligible offer produced a notification. Android, the channel and the permission were all healthy; `NotificationManager` was simply never called.

## Pipeline trace (base build `8e4115e`)

| # | Stage | Code | State on the device before the fix | Lost here? |
|---|---|---|---|---|
| 1 | Genuine offer detection | `ShyBlackAccessibilityService` (events + 800 ms tick, OCR fallback) | Working: dozens of `detect` lines per hour (REAL DEVICE) | No |
| 2 | Eligibility decision | `OfferEvaluator` → `eligibility=eligible` | Working: 31 eligible offers stored after 08:50 (DB) | No |
| 3 | Persistence | `DetectionStore.addPending` → Flutter `offers` | Working: 62 rows | No |
| 4 | **Notification decision** | `AutoAcceptPolicy.shouldNotifyEligible(…, testMode, …) = !testMode && …` | `auto_accept_test_mode=true`, so this was **always false** | **YES (root cause)** |
| 5 | Channel | `shyblack_eligible`, IMPORTANCE_HIGH | `mImportance=4`, not blocked (`dumpsys notification`) | No |
| 6 | Permission / runtime | `POST_NOTIFICATIONS` | `granted=true`; app notification importance DEFAULT, `userSet=true`; app-op default allow | No |
| 7 | Delivery | `NotificationManagerCompat.notify` | Never reached after 08:50:33 | Not reached |
| 8 | ID / dedupe | `2000 + currentTimeMillis % 100000` | **Secondary defect**: a time-based id would stack duplicates instead of replacing them | Latent |
| 9 | Service state | Foreground service `shyblack_monitoring`, a11y bound | Running and foreground (`isForeground=true`) | No |
| 10 | Flutter/native bridge | EventChannel has no Dart listener; notifications are native-only | Not involved | No |

## Evidence (REAL DEVICE, before the fix)

- `diag_notification_count = 2`; `diag_last_notified_at = 1797045633936` = **2026-12-12 08:50:33**.
- The first test-mode result was at 09:00:22 (`auto_accept_test_results`), and test mode stayed ON afterwards.
- A read-only copy of the Flutter DB taken at 19:20 shows **31 eligible offers detected after 08:50:33**, none notified. Their states are `actionBlocked` 21 and `actionSimulated` 10 (test mode / gate), plus 1 earlier `acceptedConfirmed`.
- Channel `shyblack_eligible` has `mImportance=4`, `mBlockableSystem=false`, and is not deleted. `POST_NOTIFICATIONS: granted=true`.

Logged by `logs/notif_preinstall_snapshot.txt` plus the queries in this report. Raw `dumpsys` output is not committed because it lists other apps' notifications.

## Why test mode suppressed notifications, and why that was wrong now

The rule came from 669640d (platform-aware acceptance). Test mode was a short, synthetic E2E mode, and alerts were muted to avoid noise. Since the compliance gate went OFF (8e4115e), test mode has been the owner's normal running state. A notification is not a platform action, so muting it removed the only remaining driver workflow.

A second issue would have appeared if the `!testMode` check were simply removed. In test mode the service processes **duplicate frames** further (`accepted = testMode || persisted`). Notifying on that path would have created **notification spam** for every repeated accessibility event.

## Fix (commit in this task)

| Change | File |
|---|---|
| New pure policy `OfferNotificationPolicy`. `isCandidate(eligible, farePaise, monitoringActive, uniqueOffer)` has no test-mode input. `preflight` names the first blocking reason (settings / permission / channel). `notificationId` is stable per offer identity (dedupe key, else record id), so a re-post replaces instead of stacking | `service/OfferNotificationPolicy.kt` |
| Notify only when the offer was **newly persisted** (`uniqueOffer = persisted`). Duplicate accessibility events and re-sightings never notify | `ShyBlackAccessibilityService.kt` |
| Record the outcome on the offer (`notificationStatus`: posted / disabled_in_settings / permission_denied / channel_blocked / failed) and in diagnostics (`notificationFailedCount`, `lastNotificationFailure`). Log `notify-eligible offerId platform farePaise status notificationId`, with no addresses or screen text | `ShyBlackAccessibilityService.kt`, `DetectionStore.kt` |
| Notification content: fare, platform, minimum, pickup km; "Automatic acceptance unavailable — platform authorization required."; action **"Open <Platform> to accept"** (ride app); body opens **ShyBlack → History**; `setOnlyAlertOnce` | `NotificationHelper.kt`, `MainActivity.kt` (`consumeLaunchTab`), `home_shell.dart` |
| `AutoAcceptPolicy.shouldNotifyEligible` now delegates to the new policy. Its `testMode` parameter is replaced by `uniqueOffer` | `AutoAcceptPolicy.kt` |
| Flutter: nullable `notification_status` column (**schema v7, additive**). History shows the notification outcome; the dashboard counts notified / not delivered | `app_database.dart`, `outcome_evidence.dart`, `ride_history_page.dart`, `dashboard_stats.dart`, `dashboard_page.dart` |

**Behaviour change (intentional):** eligible offers now notify while test mode is ON. Test mode still forces simulated actions only. The compliance gate is untouched.

**Known limitation:** the status is patched onto the still-queued native record a few milliseconds after posting. If Flutter drained that record in between (only possible while ShyBlack's UI is open), History shows "Not reported" for it. The result is still in diagnostics and logcat.

## Tests (UNIT)

- `OfferNotificationPolicyTest` (7): unique-only, no test-mode input, ineligible/unmonitored never notify, preflight order, stable id ≠ the foreground-service id, status on the bridge map, exact wording.
- `AutoAcceptPolicyTest`: notify test updated (test mode no longer suppresses; duplicates do).
- `test/notification_status_test.dart` (6):
  - a v6 database with 51 offers upgrades to v7 without losing a row;
  - the status round-trips;
  - compliance-gate wording;
  - a withheld offer is never "accepted";
  - notification text;
  - dashboard counts.
- Bridge contract fixture gains `notificationStatus` (Kotlin and Dart suites). The schema test now expects v7.
