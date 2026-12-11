# Live Test Log — REAL DEVICE (moto g57 power, Android 17)

Uber online; Rapido offline (not waited for); Ola under review. The driver was present and had authorized automatic acceptance.

| Time | Event |
|---|---|
| 07:46:28 | 1.0.5+7 installed in place |
| 07:47:19 | Auto-accept enabled through the Settings dialog |
| 07:47:54.335 | Genuine Uber offer ₹78.08, pickup 0 km (2 min), eligible, `actionTarget=true` |
| 07:47:54.507 | `accept-settle` DISPATCH (539,2225)→(539,2225), fare match |
| 07:47:54.543 | `accept-dispatch` path=gesture x=539 y=2225, one tap |
| 07:47:54.648 | Gesture completed (141 ms) |
| 07:47:55–07:48:00 | `accept-verify` source=ocr STILL_OFFERING ×10. Card gone at +5 s |
| 07:49:38 | Same trip re-offered (new instance). Settle DISPATCH (539,2225). One tap, completed 143 ms. Verify STILL_OFFERING ×8, final UNVERIFIED |
| 07:54:04 | Same trip. Settle re-read fare never matched (4 frames) → CANCEL, **no tap**. ShyBlack Settings was in the foreground (my UI check), so this is operator interference; fail-closed |
| 07:51:08 | Same trip re-offered. Settle DISPATCH (541,2226). One tap, completed 129 ms. Verify STILL_OFFERING ×10 |
| 07:55:00 | Same trip. Settle DISPATCH (539,2225). One tap, completed 423 ms. Verify STILL_OFFERING ×10 |

- No crash (`AndroidRuntime` 0 lines).
- Excerpt: `logs/live_1.0.5_accept_lines.txt`.
- Screenshots: `../AUTO_ACCEPT_MISSION/shots/accept_0747*`, `accept_0749*`, `accept_0751*`. They contain rider addresses, so they are local evidence only.
