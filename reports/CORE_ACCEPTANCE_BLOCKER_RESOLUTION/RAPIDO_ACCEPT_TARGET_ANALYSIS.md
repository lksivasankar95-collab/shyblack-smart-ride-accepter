# Rapido Accept Target Analysis

Prepared: 2026-12-08
Scope: Blocker 2. Read-only evidence; no taps, no monitoring, Production Auto
Accept OFF.

## Observed production behaviour

In the 30-minute window:

- 25 Rapido detections, `actionTarget=false` for **25/25**, `action=null`.
- OCR candidate logs: `confirm=false label=null` for Rapido offers.
- Uber by contrast: `actionTarget=true` 17/17, `action=MATCH`.

So Rapido offers were detected (fare/eligibility) but no action target was
ever resolved.

## Node-tree evidence (read-only)

Captured with `adb shell uiautomator dump` while `com.rapido.rider` was the top
activity (`.../.preorder.multi.presentation.activity.OrderAcceptanceActivity`).
The visible content was the captain idle shell (`Searching for orders...`,
`0 Orders`, `Refresh`), not a live offer card.

- Total nodes: 37
- Text nodes: 7 — `Services`, `Go To`, `Searching for orders...`, `Refresh`,
  `0 Orders`, `Home`, `Orders`
- Content-description nodes: **0**
- Resource IDs present: only `android:id/content`,
  `com.rapido.rider:id/action_bar_root`
- Clickable nodes: `android.view.View` only, all with **empty** text,
  content-desc and resource-id (NAF)
- Classes include `androidx.compose.ui.platform.ComposeView`

The earlier home snapshot (`evidence/dual_platform_20261208_081958/
rapido_foreground2.xml`) shows the same pattern: every clickable node is
`text="" content-desc=""` and marked NAF.

## Interpretation

Rapido's UI (Compose-based) does not publish semantics for the accept control:
no stable text, no content-desc, no resource-id. OCR likewise produced no
accepted label (`label=null`), and the accept control is very likely an icon or
an unlabelled Compose node.

Therefore **no real, stable, permitted target can be identified** from the
available evidence. Per the task constraint, screen coordinates must not be
guessed and no speculative tap path may be added.

## Safe hardening implemented (label-only)

`ActionLabelPolicy` (new) centralises label recognition:

- Latin `MATCH` / `CONFIRM` / `ACCEPT`
- Tamil `ஏற்றுக்கொள்`, stored as escaped code points
  (`\u0B8F\u0BB1\u0BCD...`) so encoding cannot alter it, matched as a whole
  whitespace-delimited token (so `ஏற்றுக்கொள்ள` does not match).

Service/Ocr changes:

- `actionLabelFor` and `OcrOfferPolicy.actionLabel` delegate to the policy.
- `collectText` now also requires `node.isEnabled`, so a disabled button is
  never considered actionable.
- `findOcrActionTarget` now rejects **ambiguous** crops (more than one distinct
  action label) instead of picking one; several glyphs of the same label are
  still one target.

These changes only activate when a genuine label exists. They do not invent a
Rapido target and do not tap anything.

## Gap

An offer-time node/OCR capture was not available: the dump landed on the idle
"Searching for orders..." shell. The `findOcrActionTarget` ambiguity guard is
compile-checked but not unit-tested because it depends on Google ML Kit `Text`
objects; `ActionLabelPolicy` is unit-tested (5 tests).
