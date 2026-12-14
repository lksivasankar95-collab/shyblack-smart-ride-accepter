# Approach 2: native accessibility action (ACTION_CLICK on a Match node)

## Evidence (REAL DEVICE, moto g57 power, API 37, Uber Driver 4.609.10002, live offers 2026-12-14 03:59–04:07)
Source: `reports/UBER_REFERENCE_ARCHITECTURE/LIVE_SESSION/` (ACCESSIBILITY_NODE_CAPTURE.md, LIVE_OFFER_EVENTS.md).

| Observation | Value |
|---|---|
| Offer card window | Uber `APPLICATION_OVERLAY`, `NOT_FOCUSABLE`, bottom-anchored (`dumpsys window` 04:03:22) |
| Root returned to ShyBlack's AccessibilityService | none on 18 of 31 sightings; present on 13 |
| Tree text when a root is present | **18 characters** (fare, distances and "Match" are not in the tree; OCR reads them from the pixels) |
| Match/Accept/Confirm node found by ShyBlack's traversal (text or contentDescription, clickable node or ancestor) | **0** of 30 detections. Every target came from OCR |
| Earlier sessions (12-08 … 12-13) | same: no Match node ever; all Uber dispatches `path=gesture` |

ShyBlack's traversal (`collectText`) already does everything a native-action approach needs:
- reads every window and every node, to depth 48;
- reads text and contentDescription;
- accepts a clickable node or a clickable ancestor;
- prefers `performAction(ACTION_CLICK)` whenever a labelled node exists (it does so on Rapido).

It found nothing to act on for Uber.

## Assessment
| Item | Result |
|---|---|
| Technical feasibility | **None on this app version and device.** `ACTION_CLICK` needs an `AccessibilityNodeInfo` for Match, and Uber does not provide one to ShyBlack |
| Platform permission | Documented and permitted when a node exists; nothing exists to act on |
| Data-sensitive restriction | If Uber marks the card `accessibilityDataSensitive`/`sensitiveData`, only declared accessibility tools may see or act on it. ShyBlack is not one, and declaring it falsely is prohibited by Google Play. Not bypassed, not attempted |
| Required access | Uber exposing the Match control to non-tool accessibility services (an Uber decision) |
| Implementation requirements | None: the node-click path already exists and would be used automatically if a node appeared |
| Test method | Live detect-only capture with ShyBlack's window diagnostics plus `dumpsys window`. No gesture or coordinate fallback was used. (The 3 gestures seen in that session came from the owner's auto-accept setting and are not part of this approach) |
| Failure reason | The actionable node is unavailable |

## Verdict: **BLOCKED**
