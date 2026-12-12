# V2: Accessibility OFF/ON

Method: `settings delete/put secure enabled_accessibility_services`. The original value held one entry (ShyBlack only); it was saved locally and restored byte-for-byte (`restored_exactly=yes`). No UI taps. Pill read from a cropped screenshot of ShyBlack's own status pill (`ui/`).

| Time (UTC) | Action / observation | Evidence type |
|---|---|---|
| 04:07:27.880 | ShyBlack removed from enabled services | ADB |
| +5 s | service unbound; process 10429 and FGS still alive | ADB |
| 04:08:20 | pill **"ACCESSIBILITY OFF" (amber)** | REAL-DEVICE UI (`ui/V2_pill_a11y_off.png`) |
| 04:08:29.400 | original setting restored | ADB |
| 04:08:32 | service bound again (~3 s) | ADB |
| 04:08:45 | pill **"MONITORING" (green)** | REAL-DEVICE UI (`ui/V2_pill_a11y_on.png`) |
| 09:38:34 IST (04:08:34Z) | natural Rapido offer decided 2 s after rebind | natural offer |

**Verdict: PASS.**

One capture during this step was occluded by a Rapido card showing addresses. It was deleted immediately; an occlusion guard was then added (light-pixel check) and discarded 4 further occluded captures unseen.
