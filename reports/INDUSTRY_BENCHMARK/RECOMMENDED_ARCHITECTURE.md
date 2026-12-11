# Recommended Architecture (Phase 4)

## Shared pipeline
```
Offer detected (a11y event / tick / OCR)
 → Platform identified (package of the source window; never ShyBlack, never payment apps)
 → PlatformAdapter.extract()      fare, pickup, drop, offer identity
 → Rules (shared)                 min fare, max pickup, fail-closed on missing/ambiguous
 → Current offer validated        settle re-read + dedupe + expiry
 → PlatformAdapter.locateControl() real Accept/Match/Confirm bounds (node or pixels)
 → Green target displayed (all platforms)
 → Interaction mode per platform  MANUAL (alert + highlight, driver taps) | AUTO (only where verified)
       AUTO pre-dispatch gate: no active/ringing call · offer re-confirmed ≤100 ms before dispatch ·
                               topmost window at point is the platform · one tap per offer
 → Result verified independently  PlatformAdapter.confirmationSignals(); only CONFIRMED = accepted
 → History persisted              outcome: ACCEPTED_CONFIRMED / DRIVER_MANUAL / IGNORED / EXPIRED / BLOCKED
```

## PlatformAdapter (Kotlin interface, one implementation per platform)

| Member | Uber | Rapido | Ola |
|---|---|---|---|
| `packages` | `com.ubercab.driver` | `com.rapido.rider`, `com.rapido.captain` | `com.olacabs.oladriver` |
| `detectionSource` | OCR (the card exposes no nodes) | nodes first, OCR fallback (text is exposed) | unknown → nodes + OCR |
| `extract()` | the existing `UberOrderDetectionEngine` | Rapido-specific fare and pickup layout (to be captured live) | to be captured live |
| `locateControl()` | OCR "Match" → `MatchButtonBounds` | node with label Accept / Tamil, its bounds; tap vs swipe to be verified | to be verified |
| `supportedInteraction` | **MANUAL only** (blocked, see UBER_FINDINGS) | MANUAL by default; AUTO only after live proof | MANUAL by default |
| `confirmationSignals()` | card gone + trip/pickup screen text | to be captured live | to be captured live |

## Rules this design keeps
- **Per-platform interaction mode.** It replaces the single global auto switch for platforms that can't support automation. Uber is fixed to MANUAL in code, so no further futile taps are sent.
- **AUTO stays default-OFF** and is enabled only through the confirmed Settings dialog, now per platform.
- **Safety:**
  - the call gate and the dispatch-time re-confirmation apply to every AUTO dispatch;
  - test mode keeps real actions off;
  - ADB/intent controls stay debug-only.
- **No circumvention:**
  - no `isAccessibilityTool`;
  - no hardware-touch faking;
  - no root or shell injection;
  - no gesture-shape tricks;
  - no notification-action acceptance.
- **The green highlight is shown in MANUAL mode too,** so the driver sees exactly which offer passed the filters and where to tap. It is non-touchable, and it is cleared when the card goes.
