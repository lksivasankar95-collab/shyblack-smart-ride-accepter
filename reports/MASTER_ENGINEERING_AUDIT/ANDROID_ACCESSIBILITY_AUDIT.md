# Android Accessibility Audit

`svc` = `ShyBlackAccessibilityService.kt`. All REAL DEVICE results are from one phone
(moto g57 power, Android 17 / API 37).

## 1. Service configuration

| Setting | Value | Assessment |
|---|---|---|
| Event types | window state/content/windows changed, scrolled, clicked | adequate |
| Flags | `flagIncludeNotImportantViews`, `flagReportViewIds`, `flagRetrieveInteractiveWindows` | required for overlay cards; correct |
| `canPerformGestures`, `canTakeScreenshot` | true | screenshot needs API 30 |
| `isAccessibilityTool` | absent | **correct**: the app is not an accessibility tool; declaring it would be a policy violation |
| `packageNames` | `null` at runtime (svc:447) | receives every app's events; filtered in-process. Justified in code by overlays from SDK packages. Cost: CPU/battery and a broader privacy surface |
| `notificationTimeout` | 0 | lowest latency |
| Description / disclosure | rewritten (B1 fixed) | Play still requires a separate prominent in-app disclosure |

## 2. Findings by topic (mission §6A)

| Topic | Implementation | Status | Risk on other devices |
|---|---|---|---|
| Node discovery | Recursive `collectText` (depth 48, 6 000 chars), label on node or clickable ancestor ≤3 levels (svc:3445-3500) | OK on Rapido (9/9) | Larger font scale or a different Rapido build can push text beyond limits or change ancestry |
| Label matching | `ActionLabelPolicy.labelFor` exact allowlist (M3) on `"$text $description"` (svc:3457) | **Defect U4 (CODE)**: a node whose text and description are both "Accept" becomes "accept accept" and is rejected. Needs a UNIT test to confirm | Language: English + one Tamil token only |
| Node refresh / stale refs | `refresh()` + visible/enabled/clickable + label re-check before click (svc:2976-3010) | Good | Slow devices: more `failed_stale_action_node`, which is safe |
| Hierarchy changes | Fresh traversal per capture; detection-time node handed to the dispatcher | Good | — |
| Clickability | Only clickable+enabled nodes or labelled clickable ancestors | Good | Swipe-to-accept controls: a click may be "delivered" and do nothing → UNVERIFIED |
| Click result | `performAction` boolean logged; false → `acceptanceFailed` | Good (and correctly not treated as acceptance) | — |
| Gesture result | `onCompleted` → EXECUTED + OCR verify; `onCancelled` → FAILED; exception → `failed_gesture_not_dispatched`; one gesture per offer (svc:3150-3274) | Good | — |
| Gesture target | From live OCR boxes; settle re-check ±8 px; raw re-capture ≤100 ms | Good; density-independent | Slow screenshot pipeline → always fails closed (silent to driver) |
| Window changes | `TYPE_WINDOWS_CHANGED` + 800 ms tick; window first-seen registry for verification (N20) | Good | — |
| Package identification | root package, `WindowPackageRegistry` fallback for null roots, `RidePlatform.fromPackage` prefix match | Good | Ola packages unverified |
| Foreground detection | `activeWindowPackage()` used only for conflicts | OK | Another ride app in front blocks the tap: correct but surprising for multi-app drivers |
| Service lifecycle | `onServiceConnected` starts FGS; `onInterrupt`, `onDestroy` handled | OK | **Missing**: detection/notification when the OS unbinds the service (common on Xiaomi/Oppo/Vivo after task removal) |
| Android version | API ≥30 for screenshots (OCR assist, gesture settle/freshness, OCR verify); `recycle()` no-op on 33+ | **Gap**: on API 28–29 OCR features silently disappear | Rapido verify impossible on 28–29 (needs OCR) |
| Data-sensitive views (Android 16+) | n/a | **External risk**: apps can deny non-tool services; observed effect on Uber | Could affect Rapido/Ola at any app update |

## 3. Programmatically detectable vs real-device only

| Capability | Detectable in code? | How |
|---|---|---|
| A11y service enabled / bound | Yes | `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`, `onServiceConnected` timestamps |
| Screenshot API available | Yes | `SDK_INT >= 30` |
| Gestures supported | Yes | `SDK_INT >= 24` + config |
| Target app exposes accept node | Only at runtime per offer | record `actionTarget` per offer |
| Target app honours a11y clicks/gestures | **No**: real device + live offer only | verification outcome |
| View marked data-sensitive | **No** reliable public signal to the service | infer from repeated delivered-but-ignored taps |
| OEM unbinding behaviour | Partly: observe unbind events after the fact | log + notify |
