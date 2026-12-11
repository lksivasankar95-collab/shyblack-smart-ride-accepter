# Process Cleanup (Phase 0)

Captured 2026-12-11 09:38 IST on the host PC. Label: **REAL DEVICE / HOST**.
Raw evidence:
- `logs/process_inventory_before.txt`: full command lines and start times.
- `logs/process_stop_actions.txt`: `taskkill` output.
- `logs/process_inventory_after.txt`: inventory after the cleanup.

## Obsolete diagnostic processes found and stopped

| PID(s) | Started | Process | Purpose | Running | Stopped |
|---|---|---|---|---|---|
| 9120 (+ children 20304, 13672, 12936) | 06:02:49 | `offer_watch.sh …/FINAL_RELEASE_LIVE_TEST/live` | Turn-1 offer watcher (dumpsys/screencap every 2 s) | yes, orphaned | yes |
| 6416 (+14032, 13336, 9528) | 06:46:52 | `offer_watch.sh …/AUTO_ACCEPT_MISSION/live` | Turn-3 offer watcher | yes, orphaned | yes |
| 18540 / 9736 | 06:46:52 | `accept_watch.sh …/AUTO_ACCEPT_MISSION` | Turn-3 accept watcher (post-tap screenshots) | yes, orphaned | yes |
| 19356 / 17856 | 07:12:20 | `accept_watch.sh` | duplicate accept watcher | yes, orphaned | yes |
| 12132 | 07:12:21 | `offer_watch_v2.sh` | duplicate offer watcher | yes, orphaned | yes |
| 5292 / 15900 | 07:47:39 | `accept_watch.sh` | duplicate accept watcher | yes, orphaned | yes |
| 5024 | 07:47:39 | `offer_watch_v2.sh` | duplicate offer watcher | yes, orphaned | yes |
| 8036 / 18732 | 08:37:11 | `accept_watch.sh` (Monitor b4fsgtqjf, expired) | accept watcher | yes, orphaned after expiry | yes |
| 16568 | 08:37:11 | `offer_watch_v2.sh` (Monitor bhjohnv5y, expired) | offer watcher | yes, orphaned after expiry | yes |
| 15924, 4084, 19252, 16004 | 06:46–08:37 | `tail -n 0 -F …/live_logcat.txt` | readers feeding the watchers above | yes | yes |
| 13684 | 09:11:27 | `tail -F` (Monitor bcp0mnome, 1.0.9 post-tap screenshots) | screenshot loop | Monitor stopped 09:37 with TaskStop; the tail was still alive | yes |
| 12504 + grep/sed | 09:11:27 | Monitor bafudnka2 (1.0.9 decision watch) | log filter | yes | yes (TaskStop + taskkill) |
| 8116 | 06:58:52 | `adb logcat … >> AUTO_ACCEPT_MISSION/logs/live_logcat.txt` (task bmb6xwjzs) | old logcat capture | yes | yes (TaskStop) |
| grep children (7340, 11480, 9256, 19552, 9200, 20080, 1632, 16672, 13432, 9996, 18164) | — | pipeline filters | — | already gone when their parents were killed | n/a |

## Probes and other leftovers
- `card_window_probe.sh` was not running. It was run once at 08:22 and finished.
- No test runner was left active.

## Deliberately left running

| PID | Process | Reason |
|---|---|---|
| 16036 | `adb … fork-server server` | ADB server, required |
| 9808, 9552, 19060 | Gradle daemon, Kotlin compile daemon, Android Studio JBR Gradle | build daemons, not diagnostics |
| on device | Uber (pid 17665), ShyBlack (pid 31720), Android system | must not be killed |

## Verification
`logs/process_inventory_after.txt`, taken at 09:38:45, shows no `offer_watch*`, `accept_watch`, `tail -F`, screenshot loop or old `adb logcat` process. Only the ADB server, the build daemons and the Claude shell that ran the inventory remain.

## New investigation processes (started after the cleanup)

| Task | Purpose |
|---|---|
| `b4axl0rcg` | one `adb logcat` capture: ShyBlack tags plus `input_interaction`, `input_cancel` and `input_focus` → `logs/investigation_logcat.txt` |
| Monitor `btycug9tg` | read-only offer observer. On each Uber offer it runs `logs/observe_offer.sh`, which records `getevent`, window flags and the a11y window list, and takes screenshots only while the card window exists. It never taps. |
