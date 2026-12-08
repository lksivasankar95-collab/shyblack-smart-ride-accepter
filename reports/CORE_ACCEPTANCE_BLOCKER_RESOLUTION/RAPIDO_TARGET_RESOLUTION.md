# Rapido Target Resolution

Prepared: 2026-12-08
Scope: Blocker 2 outcome.

## Result: BLOCKED

No real, stable, permitted Rapido accept target could be identified.

Evidence:

- 25/25 live Rapido detections had `actionTarget=false`, `action=null`.
- OCR candidate `confirm=false`, `label=null`.
- `uiautomator dump` of the Rapido `OrderAcceptanceActivity`: 37 nodes,
  0 content-descriptions, only framework/app root resource-ids, clickable
  nodes are empty NAF `android.view.View`, `ComposeView` present.
- No live offer card was on screen during the read-only capture (idle
  "Searching for orders..." shell), so an offer-time target could not be
  captured.

## Decision

- Do **not** guess coordinates.
- Do **not** add a hidden/speculative tap region.
- Keep the existing fail-safe: with no action target, `hasActionTarget=false`;
  dispatch is `no_action_target` and no tap occurs.
- Production Auto Accept remains OFF, so no real action is authorised anyway.

## What was delivered instead

Label-only, non-speculative hardening (see `RAPIDO_ACCEPT_TARGET_ANALYSIS.md`):

- Tamil accept token `ஏற்றுக்கொள்` recognised as `CONFIRM`, whole-token match,
  encoding-safe escaped code points.
- Disabled nodes excluded (`node.isEnabled` required).
- Ambiguous OCR crops rejected.
- New tests: `ActionLabelPolicyTest` (5).

## What would unblock it

Any one of:

1. An offer-time node dump showing a stable, enabled, clickable accept control
   with a stable resource-id or content-desc.
2. OCR reliably reading a visible accept label (English `Accept`/`Confirm`/
   `Match` or Tamil `ஏற்றுக்கொள்`) inside the captured crop, with a unique
   candidate (ambiguity guard passes).
3. A sanctioned platform API / intent (preferred over gesture tapping).

Until then, `RAPIDO_TARGET_RESOLUTION` stays **BLOCKED**, and
`REAL_PLATFORM_ACCEPTANCE` stays **NOT_TESTED**.
