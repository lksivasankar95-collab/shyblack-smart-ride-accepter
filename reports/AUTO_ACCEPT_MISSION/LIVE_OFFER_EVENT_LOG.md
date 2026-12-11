# Live Offer Event Log

Label: **REAL DEVICE** (moto g57 power, ZN5224DQ2V). Source: `logs/live_logcat.txt` (Log.i lines from the release build), the ShyBlack notifications in `live/offer_watch.log`, and screenshots in `live/shots/` and `shots/`.
Rider addresses visible in the Uber screenshots are **private**. Do not commit `live/shots/` or `shots/`.

Gaps in coverage: between 06:56 and 06:58:51 the logcat capture was stopped by host memory pressure. Before build 1.0.3 the `detect` decision line was `Log.d` and was stripped in release, so for offers before 07:03 only the ShyBlack notification, the screenshot and any `accept-*` lines are available.

| Time (+0530) | Platform | Fare | Pickup shown | Build | ShyBlack decision | Action | Platform result |
|---|---|---|---|---|---|---|---|
| 06:47:48 | Uber (overlay over Home) | ₹76.60 | 2 min (0 km) | 1.0.2 | Eligible alert; dispatch `not_reached`: "0 km" parsed as invalid, so pickup counted as missing (fail closed) | No tap | Offer expired untouched |
| 06:49:17 / 06:50:40 | Uber | (same offer, repeat alerts) | — | 1.0.2 | Duplicate | No tap | — |
| 06:53:03.525 | Uber (overlay over ShyBlack UI) | ₹67.43 | 4 min (0.2 km) | 1.0.2 | ELIGIBLE, decision true, gate allowed | **Gesture tap** on Match at (541,2226), OCR target, 326 ms after event, gesture completed in 106 ms | **Ignored by Uber**: card and countdown unchanged at +0.5/1.5/3/5 s (`shots/accept_065305_*`); verify UNVERIFIED ×10 |
| 06:54:23.327 | Uber (overlay) | ₹92.78 | 3 min (0.2 km) | 1.0.2 | ELIGIBLE | **Gesture tap** at (539,2267), 363 ms after event, completed in 88 ms | **Ignored by Uber** (`shots/accept_065425_*`); verify UNVERIFIED ×10 |
| 07:07:58.536 | Uber (overlay over Home) | ₹76.88 | (first read failed) | 1.0.3 | `pickupStatus=EXTRACTION_FAILED`: fail closed, `not_reached` | No tap | — |
| 07:08:48.811 | Uber (same offer, next frame) | ₹76.88 | 0 km (ETA rule) | 1.0.3 | `pickupKm=0.0 KNOWN_DISTANCE`, ELIGIBLE, decision true | **Gesture tap** at (541,2226), 453 ms after event, completed in 108 ms | **Ignored by Uber**: verify UNVERIFIED ×10; Uber returned to "You're online" (`live/shots/070911.png`) |
| 07:09:14 to 07:09:27 | Uber | ₹76.88 | 0 km | 1.0.3 | 15 repeat detections, all `duplicate=true`, so no re-tap (dedupe works) | No tap | — |
| whole session | Rapido | — | — | — | No Rapido offer seen. Rapido's "Waiting for orders" service was gone by 07:20, so the Captain was probably offline | — | Not tested |
| whole session | Ola | — | — | — | Account under document review (mission 1) | — | BLOCKED |

App switching seen in this session (the phone was also in normal use): Home, ShyBlack, Uber (foreground at 06:56 and 07:09), Photos, Porter, back to Home. Accessibility stayed bound (capabilities=161) and monitoring stayed RUNNING throughout (`live/offer_watch.log` `live=` lines). The Uber overlays were detected over Home, over ShyBlack and over Uber itself. WhatsApp and Chrome were not opened. I did not operate the driver's apps to stage switches.
