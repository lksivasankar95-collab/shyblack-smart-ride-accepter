# FINAL VERDICT — Three-Platform Original Offer Button Audit

**Overall: BLOCKED.** No platform has shown an accepted-ride state after a ShyBlack click.

## Uber
| Item | Verdict | Basis |
|---|---|---|
| Offer detection | **PASS** | REAL DEVICE: 8 genuine offer instances |
| Original offer button identification | **PASS** | REAL DEVICE: "Match" OCR'd inside Uber's own window; settled position re-verified before each tap |
| Notification action exclusion | **PASS** | CODE: no PendingIntent is ever sent. REAL DEVICE: the alert shows "Open Uber" / "Details" |
| Actual click dispatch | **PASS (dispatch only)** | REAL DEVICE: exactly one completed tap per offer on the settled Match button (4/4) |
| Accepted ride confirmation | **BLOCKED** | REAL DEVICE: Uber ignored 7/7 accessibility taps (4/4 at the verified settled position). Independent OCR verification shows the offer still showing until it timed out. Reason internal to Uber; not bypassed |

## Rapido
| Item | Verdict | Basis |
|---|---|---|
| Offer detection | **PASS** | REAL DEVICE: 1 genuine offer (₹152, 06:08) |
| Original offer button identification | **BLOCKED** | CODE path only; no live offer since auto-accept was enabled (Rapido offline) |
| Notification action exclusion | **PASS** | CODE |
| Actual click dispatch | **BLOCKED** | No live offer |
| Accepted ride confirmation | **BLOCKED** | No live offer |

## Ola
| Item | Verdict | Basis |
|---|---|---|
| Offer detection | **BLOCKED** | Driver account under review; no offers |
| Original offer button identification | **BLOCKED** | CODE path only |
| Notification action exclusion | **PASS** | CODE |
| Actual click dispatch | **BLOCKED** | No offers |
| Accepted ride confirmation | **BLOCKED** | No offers |

## Code-level vs real-device
- **Code-level (verified):**
  - The notification is never used for acceptance.
  - There are no fixed coordinates, and OCR coordinates are re-validated before the tap.
  - One click per offer; cancel if the offer is gone or changed.
  - Verification is scoped to the platform window, and only CONFIRMED counts as accepted.
  - Tests: 284 Kotlin and 134 Dart pass; analyze is clean.
- **Real-device (verified):** Uber detection, Match identification, the settled single tap and independent "not accepted" verification. Rapido detection.
- **Not verified anywhere:** an accepted ride on any platform; Rapido/Ola button identification; Rapido/Ola confirmation phrases.

## Blockers and next steps
1. **Uber:** the platform does not act on accessibility-dispatched taps on its offer card. The only compliant routes are:
   - the driver taps Match (ShyBlack alerts and opens Uber);
   - Uber provides an approved API or permission.
   Spoofing touches is out of scope.
2. **Rapido:** repeat the live test when Rapido is online, with auto-accept enabled through the Settings dialog.
3. **Ola:** blocked until the account review completes.

The project is **not complete**. Passing tests do not change this verdict.
