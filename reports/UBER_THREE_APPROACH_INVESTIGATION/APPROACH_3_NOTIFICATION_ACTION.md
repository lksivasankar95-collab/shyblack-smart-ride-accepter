# Approach 3: Uber-provided notification action

## Evidence (REAL DEVICE, read-only)
| Source | Finding |
|---|---|
| `dumpsys notification --noredact` at 04:19:54 (Uber online) | One Uber notification: id 627, channel `normal_priority`, flags `ONGOING_EVENT\|NO_CLEAR\|FOREGROUND_SERVICE\|SILENT`, no category, **no actions** (the "you're online" service notice) |
| `dumpsys usagestats`, 03:55–04:10, during the live offers at 03:59, 04:01, 04:03, 04:05, 04:06 | Each offer time has `NOTIFICATION_INTERRUPTION package=android channelId=com.android.server.wm.AlertWindowNotification - com.ubercab.driver`. This is **Android's own** "Uber is displaying over other apps" notice, posted when Uber's overlay window appears. **There is no interruption posted by `com.ubercab.driver` itself** for any offer |
| Notification archive | `mArchive=Archive (0 notifications)`; notification history disabled (`null`) |

Conclusion from evidence: Uber Driver presents incoming offers as an overlay window, not as a notification. With no offer notification there is no Accept action, and no Uber-provided PendingIntent.

No PendingIntent was invoked. No notification action was fabricated.

## Assessment
| Item | Result |
|---|---|
| Technical feasibility | **None.** No Uber notification with an accept action exists during offers |
| Platform permission | n/a. Even if one existed, Uber documents no third-party use of it |
| Required access | Uber publishing an accept action, and permitting third-party apps to use it |
| Implementation requirements | n/a |
| Test method | Read-only notification dump while online, plus the system usage-event log covering the live offers |
| Failure reason | No Uber-provided acceptance notification action exists |
| Limitation | Offers were observed with the screen on and Uber in the background (Chrome in front). Behaviour with the **screen locked** (a full-screen-intent notification is possible) was not observed |

## Verdict: **BLOCKED**
