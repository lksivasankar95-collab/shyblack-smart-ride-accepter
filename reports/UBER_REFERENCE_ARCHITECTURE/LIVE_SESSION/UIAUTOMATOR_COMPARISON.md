# uiautomator comparison

| Attempt | Time | Result |
|---|---|---|
| 1 | 03:59:02.378 | **No file.** Git Bash rewrote `/sdcard/…` to a Windows-style path, so the dump was written to a wrong location and the pull failed. It still paused ShyBlack's accessibility service. Session tooling error |
| 2 | 04:03:22.277 (path fixed) | Dump saved (local, gitignored). **40 nodes, all `com.android.chrome`**: no Uber node, no Match |

## Why the dump cannot answer the question on this phone
- `uiautomator dump` serialises only the **active (focused) window**. This phone's `uiautomator` offers only `dump [--verbose] [--compressed]`; there is no all-windows option.
- Uber's card is a `NOT_FOCUSABLE` `APPLICATION_OVERLAY` window, so it is never the active window. Here Chrome was in front.

**Was Match visible in the uiautomator dump? No. But the dump could not have contained it**, so this is **not** evidence for or against the data-sensitive hypothesis. Per the task, uiautomator visibility would not have proven ShyBlack's own access anyway.

Two dumps were taken instead of one: the first produced no data. No further dumps were taken.
