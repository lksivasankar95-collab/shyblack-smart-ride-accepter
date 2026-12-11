# Platform Audit Matrix (build 1.0.5+7)

Legend: **CODE** = traced in source. **UNIT** = JVM test. **RD** = REAL DEVICE (moto g57 power, Android 17).

| Check | Uber | Rapido | Ola |
|---|---|---|---|
| Offer detection | **PASS** (RD: 8 genuine offer instances today, OCR path) | **PASS** (RD: 1 genuine offer, ₹152, a11y text, 06:08) | **BLOCKED** (account under review, no offers) |
| Offer-screen identification | PASS (RD): window attributed by package, crop = Uber card window | PASS (RD, detection only) | BLOCKED |
| Original button identification | **PASS** (RD): single OCR line "Match" inside Uber's window, settled position re-verified (2225/2225, 2225/2225, 2227/2226, 2225/2225) | **BLOCKED**: generic node/OCR rule (CODE), never observed on a live offer with auto-accept on | **BLOCKED**: generic rule (CODE) |
| Fixed coordinates used | No (CODE) | No (CODE) | No (CODE) |
| Stale coordinates used | No in 1.0.5 (CODE + UNIT + RD). Yes in ≤1.0.4 | Node: `refresh()` rejects stale nodes. OCR: settle check (CODE) | Same as Rapido (CODE) |
| Notification action exclusion | **PASS** (CODE: no PendingIntent is ever sent; the action only launches the app) | **PASS** (CODE) | **PASS** (CODE) |
| Click dispatch method | `dispatchGesture` tap (no a11y node exists) | `performAction(ACTION_CLICK)` on the node, else OCR gesture | Same as Rapido |
| Actual click dispatch | **PASS (dispatch only)**: RD 4/4 single settled taps, gesture completed 129–423 ms | **BLOCKED** (no live offer) | **BLOCKED** |
| Click reaches the platform | Injected and completed, but **ignored by Uber** (RD 7/7) | Not observed | Not observed |
| One click per offer | PASS (RD: one `accept-dispatch` per offerId; UNIT) | PASS (CODE) | PASS (CODE) |
| Cancel if offer gone/changed | PASS (UNIT: GestureSettlePolicyTest; CODE: window-present check) | PASS (CODE) | PASS (CODE) |
| Independent acceptance verification | PASS as a mechanism (RD: OCR of Uber's window reports STILL_OFFERING) | Mechanism exists (CODE); phrases unvalidated | Same as Rapido |
| Accepted-ride confirmation | **BLOCKED**: Uber does not act on the accessibility tap | **BLOCKED** | **BLOCKED** |
