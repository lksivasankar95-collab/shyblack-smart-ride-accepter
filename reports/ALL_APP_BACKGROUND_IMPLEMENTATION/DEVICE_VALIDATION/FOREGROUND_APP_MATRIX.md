# V4: Other Foreground Apps (natural offers only)

Apps were brought forward with launcher/`DIAL` intents (no taps; the Dialer opened empty, no call). The foreground was sampled every 4–5 s and recorded only as expected / ride app / other. No app content was captured. Logs: `logs/V4_*.txt`.

| Foreground app | In front at offer time | Offer(s) processed | Pipeline evidence | Verdict |
|---|---|---|---|---|
| Chrome | yes (34/36 samples) | Rapido ₹72, pickup 0.4 km, 09:42:58 | event → package `com.rapido.rider` → window root → node text → parsed → eligible → decision; gate **blocked** | **PASS** (natural offer) |
| WhatsApp | yes (6/6, retry window) | Rapido ₹33 re-sightings (duplicate=true) 09:48:39/48; **Uber ₹36 via OCR** 09:48:58 (new) | OCR path, pickup 1.0 km, ignored (below minimum) | **PASS** (natural offer) |
| YouTube | yes (6/6, retry window) | Uber ₹36 via OCR 09:49:10 (pickup extraction failed → ignored) | OCR path | **PASS** (natural offer) |
| Dialer | yes at the sample after the offer (09:47:16) | Rapido ₹33 re-sighting 09:47:12 (duplicate=true) | full parse + decision; continuing card first seen 09:46:52 | **PASS** (natural offer, re-sighting) |
| Instagram | — | — | not installed; not installed by the operator | **BLOCKED** |

Notes:
- The first YouTube attempt failed: the `$` in the activity name was expanded by the device shell. The WhatsApp attempt lost the foreground after ~10 s to other activity on the phone. Both were retried successfully.
- Skip reasons in the window: ride windows `short-text` (idle bubbles), `root`; non-ride windows `null-root` only (no text read).
- One Uber offer produced 4 records (09:48:58–09:49:10). Duplicate detection misses here too (same identity root cause as the ₹94 incident).
