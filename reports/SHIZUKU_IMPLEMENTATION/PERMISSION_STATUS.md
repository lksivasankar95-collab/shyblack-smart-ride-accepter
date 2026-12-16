# Permission Status

## ShyBlack manifest changes
| Entry | Type | Granted by | Why |
|---|---|---|---|
| `moe.shizuku.manager.permission.API_V23` (merged from the provider AAR) | `uses-permission`, defined by the Shizuku manager app | Automatically, if Shizuku is installed | Lets the Shizuku server deliver its binder |
| `rikka.shizuku.ShizukuProvider`, `exported=true`, `permission=INTERACT_ACROSS_USERS_FULL` | Provider | — | Only callers holding a signature-level permission (system / Shizuku server) can call it |
| `<queries><package moe.shizuku.privileged.api/>` | Package visibility | — | Lets the app detect whether Shizuku is installed |

No other permission was added. Specifically, `INJECT_EVENTS`, `WRITE_SECURE_SETTINGS`, `PACKAGE_USAGE_STATS`, `READ_LOGS` and `DUMP` are **not** requested; `ShizukuSafetyTest` asserts the first two.

## Shizuku authorization flow (as implemented)
1. The driver opens Settings → Shizuku (optional). Nothing is requested automatically.
2. "Allow in Shizuku" appears only in `NOT_AUTHORIZED` (or "Turn on" after a disconnect).
3. Tapping it calls `Shizuku.requestPermission(0x5B5A)`, and Shizuku's own dialog opens.
4. The result arrives through `OnRequestPermissionResultListener`, and the page re-reads status when ShyBlack resumes.
5. "Deny, don't ask again" leads to `PERMISSION_DENIED`. ShyBlack does not ask again, and the driver can allow it from the Shizuku app.
6. A revoke in the Shizuku app shows as `NOT_AUTHORIZED` on the next refresh.
7. "Turn off" is ShyBlack-side only (`user_disconnected=true`, listeners removed). The grant remains in Shizuku, and the screen says so through the state text.

## What the authorized server could do vs what ShyBlack does
`getShizukuDiagnostics.shizuku.serverPermissions` reports whether the server holds DUMP, PACKAGE_USAGE_STATS, WRITE_SECURE_SETTINGS, INJECT_EVENTS and READ_LOGS. The list exists **for transparency**: an authorized Shizuku server has that power on the phone. ShyBlack calls `checkRemotePermission` only and never uses any of them.

## Existing permission management
Unchanged: `permissionMap()`, `MonitoringCapabilityPolicy` and the Permissions page.
