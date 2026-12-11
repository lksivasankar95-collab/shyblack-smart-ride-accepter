# Input Path Comparison (Phase 2)

Sources:
- CODE: `ShyBlackAccessibilityService.kt` (`executeAcceptGestureOnMain` lines ~2756–2870, `displayBounds` ~1184) and `res/xml/accessibility_service_config.xml`.
- DEVICE: `input_interaction` event-log lines, the 08:22 card probe (`../UBER_VISUAL_MATCH_ACCEPTANCE/logs/card_probe_082245.txt`), and ShyBlack timing logs.
- AOSP: Android framework behaviour as I understand it from AOSP sources. **Not verified on this device**; each such item is marked [AOSP, unverified].

## Path A: driver's finger on Uber's Match button

1. The `chipone-tddi` touchscreen (`/dev/input/event8`) reports a hardware contact.
2. InputReader builds a MotionEvent: source `TOUCHSCREEN`, the real touchscreen `deviceId`, tool type FINGER, varying pressure and size, usually a few MOVE samples with jitter, and no injection flags.
3. The accessibility input filter is installed (`InputFilterEnabled: true`). ShyBlack does not request touch exploration (capabilities 161, so no bit 2), so the event passes through unchanged.
4. InputDispatcher picks the topmost touchable window at the point. On an offer that is the Uber card, `APPLICATION_OVERLAY`, frame `[0,1393][1080,2350]`.
5. Uber's view hierarchy receives the event, and the ride is accepted. The driver has observed this. Phase 3 asks to record such a tap if the driver makes one.

## Path B: ShyBlack `dispatchGesture()` on the same button

| Step | What ShyBlack does | Evidence |
|---|---|---|
| Target | OCR finds the "Match" label in a `takeScreenshot()` frame. `MatchButtonBounds` grows the label to the button; the tap is at the button centre, e.g. (539,2224) in button [66,2169][1014,2284]. | CODE, `accept-target` log lines |
| Coordinate space | Screenshot pixels = display pixels (1080×2400, `ROTATION_0`). The gesture uses the same numbers, clamped to `currentWindowMetrics.bounds`. The 330-dpi density override does not affect pixel coordinates. | CODE; the green indicator, drawn with the same numbers, appears exactly on the button in a `screencap` (`../UBER_VISUAL_MATCH_ACCEPTANCE/04_live_green_target_083929.png`) |
| Settle | The tap is held until two consecutive screenshot reads agree on position (within 4 px) and fare. | `accept-settle … decision=DISPATCH` |
| Pre-dispatch checks | monitoring and compliance state; foreground platform not in conflict; one tap per offer; `gestureWindowStillPresent` (the topmost a11y window at the point must belong to the platform) | CODE |
| Gesture | `Path.moveTo(x,y)` (one point), `StrokeDescription(path, startTime=0, duration=100 ms)`, a single stroke, `dispatchGesture(…, callback, handler)` | CODE lines 2805–2812 |
| System injection | `AccessibilityInputFilter`/`MotionEventInjector` turns the stroke into DOWN → (MOVE at the same point) → UP, 100 ms apart, injected on ShyBlack's behalf. The events are marked as accessibility-injected (`MotionEvent` flag `FLAG_IS_ACCESSIBILITY_EVENT`; policy flag `INJECTED_FROM_ACCESSIBILITY`). | [AOSP, unverified] |
| Routing | InputDispatcher delivered the tap to Uber's window. | **DEVICE**, see the routing log below |
| Callback | `onCompleted` fires 134–246 ms after dispatch. This only says the system finished injecting the stroke; it does **not** say the app consumed or accepted it. | `accept-gesture-completed` |
| Result | The card stays up (OCR still reads "Match" ~10 times over ~5 s) until Uber's own timeout. | `accept-verify … STILL_OFFERING final=true` |

### Routing log (REAL DEVICE, Android `input_interaction` event log)
```
08:52:29.030 Interaction with: [82de586 com.ubercab.driver, PointerEventDispatcher0, gesture monitors…]   ← ShyBlack dispatch at 08:52:29.027
09:20:04.307 Interaction with: [622ddb2 com.ubercab.driver, …]                                           ← dispatch 09:20:04.299
09:28:09.235 Interaction with: [8f9c4bb com.ubercab.driver, …]                                           ← dispatch 09:28:09.233
```
In each case the only app window receiving the injected touch was a `com.ubercab.driver` window, 2–8 ms after dispatch. The event-log buffer had already rolled over for the 07:47–08:39 taps.

### 09:36:00 tap (corrected interpretation)
```
09:36:00.292 Interaction with: [cdc2dee …dialer/InCallActivity, …]      ← before the dispatch: a touch on the call screen (driver's face/finger)
09:36:00.538 Interaction with: [PointerEventDispatcher0, gesture monitors only]   ← ShyBlack dispatch at 09:36:00.537: NO app window received it
09:36:00.545 Interaction with: [cdc2dee …dialer/InCallActivity, …]
09:36:00.920 input_cancel [dialer InCallActivity, reason=device was reset]   ← proximity sensor turned the screen off
```
The injected tap at 00.538 reached no app window, which means the Uber card was already gone or untouchable at that point. The dialer touch 7 ms later is most likely a separate physical contact during the call. **My earlier statement that "the 09:36 tap landed on the call screen" is not supported by this log**; the log shows the tap had no app target. It still shows that a tap was dispatched after the offer had disappeared, during an active call. That is a separate safety gap, recorded in ROOT_CAUSE.md.

## Path C: ShyBlack's own ON/OFF controls
- These are Flutter widgets inside `FlutterView`, so a normal Android view receives the touch, and Flutter's gesture arena handles it.
- Physical touches work.
- `adb shell input tap` on ShyBlack's own UI also works (used for the Settings dialog at 09:09–09:10). That is an injected event from the shell uid, **not** from an accessibility service, so it carries no accessibility marker. [AOSP, unverified]
- ShyBlack does not apply touch filtering of its own: no `filterTouchesWhenObscured`, no data-sensitive views (CODE: no such calls in the repository).
- So path C shows that injection as such is not rejected by an ordinary view. It does **not** exercise the accessibility-gesture path, because ShyBlack never dispatches gestures onto itself.

## Differences that reach Uber's code

| Property | A: finger | B: ShyBlack gesture | Could Uber or the framework use it to reject B? |
|---|---|---|---|
| Delivered to the Uber window | yes | **yes (device log)** | — |
| Screen coordinates | on the button | on the button (screencap of the indicator) | no |
| Accessibility-injection flag on the MotionEvent | absent | present [AOSP] | **yes.** The framework drops it in `View.onFilterTouchEventForSecurity` for views marked accessibility-data-sensitive when the sender is not an `isAccessibilityTool` service (Android 14+ API, enforcement in newer releases) [AOSP, unverified]. App code can also read the flag. |
| `deviceId` / input device | real touchscreen | virtual / injected device [AOSP] | yes, if the app checks it |
| Pressure, size, MOVE jitter | natural variation | constant, no jitter | yes, if the app does heuristic checks |
| Duration | ~50–150 ms, typically | exactly 100 ms | unlikely on its own |
| Obscured flags | none | none (no untrusted window overlaps the card; the a11y overlay is a trusted window type) | no; also, path A works with the same ShyBlack panel on screen |
