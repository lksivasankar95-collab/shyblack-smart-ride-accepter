# UPI Protection Test Report

Date: 2026-12-01
Device: `moto g57 power` (`ZN5224DQ2V`), Android 17 / API 37
App: `com.shyblack.shyblack_smart_ride_accepter` `1.0.0`

## 1. Summary

Manual UPI Protection was validated on the physical device.

- Activating UPI protection hid the floating overlay.
- Offer capture was reported as paused.
- The monitoring foreground service remained foreground.
- Resuming monitoring restored the overlay and reported that monitoring resumed.

Automatic safe pause while a protected payment or banking app is in the foreground was covered by policy tests but was not exercised with a live payment transaction. No payment screen was captured, read, stored, or screenshotted.

## 2. Implemented Behaviour

- Protected packages are configurable.
- Default protected packages include:
  - `com.google.android.apps.nbu.paisa.user` (Google Pay)
  - `com.phonepe.app` (PhonePe)
  - `net.one97.paytm` (Paytm)
- When a protected app is detected in the foreground, detection and overlay visibility are suspended where reliable foreground detection is possible.
- Manual UPI protection is also available from the UPI and banking safety page.
- The app does not read payment screens, OTPs, PINs, passwords, QR codes, bank details, or account data.
- The app does not capture payment screenshots.
- The app does not display overlays over protected payment screens.
- The app does not suppress Android or banking-app security warnings.

## 3. Device Results

| Check | Result | Evidence |
|---|---|---|
| UPI and banking safety page opens | PASS | Screen rendered |
| Protected apps listed | PASS | Google Pay, PhonePe, Paytm |
| Manual UPI protection activate | PASS | Page changed to `UPI protection active` |
| Overlay hidden during protection | PASS | Floating panel disappeared |
| Offer capture paused | PASS by status | Page reported offer capture paused |
| Foreground service remained alive | PASS | `isForeground=true`, single action |
| Manual resume | PASS | `UPI protection cleared. Monitoring resumed.` |
| Overlay restored | PASS | Floating panel returned |
| Automatic safe pause for protected app | TESTED BY UNIT POLICY, not live | `SecureAppPolicyTest.kt` passes |
| Live Google Pay transaction | NOT TESTED | No payment transaction performed |
| Live PhonePe transaction | NOT TESTED | No payment transaction performed |
| Live Paytm transaction | NOT TESTED | No payment transaction performed |
| GPay security warning | NOT RESOLVED | Not suppressed or bypassed |

## 4. Security Constraints Preserved

- No click injection.
- No gesture injection.
- No screenshot capture of payment screens.
- No OTP, PIN, password, QR, balance, or account data access.
- No hiding or dismissal of security warnings.
- No bypass of Android restricted settings.

## 5. Google Pay Warning

A Google Pay "Payments blocked for safety" message was observed in an earlier pass. Disabling ShyBlack accessibility and restarting Google Pay did not reliably clear it. This pass did not attempt to bypass the warning. The issue is recorded as unresolved and may require a device reboot, Google Play Services reset, or may be a platform-side safety response.

## 6. Limitations

- The automatic protected-app pause was not exercised with a real payment app session.
- The manual control is the reliable fallback and was verified on the device.
- Protected-app detection depends on Android reporting the foreground package reliably.
