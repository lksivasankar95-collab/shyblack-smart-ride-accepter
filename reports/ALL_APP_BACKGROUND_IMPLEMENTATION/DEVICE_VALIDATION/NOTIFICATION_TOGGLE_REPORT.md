# V3: Notifications OFF/ON

Method: `pm revoke` / `pm grant android.permission.POST_NOTIFICATIONS`. Permission flags after restore are identical to before (`USER_SET|USER_SENSITIVE_WHEN_GRANTED|USER_SENSITIVE_WHEN_DENIED`).

| Time (UTC) | Observation | Evidence |
|---|---|---|
| 04:09:01 | revoked → **Android killed the process** (PID 10429 → 19431); it restarted by itself; FGS and a11y back within ~10 s; safety lock intact | ADB |
| 04:09:20 | pill **"PERMISSION MISSING" (amber)** | REAL-DEVICE UI (`ui/V3_pill_notif_off.png`) |
| 04:09:30 | granted | ADB |
| 04:09:43 | pill **"MONITORING" (green)** | REAL-DEVICE UI (`ui/V3_pill_notif_on.png`) |

**Does the permission affect monitoring capability?** Not for detection. The FGS kept running (`isForeground=true`) and the a11y service stayed bound. What is lost is the visible persistent notification and offer alerts. `PERMISSION_MISSING` is therefore a *policy* choice (the product requires visible monitoring and alerts), not a detection failure. No natural offer arrived in the 29 s window, so detection with notifications off was not observed directly.

**Verdict: PASS** (UI transitions). Revocation also caused a process kill and an automatic restart, which is now documented.
