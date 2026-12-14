# Platform Compatibility — 2026-12-13

| | Uber Driver | Ola Driver |
|---|---|---|
| Package / version on test phone | `com.ubercab.driver` 4.609.10002 | `com.olacabs.oladriver` 9.9.2.7.2 |
| Offer text in accessibility tree | **No** (Compose surface; OCR required) | unknown (no offer captured) |
| Offer detection | **Works** (REAL DEVICE, OCR) | NOT TESTED |
| Fare / pickup extraction | **Works** (REAL DEVICE) | NOT TESTED |
| Accept control as a11y node | **No** | unknown |
| ACTION_CLICK | not possible (no node) | unknown |
| Accessibility gesture | delivered, **ignored by Uber** (0/9 confirmed; 17/17 earlier) | unknown |
| Acceptance confirmation | never observed | NOT TESTED |
| ShyBlack behaviour now | detects and alerts; taps until 3 rejections, then alert-only (UC1) | unchanged shared path |
| Official auto-accept API / setting for third parties | none found | none found |
| Third-party evidence | Rider author: needs Shizuku because Uber "block[s] synthetic clicks" | Rider author claims the same for Ola (unverified) |

## Android

- Gesture dispatch needs `canPerformGestures` (API 24+). Already declared.
- `longVersionCode` is used on API 28+ and `versionCode` below that.
- Nothing in UC1 or NT1 depends on newer APIs.

## Policy

- A ShyBlack subscription does not grant permission from Uber or Ola.
- There is no documented authorization from either platform for automated acceptance. Press reports say Uber treats third-party auto-accept tools as a terms violation.
- ComplianceGate stays the owner's decision. Account risk is the owner's, as already stated in the Settings confirm dialog.
