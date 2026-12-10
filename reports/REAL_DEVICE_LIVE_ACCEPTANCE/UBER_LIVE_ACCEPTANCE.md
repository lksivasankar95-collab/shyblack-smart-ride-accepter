# Uber Live Acceptance

Session: 2026-12-08, ~20:52–20:55 +05:30

## Result: AUTHORIZATION_BLOCKED — NOT EXECUTED

Production Auto Accept is verified **ON**, but no live Uber acceptance was
attempted. The test was stopped at Phase 2 (safety/authorization) before any
offer was processed.

## Phase 2 blockers (why the test was stopped)

1. **Automated acceptance mechanism is not platform-permitted.** The only
   dispatch mechanism in the app is Android accessibility automation:
   `AccessibilityNodeInfo.ACTION_CLICK` on a resolved node or
   `dispatchGesture` on OCR bounds, followed by heuristic text confirmation.
   Uber provides no sanctioned automated-acceptance API; authorization for this
   mechanism is not established. Per the phase rules, this stops the test.
2. **No deliberately selected offer.** Offers arrive ad hoc and the production
   path auto-dispatches **any** offer that passes the filters; there is no
   per-offer selection or approval. A live run would therefore risk accepting
   an arbitrary incoming offer, which is explicitly forbidden.
3. **Driver completion readiness not established.** No confirmation was given
   that the driver is prepared to complete whichever ride the automation would
   accept.

## Pipeline status

| Stage | Status |
| --- | --- |
| Persisted Production Auto Accept | **ON (verified)** |
| Offer detection | NOT REACHED (no monitoring started) |
| OCR completion | NOT REACHED |
| Fare parsing | NOT REACHED |
| Pickup distance + source | NOT REACHED (see filter note) |
| Eligibility decision | NOT REACHED |
| Production authorization | flag ON, but mechanism authorization absent |
| Action target resolution | NOT REACHED |
| Authorized dispatch | NOT DISPATCHED |
| Uber platform response | NONE |
| Actual accepted state | NO |
| Outcome category | **AUTHORIZATION_BLOCKED** |

## Pickup-distance filter note

The configured pickup-distance filter is mandatory: `AutoAcceptPolicy`
requires a known positive pickup distance (`pickupWithinLimit`) for
`autoAcceptDecision`. In prior live evidence pickup was never available
(`pickupKm=null`, `DISTANCE_NOT_VISIBLE`), so if an offer had been processed the
decision would be `false` (`FILTERED_OUT`). No value was invented or bypassed.

## Uber answer

Uber did **not** accept a live offer. The test never reached an offer because
Phase 2 authorization/safety prerequisites are not satisfiable.
