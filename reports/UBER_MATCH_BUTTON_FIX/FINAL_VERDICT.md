# FINAL VERDICT — Uber Actual Match Button Auto-Click Fix

**BLOCKED (external: Uber).** PASS requires an Uber accepted-trip screen. None appeared.

| Requirement | Result | Label |
|---|---|---|
| Click targets Uber's actual Match button | PASS: OCR inside Uber's window, settled position re-verified | REAL DEVICE |
| No ShyBlack notification click | PASS: no PendingIntent is ever sent; label is now "Open Uber" | CODE |
| No stale coordinates | PASS: settle re-capture before every tap | UNIT + REAL DEVICE |
| Exactly one click per offer | PASS: one `accept-dispatch` per offerId (4/4) | REAL DEVICE |
| Cancel if the offer disappears or changes | PASS | UNIT (10 new tests) |
| Independent verification | PASS as a mechanism: OCR saw STILL_OFFERING | REAL DEVICE |
| Uber acceptance | **BLOCKED**: 4/4 settled taps (7/7 overall) ignored by Uber | REAL DEVICE |
| Tests | Kotlin 284/284, Dart 134/134, analyze clean | UNIT |
| Release | 1.0.5+7 built, signed, hash verified, installed in place | REAL DEVICE |

- Uber does not act on taps dispatched through the Android accessibility gesture API on its incoming-offer card. The cause is internal to Uber.
- ShyBlack did not attempt to bypass it: no touch spoofing, `input tap`, root or instrumentation.
- Compliant options:
  - the driver taps Match after ShyBlack's alert;
  - an Uber-approved integration.
- Auto-accept remains **ON** on the device, as the driver authorized. Every further eligible Uber offer will receive one ignored tap and be recorded as unverified. Turn it off in Settings if that is not wanted.
