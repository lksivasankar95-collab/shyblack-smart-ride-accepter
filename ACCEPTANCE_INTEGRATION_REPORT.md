# Acceptance Integration Report

Date: 2026-12-01
App: `com.shyblack.shyblack_smart_ride_accepter` `1.0.0`

## 1. Executive Summary

No automatic acceptance mechanism was implemented for Rapido, Uber, or Ola.

The audited project and the publicly available integration surface do not provide a documented, permitted third-party driver API that ShyBlack can use to accept an offer programmatically. Implementing acceptance through accessibility click injection, gesture injection, hidden APIs, or authentication bypass would violate the stated constraints and platform security policy.

The implemented and verified behaviour is:

1. Detect an eligible offer.
2. Show an eligible-offer notification with the platform and fare.
3. Provide an action that opens the relevant ride app where package visibility permits.
4. Require the driver to press Match/Accept manually in the ride app.
5. Allow the driver to record `I accepted in app` or `Not this one`.
6. Persist the final state and the failure reason.

This is labelled `DRIVER_ACTION_REQUIRED` and never `ACCEPTED_CONFIRMED` based on an attempted action alone.

## 2. Platform Audit

| Platform | Documented third-party driver acceptance API found | Permitted automatic acceptance | Implemented behaviour |
|---|---|---|---|
| Rapido | No | No | Notification + manual driver action |
| Uber | No | No | Notification + manual driver action |
| Ola | No | No | Notification + manual driver action |

The Settings screen explicitly states: `Automatic acceptance — Unavailable — platform policies do not authorise it`.

## 3. Acceptance State Machine

Canonical states:

```text
IDLE
→ OFFER_DETECTED
→ FARE_EXTRACTED
→ FARE_VALIDATED
→ ELIGIBLE
→ ACCEPTANCE_PENDING
→ ACCEPTED_CONFIRMED
```

Failure path:

```text
ACCEPTANCE_PENDING → ACCEPTANCE_FAILED
```

Fallback path:

```text
ELIGIBLE → DRIVER_ACTION_REQUIRED
```

Additional states:

- `REJECTED`
- `UNKNOWN`
- `EXPIRED`
- `DUPLICATE`

## 4. Persisted Acceptance Data

The offers table now stores:

- Offer ID
- Platform
- Fare
- Fare in paise
- Active minimum fare in paise
- Detection timestamp
- Extraction confidence
- Eligibility decision
- Decision reason
- Acceptance state
- Acceptance method
- Acceptance attempt timestamp
- Confirmation timestamp
- Final result
- Failure reason
- Driver confirmation

Database version 3 adds these fields using additive migrations.

## 5. Duplicate Acceptance Prevention

- Fingerprint deduplication prevents re-processing the same offer screen.
- The confirmation control is enabled only when the offer is eligible, still pending, and not expired.
- Driver confirmation is a local, driver-reported status.
- A rejected offer never reaches the confirmation workflow.

## 6. Evidence

| Check | Result |
|---|---|
| Eligible notification code path | Implemented |
| Notification action opens ride app | Implemented; live action not tested |
| Manual `I accepted in app` workflow | Implemented |
| Manual `Not this one` workflow | Implemented |
| Confirmation timestamp persisted | Implemented |
| Failure reason persisted | Implemented |
| Automatic acceptance | NOT IMPLEMENTED |
| Confirmed automatic acceptance evidence | NONE |

## 7. Why Automatic Acceptance Is Blocked

- No documented driver acceptance API was found for the three platforms.
- The Android Accessibility Service is used only to read event text, not to tap controls.
- Injecting taps would bypass app authentication and anti-automation controls.
- The project constraints explicitly prohibit gesture or click injection into ride apps and payment apps.
- The app must not claim an attempted action as a confirmed acceptance.

## 8. Limitations

- The live notification action and the manual confirmation flow were not exercised with a real eligible offer in this pass.
- Platform integration availability must be re-checked with each provider before any future automatic-acceptance work.
- A production automatic integration would require an authorised partnership or a documented provider API.
