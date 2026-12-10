# Failure Analysis

Session: 2026-12-09, device `ZN5224DQ2V`
Verdict context: **BLOCKED** — no genuine live offer was auto-accepted.

This analysis distinguishes product failures from environmental blockers. For
this session the auto-accept product path was **not exercised**; the blockers
below prevented a valid end-to-end test.

## Blockers (environmental / procedural)

### B1 — ADB link lost during the test window
- **Symptom:** `adb.exe: device 'ZN5224DQ2V' not found`; all five disarm
  commands failed; ~60 s of polling found no device.
- **Time:** 20:29:42 onward.
- **Impact:** Could not continue the live window, could not disarm the device,
  could not collect further UI/log evidence.
- **Likely causes (undetermined):** USB unplug, USB-debugging/authorization
  revoked, or cable/port instability. The final logcat lines immediately precede
  the loss; there was no app crash line.
- **This is not a product defect.**

### B2 — Zero genuine live offers arrived
- **Symptom:** The app inspected Uber Driver continuously from ~20:26:20 to
  ~20:27:30 (accessibility text length 126; OCR 64 chars), and every frame was
  classified `not-offer` (`confirm=false fare=null label=null offer=false`).
- **Impact:** No `OFFER`, no eligibility decision, no auto-accept attempt.
- **Meaning:** This is a traffic/availability outcome, not a detector failure —
  the driver account was not receiving offer cards while on the inspected
  screens (likely home/map/earnings view).

### B3 — Active personal use of the device
- **Symptom:** Owner was on a live Google Dialer call (~20:23–20:26) and then in
  a Paytm `Pay ₹80` payment flow with the screen locked (~20:29).
- **Impact:** Automated taps/gestures were withheld to avoid interference and
  financial risk; testing could not safely proceed.
- **This is a mandatory safety stop, not a product defect.**

### B4 — Rapido Captain app not installed
- **Symptom:** Only `com.rapido.rider` v5.103.0 is present; no
  `com.rapido.captain`.
- **Impact:** Rapido live offers were impossible this session despite operator
  authorization to include Rapido. Uber was the only viable live platform
  foregrounded; Ola was installed but not driven to an offer screen.

## Product-path findings (observed, not failed)

### P1 — Detector executed correctly and failed closed
- Window enumeration, accessibility text extraction, and OCR fallback all ran.
- Non-offer frames were correctly rejected: `reason=not-offer`,
  `reason=not-visible-ride-window`, `skip=short-text`, `ocr-no-offer`.
- No false detection, no premature decision, no accidental action.

### P2 — Safety gate not reached
- Because no offer was detected, `AutoAcceptPolicy.evaluate` was never invoked on
  a candidate. The known pickup-distance requirement (`pickupKm` must be
  positive) was therefore neither satisfied nor violated.
- Recommendation: when a genuine offer is finally captured, verify the pickup
  distance is present before expecting eligibility; earlier evidence showed
  `pickupKm=null` produced `blocked_by_safety_gate`.

## What was explicitly not changed
- No source edits to detection, policy, or dispatch code.
- No change to safety gates or thresholds.
- No uninstall, no clear-data, no history deletion, no config reset.

## Corrective actions for the next attempt
1. Confirm stable USB + ADB authorization before arming; keep the device
   connected and charging.
2. Have the driver go **Online** in Uber/Ola and wait on the offer-receiving
   screen; capture a real offer card before ending the session.
3. Install Rapido Captain if Rapido coverage is required.
4. Schedule testing when the phone is not in personal use (no calls/payments).
5. Disarm accessibility + stop monitoring **before** any unplug, and verify via
   `dumpsys accessibility` and service state.
