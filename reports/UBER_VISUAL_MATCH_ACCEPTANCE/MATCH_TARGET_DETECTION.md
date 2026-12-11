# Match Target Detection

## Label (what is tapped)
`findOcrActionTarget` (CODE):
- ML Kit OCR of Uber's own card window, with ShyBlack windows masked.
- Exactly one whole line must equal an allowlisted label ("Match"). Negative words are rejected, and two or more candidates means no target.
- The tap point is the label box centre plus the crop offset. The label box is now kept in `GestureTarget.labelBox` (screen coordinates).
- Before the tap, `settleAndDispatchGesture` re-captures the crop. It dispatches only if the same label is at the same position (±8 px) with the same fare (`GestureSettlePolicy`).

## Button bounds (what the green box shows), new in 1.0.6
`MatchButtonBounds.detect` (pure; `accessibility/MatchButtonBounds.kt`):
- **Input frame:** the same screenshot the settle decision was made on.
- **Seeds:** points 6 px left and right of the label. Both must be light (luma ≥ 128). Uber's bar is light grey in two shades (timer); the card is dark.
- **Growth:** grows left, right, up and down while light. It tolerates ≤2 px anti-aliasing gaps. Vertical extent is the smaller of the two sides.
- **Acceptance:** the result must contain the label, be at least 2× the label width, and have a height between 1× and 8× the label height. Otherwise it returns null.
- **Fallback:** the indicator falls back to the label box and says so (`boundsSource=label`). If there is no label box either, there is **no tap** (`failed_target_bounds_unknown`).

## Evidence
| Check | Result | Label |
|---|---|---|
| Synthetic grids: two-shade bar, any timer split, 1 px seam, dark background, neighbouring light chip, too-tall area, edge label, real proportions | 8/8 detection tests pass (plus 2 geometry tests) | UNIT `MatchButtonBoundsTest` |
| Algorithm run on a genuine Uber frame (07:47:56, `accept_074756_+0.5s.png`), label = dark text near (539,2225) → (497,2215)–(584,2237) | Button **(66,2169)–(1014,2284), 948×115**. The green outline traces Uber's Match bar exactly, both timer shades included (`offline_button_bounds_real_frame.png`) | OFFLINE (real frame) |
| Bug found by that run | The bar is 5.2× the tight text height. The first limit (5×) would have rejected it, so it was raised to 8× with a regression test | UNIT |
| Live on-device box | Not yet observed (needs auto-accept ON during a genuine offer) | — |
