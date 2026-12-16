# Phase 4: Proposed Architecture (design only; not recommended for implementation now)

This is the safest possible shape **if** the owner ever decides to add Shizuku anyway. FINAL_RECOMMENDATION.md recommends **not** building it. Nothing here has been implemented.

```
Flutter UI (Diagnostics screen: "Advanced diagnostics (Shizuku)" section, hidden when unavailable)
   │
Riverpod  shizukuStatusProvider (AsyncNotifier, read-only status + diagnostics snapshot)
   │
Kotlin Native Bridge  MethodChannel com.shyblack.ride/control
   │   new methods: getShizukuStatus, requestShizukuPermission, runShizukuDiagnostics
   │
ShizukuIntegrationManager  (K/shizuku/, optional, isolated)
   ├─ ShizukuAvailabilityPolicy  (pure, unit-tested): NOT_INSTALLED | NOT_RUNNING |
   │      UNSUPPORTED_VERSION | NOT_AUTHORIZED | READY | BINDER_DEAD
   ├─ ShizukuCommandAllowlist    (pure, unit-tested): fixed, read-only commands only
   └─ ShizukuDiagnosticsRunner   (UserService or binder wrapper, off main thread, timeout)
   │
Android System APIs (dumpsys accessibility / deviceidle / appops get / package <own pkg>)
```

## Design rules
1. **Optional and isolated.** The detection, decision and dispatch path (`ShyBlackAccessibilityService`, the `*Policy.kt` files, `DetectionStore`) must never import or call the Shizuku package. With Shizuku absent or dead, behaviour is byte-for-byte today's.
2. **Read-only allowlist.** Only fixed command strings are allowed, with no arguments from the UI:
   - `dumpsys accessibility` (filtered to the ShyBlack service line);
   - `dumpsys deviceidle whitelist` (filtered to the own package);
   - `cmd appops get <own pkg>`;
   - `dumpsys package <own pkg>` (version and permissions).
3. **Never in the allowlist:**
   - `input` or `InputManager.injectInputEvent`;
   - `screencap`, `uiautomator`;
   - `am force-stop`;
   - `pm grant` or `pm revoke`;
   - `settings put`;
   - `logcat`;
   - any command naming another package.
   Unit tests assert the allowlist exactly.
4. **No new manifest permissions** in the release build except the Shizuku provider. Better still, the whole module ships in a **debug-only source set** (`src/debug/`), in line with `OperatorControlPolicy` (debug-only operator controls).
5. **Lifecycle:**
   - `Shizuku.addBinderReceivedListener`, `addBinderDeadListener`, `addRequestPermissionResultListener`.
   - The state is exposed as `ShizukuAvailabilityPolicy` output.
   - Nothing retries in a loop, and nothing runs on the accessibility main thread.
6. **Version gate:** if the Shizuku server is a non-official build or `getVersion()` is below the minimum, the state is `UNSUPPORTED_VERSION`. Android 17 currently has only unofficial forks, so on the test phone the module would show "unsupported" by design.
7. **Privacy:** outputs are filtered to ShyBlack's own package before they reach Dart or SharedPreferences. No other app's data is stored.

## What this explicitly does not do
- It does not replace AccessibilityService for detection.
- It does not capture screens.
- It does not inject input, tap or swipe.
- It does not change ComplianceGate, `PlatformInteractionPolicy`, `DispatchAuthorizationPolicy` or `SecureAppPolicy`.
- It does not auto-enable accessibility or auto-grant permissions.

## Cheaper alternatives that cover the same needs without Shizuku
| Need | Alternative |
|---|---|
| Is the accessibility service bound or killed? | Existing `permissionMap` plus `store.recordAccessibilityConnected`. Optionally add `ApplicationExitInfo` (API 30+) for process kill reasons |
| Battery / Doze state | `PowerManager.isIgnoringBatteryOptimizations` (exists); `UsageStatsManager.getAppStandbyBucket()` for the own app |
| Field support dumps | Existing `getDeviceReport` plus USB ADB by the developer |
