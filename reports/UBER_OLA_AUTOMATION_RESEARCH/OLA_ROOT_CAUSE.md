# Ola Root Cause — independent of Uber

Device: `com.olacabs.oladriver` **9.9.2.7.2** is installed (`dumpsys package`, 2026-12-13). `com.olacabs.driver` is not installed.

## Evidence available

- **Zero Ola offers in any saved capture.** A search of every `*.txt` log under `reports/` and `evidence/` for `platform=ola` finds **0 lines**.
- The files that mention `com.olacabs` are package lists, preflight checks and window dumps that show only that the package exists.
- So for Ola there is no genuine offer screen, no node tree of an offer card, no fare/pickup extraction sample, no button metadata, no interaction result and no confirmation screen.

## The Ola flow today (code)

Ola has **no platform-specific code**. It uses the shared path:

- Detection by package (`RidePlatform.OLA`: `com.olacabs.driver`, `com.olacabs.oladriver`) and generic offer keywords.
- `FareExtractor` (shared rules; "Ola's shared extraction is unchanged", `FareExtractor.kt:147`).
- `PickupDistancePolicy`.
- Node `ACTION_CLICK` on an Accept/Confirm label, else a gesture.
- Confirmation phrases `arrived / start trip / enter otp / go to pickup` (`AcceptanceConfirmationPolicy.kt:43`).
- Every safety gate applies, as for Rapido and Uber.

## Verification checklist (task Phase 4)

| Item | Status |
|---|---|
| Offer detection | **NOT TESTED**: no genuine Ola offer observed |
| Fare extraction | NOT TESTED |
| Pickup distance extraction | NOT TESTED |
| Accept button identification | NOT TESTED |
| Accessible action available | NOT TESTED |
| Interaction result | NOT TESTED |
| Acceptance confirmation | NOT TESTED |
| Duplicate offer handling | Shared D1/AR1 single-flight and offer dedupe (UNIT-tested for all platforms) |

**An Ola-specific state machine was not built.** The task allows one only "if evidence supports it", and there is none. One built from guessed layouts would be unverified behaviour presented as support.

The Rider project's author claims Ola, like Uber, ignores accessibility taps ("Shizuku stays the Ola/Uber fallback"). That is a third-party claim, **not verified here**. UC1 is deliberately Uber-only.

## What would unblock Ola

1. Run Ola Driver online with ShyBlack monitoring in **detect-only** mode (auto-accept OFF).
2. Capture one or more genuine offers with the logcat tags `ShyBlackDiag`/`ShyBlackTiming` plus a screenshot, and record whether the card text is in the tree or OCR-only, and whether an Accept node exists.
3. Only then write Ola parser and recognizer tests from the real capture, and only after the owner explicitly approves, test one real tap.
