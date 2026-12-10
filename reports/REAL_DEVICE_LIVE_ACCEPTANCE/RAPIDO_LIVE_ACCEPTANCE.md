# Rapido Live Acceptance

Session: 2026-12-08, ~20:52–20:55 +05:30

## Result: AUTHORIZATION_BLOCKED (+ TARGET_NOT_FOUND) — NOT EXECUTED

Production Auto Accept is verified **ON**, but no live Rapido acceptance was
attempted. The test was stopped at Phase 2, and the known Rapido target gap
remains.

## Phase 2 blockers (why the test was stopped)

1. **Automated acceptance mechanism is not platform-permitted.** The app would
   only use Android accessibility automation (`ACTION_CLICK`/`dispatchGesture`)
   plus heuristic confirmation. Rapido provides no sanctioned automated-accept
   mechanism; authorization is not established.
2. **No deliberately selected offer.** The production path auto-dispatches any
   eligible Rapido offer; there is no per-offer selection/approval, so a live run
   would risk accepting an arbitrary offer.
3. **Driver completion readiness not established.**

## Target-resolution status

Prior live evidence: 25/25 Rapido detections had `actionTarget=false`; the
`OrderAcceptanceActivity` hierarchy exposed 0 content-descriptions and empty
Compose/NAF clickable nodes. A real offer exposing a stable, authorized accept
target has still not been observed. This session did not start monitoring, so it
could not re-evaluate a live offer. No coordinates were guessed and no empty
nodes were tapped → **TARGET_NOT_FOUND** for Rapido regardless of the decision.

## Pipeline status

| Stage | Status |
| --- | --- |
| Persisted Production Auto Accept | **ON (verified)** |
| Real offer screen | NOT CAPTURED (monitoring not started) |
| Accessibility node hierarchy | NOT CAPTURED for a live offer |
| OCR output | NOT REACHED |
| Fare parsing | NOT REACHED |
| Pickup-distance availability | NOT REACHED (filter mandatory) |
| Accept-target resolution | **TARGET_NOT_FOUND** (no stable target observed) |
| Authorization result | mechanism authorization absent |
| Platform response | NONE |
| Actual accepted state | NO |
| Outcome category | **AUTHORIZATION_BLOCKED** (primary); **TARGET_NOT_FOUND** (target stage) |

## Rapido answer

Rapido did **not** accept a live offer. No live offer was processed; the test is
blocked at authorization, and Rapido additionally has no resolvable accept
target.
