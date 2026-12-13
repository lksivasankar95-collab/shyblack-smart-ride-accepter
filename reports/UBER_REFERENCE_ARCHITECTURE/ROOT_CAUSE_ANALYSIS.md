# Root cause analysis: why Uber auto-accept does not work

Labels: **REAL DEVICE** (saved logs on moto g57 power, API 37, Uber Driver 4.608–4.609), **UNIT**, **SOURCE** (reading code or docs), **HYPOTHESIS**.

## Candidate causes from the task, one by one

| Candidate | Verdict | Evidence |
|---|---|---|
| Event subscription / package filtering | **Not the cause** | REAL DEVICE 12-11: 73 Uber `detect` lines, 24 distinct offers. Events arrive and Uber is attributed (including root-less windows via U5) |
| Compose semantics | **Not the cause in ShyBlack's code**. Both apps read Compose semantics the same way (text or description). The problem is that Uber does not expose the card's semantics to ShyBlack at all | SOURCE; `UberComposeView` is the Uber root class (dump) |
| Incomplete window traversal | **Not the cause** | SOURCE: all windows, depth 48. REAL DEVICE: the Uber card window is found (`win-large`), but has no root, or a root with almost no text |
| Offer-card classification | **Works for real cards. Weakness found:** the bare word "uber" counts as offer context | REAL DEVICE: all 73 detect lines `actionTarget=true`; UNIT probe: "Uber + ₹ + Confirm" classified as an offer (not seen live) |
| Missing / inaccessible button nodes | **Yes: this is the first root cause** | REAL DEVICE: Uber's Match/Confirm is never a node; every Uber dispatch was `path=gesture` (OCR coordinates) |
| OCR parsing / fallback | **Works, with variance** | REAL DEVICE: fare read on 73/73; pickup KNOWN on 65/73, EXTRACTION_FAILED 7, INVALID 1. The same card sometimes flips between "0 km" and failed (OCR of "<1 min (0 km)"); this fails closed |
| Stale nodes | **Not the cause** | No node exists; OCR targets pass the settle and freshness re-checks before dispatch |
| Lifecycle / duplicate suppression | **Not the cause** | REAL DEVICE: 46/73 lines correctly `duplicate=true`. No double taps (single-flight) |
| Detection ↔ decision coordination | **Not the cause** | REAL DEVICE: 14 `real_action_dispatched`; gates reached and passed |
| **Uber ignores accessibility gestures** | **Yes: the second root cause, and the decisive one** | REAL DEVICE: 0 CONFIRMED of 9 completed Uber gesture taps (5 STILL_OFFERING, 4 UNVERIFIED); 17/17 ignored earlier. The driver's own finger worked on the same cards. ShyBlack's overlay was excluded (U8) |

## Why the two symptoms likely share one cause (HYPOTHESIS H1, not proven)
Android 16 added `accessibilityDataSensitive`. In Compose this is `Modifier.semantics { sensitiveData = true }`, and views that use `setFilterTouchesWhenObscured(true)` are treated as sensitive automatically. Google's description: it blocks apps that are not declared accessibility tools "from accessing your sensitive view data **or performing interactions on it**". If Uber marks its offer card this way, ShyBlack (a non-tool service, correctly) would get:
1. no node content for the card, so OCR is needed; and
2. its injected gestures dropped, while the driver's real touches work.

Both match the REAL DEVICE observations exactly. Uber's code is not visible, so this stays a hypothesis.

**How to prove or refute it without any tap:** during one genuine offer, run `uiautomator dump` (a privileged client) and compare it with ShyBlack's `win-large` line for the same moment (see REAL_DEVICE_DETECTION_REPORT.md, step 4).
- The dump shows the card and a "Match" node, while ShyBlack sees no root or text: content is filtered per client, and H1 is strongly supported.
- The dump also shows nothing: Uber draws the card without semantics, and H1 is not needed.

**Why SnapCopilot's dump does not contradict this:** it is a US app version, its card lives in the main window, and it was captured by uiautomator, not by SnapCopilot's own service.

## What may NOT be done
- Declaring `isAccessibilityTool=true` falsely. Google: "Play will reject it" and "Google Play Protect will block it".
- Shizuku/ADB/root input injection, or disguising gestures as touches.
- Any other way around Uber's choice.

All of these defeat a platform protection and are refused (task rules, CLAUDE.md rule 6).

## Conclusion
- **Detection:** works on this device through OCR (REAL DEVICE).
- **Acceptance:** Uber does not expose the Match control to ShyBlack and does not act on its gestures. This is a platform limitation, not a ShyBlack detection bug. The fallback is manual acceptance; UC1 already stops futile Uber taps after 3 proven rejections and tells the driver.

Sources: [Android Developers blog, "Enhancing Android security: stop malware from snooping on your app data" (2025-12)](https://developer.android.com/blog/posts/enhancing-android-security-stop-malware-from-snooping-on-your-app-data); [View.IsAccessibilityDataSensitive (API mirror)](https://learn.microsoft.com/dotnet/api/android.views.view.isaccessibilitydatasensitive).
