# Android Input Research (Phase 2)

Sources: official Android documentation and blog, plus press coverage. Facts seen on our device are labelled **REAL DEVICE**. Anything not checked on this device is marked *(docs)* or *(press)*.

## 1. Accessibility data sensitivity
- The `View.setAccessibilityDataSensitive(int)` reference says *(docs)*: "Specifies whether this view should only allow interactions from AccessibilityServices with the AccessibilityServiceInfo.isAccessibilityTool() property set to true."
- The Android Developers Blog (11 Dec 2025) says *(docs)*:
  - Android 16 provides `accessibilityDataSensitive`.
  - Non-tool services are "denied access to that view", which blocks reading its data **and performing interactions on it**.
  - Views using `setFilterTouchesWhenObscured(true)` are "automatically treated as sensitive data for accessibility".
  - Compose equivalent: `semantics { sensitiveData = true }`.
- The documentation does not name `ACTION_CLICK` or `dispatchGesture` individually. "Interactions" covers both in the documented intent. **The exact enforcement of injected gestures on API 37 is not verified on our device.**

## 2. `isAccessibilityTool`
- Attribute *(docs)*: "whether the accessibility service is used to assist users with disabilities".
- AccessibilityService class *(docs)*: services "should only be used to assist users with disabilities".
- Blog *(docs)*: a non-tool app that sets `isAccessibilityTool=true` is rejected by Play, and **Google Play Protect blocks it on devices**.
- **ShyBlack is a ride-offer filter, not an assistive tool. It must not declare this flag.** Declaring it falsely would be a bypass, and Play Protect would block it.

## 3. Android 17 Advanced Protection
*(press: Android Authority, The Hacker News, Malwarebytes, heise; the official page returned 404)*
- With Advanced Protection Mode on, apps not classified as accessibility tools cannot hold the AccessibilityService permission.
- Existing grants are revoked, and the app is shown as "Restricted by Advanced Protection".
- This shipped in Android 17, reportedly from Beta 2.

On our device (REAL DEVICE, 21:30):
- ShyBlack's service is bound.
- No `advanced_protection` setting is present.
- So Advanced Protection is **effectively off**.
- If the driver turned it on, ShyBlack would stop working entirely. There is no legitimate way around that.

## 4. `dispatchGesture()` and `GestureResultCallback`
- `dispatchGesture` *(docs)*: "Dispatch a gesture to the touch screen."
- `onCompleted` *(docs)*: "Called when the gesture has completed successfully." It means the system finished injecting the stroke. **It says nothing about whether the target app consumed or accepted the touch.**
- REAL DEVICE:
  - `onCompleted` fired on all 11 Uber taps, and Uber ignored every one.
  - `input_interaction` logs show the touch delivered to Uber's window.
- Gesture-injected events are marked as coming from an accessibility service. That marking is what makes data-sensitivity enforcement possible. *(The internal AOSP flag name is from AOSP knowledge, not verified here.)*

## 5. `AccessibilityNodeInfo.ACTION_CLICK`
- This is a semantic click on a node. It is only possible when the target app **exposes the node** to the service.
- Data-sensitive views are hidden from non-tool services, and interactions with them are denied.
- REAL DEVICE: Uber's offer card exposes no text to ShyBlack, so no node exists to click. Rapido's main window exposes text, 46 characters at 2026-12-10 19:48 (`evidence/live_final_20261210_185953/live_logcat.txt`). So `ACTION_CLICK` may be possible on Rapido.

## 6. Overlays and touch filtering
- ShyBlack's overlays:
  - the status panel is `APPLICATION_OVERLAY`;
  - the green indicator is `TYPE_ACCESSIBILITY_OVERLAY` with `FLAG_NOT_TOUCHABLE`.
- Neither overlaps Uber's card at the tap point. REAL DEVICE: `mObscured=false`, and the card has no `DROP_INPUT` flag.
- `setFilterTouchesWhenObscured` discards touches when the view's window is obscured at the touched location *(docs)*. ShyBlack's overlays do not trigger this: the driver's own taps succeed with them showing.

## 7. Input sources (REAL DEVICE)
- **Physical touch:** `/dev/input/event8` (`chipone-tddi`) → InputReader → InputDispatcher → Uber window. Not marked as accessibility input.
- **Accessibility gesture:** ShyBlack → AccessibilityManagerService → injected through the input filter (`InputFilterEnabled: true`) → InputDispatcher → Uber window. Marked as accessibility input.
- **`adb shell input tap`:** shell injection. Not an accessibility event. Not allowed on ride apps under project rules.

## Which interaction methods are legitimate

| Method | Legitimate for ShyBlack? | Works when |
|---|---|---|
| `ACTION_CLICK` on an exposed node | yes | the app exposes the control to non-tool services |
| `dispatchGesture` at an on-screen control | yes (standard API) | the target view does not reject non-tool accessibility input |
| Declaring `isAccessibilityTool` | **no** (ShyBlack isn't assistive; Play/Play Protect block it) | — |
| Faking hardware touches, root, `input`/`sendevent` injection, uinput | **no** | — |
| Altering gesture shape or timing to defeat an app's touch validation (e.g. Jeeny's "1 ms trick") | **no**: it circumvents a platform restriction | — |
| Notification actions | not used: per project rule, never accept from a notification | — |
| Alert + highlight + driver taps | **yes, always** | — |

Sources:
- https://android-developers.googleblog.com/2025/12/enhancing-android-security-stop-malware.html
- https://developer.android.com/reference/android/view/View#setAccessibilityDataSensitive(int)
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityServiceInfo#isAccessibilityTool()
- https://developer.android.com/reference/android/accessibilityservice/AccessibilityService.GestureResultCallback
- https://developer.android.com/guide/topics/ui/accessibility/service
- https://www.androidauthority.com/android-17-beta-2-advanced-protection-mode-accessibility-apps-3648860
- https://thehackernews.com/2026/03/android-17-blocks-non-accessibility.html
- https://www.malwarebytes.com/blog/mobile/2026/03/google-cracks-down-on-android-apps-abusing-accessibility
- https://heise.de/-11210703
