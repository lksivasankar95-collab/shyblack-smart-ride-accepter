# Accessibility node capture (REAL DEVICE)

ShyBlack's per-window diagnostic (`win-large`, sizes and flags only) during the offers:

| Window (type 3 = overlay) | Seen | Root available | Tree text length |
|---|---|---|---|
| `com.ubercab.driver`, bottom card 0,1439–1080,2350 | 13 | **yes** | **18 characters** |
| `com.ubercab.driver`, same bounds | 5 | no | — |
| `com.ubercab.driver`, tall card 0,115–1080,2350 | 5 | no | — |
| unattributed (`pkg=null`), 0,115–1080,2350, provisional Uber | 5 | no | — |
| `com.ubercab.driver`, small 0,2013–1080,2350 | 3 | no | — |
| `com.ubercab.driver` base app window, full screen | 3 | yes | 187 characters (map/status screen, not the card) |

`uber-ocr-gated … textBlind=true` at 03:59:21, 04:01:41 and 04:03:41: the card window's tree text was below 6 characters.

**System window list at 04:03:22** (`dumpsys window windows`, kept locally): Uber's card is `ty=APPLICATION_OVERLAY`, `gr=BOTTOM`, flags `NOT_FOCUSABLE LAYOUT_IN_SCREEN WATCH_OUTSIDE_TOUCH HARDWARE_ACCELERATED`, with no `SECURE` flag. A second small Uber overlay (949×206, `NOT_TOUCH_MODAL`) was also present. Chrome was the focused app.

## Answer: was Match exposed to ShyBlack's AccessibilityService?
**No.** The card window either had no root or its whole tree held 18 characters, too few for a fare, distances and a "Match" label. Every tap target came from OCR (`path=gesture`, `boundsSource=button`), and no node target was ever produced. ShyBlack does not log node counts or class names, so the 18 characters cannot be broken down further without new diagnostics.
