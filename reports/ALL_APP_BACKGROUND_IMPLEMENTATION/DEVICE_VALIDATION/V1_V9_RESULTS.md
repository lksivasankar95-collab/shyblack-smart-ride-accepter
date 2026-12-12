# V1–V9 Results: moto g57 power, Android 17 (API 37), DEBUG BUILD — NOT RELEASE

Build: `app-debug.apk` SHA-256 `f598e7688c0f46cb2265227adf7c32b5e50e85501a745a8e8f4191e3f2dccc53`, installed 09:27:30 IST with data kept.

Evidence types:
- **UI** = cropped screenshot of ShyBlack's own status pill (`ui/`);
- **ADB** = runtime state;
- **OFFER** = naturally received offer in logcat;
- **UNIT** = tests only.

| Step | Verdict | Evidence |
|---|---|---|
| V1 Dashboard ACTIVE | **PASS** | UI `ui/V1_pill.png` + ADB inputs |
| V2 Accessibility off/on | **PASS** | UI ×2 + ADB; offer 2 s after rebind |
| V3 Notifications off/on | **PASS** | UI ×2 + ADB; revocation kills and restarts the process |
| V4 Chrome | **PASS** | OFFER (₹72 eligible, blocked) |
| V4 WhatsApp | **PASS** | OFFER (Uber ₹36 via OCR) |
| V4 YouTube | **PASS** | OFFER (Uber ₹36 via OCR) |
| V4 Dialer | **PASS** | OFFER (re-sighting, duplicate) |
| V4 Instagram | **BLOCKED** | not installed |
| V5 Locked, screen on | **PASS** (node text); OCR **NOT VERIFIED** | OFFER ₹96 `screen=locked` |
| V6 Screen off ≥10 min | **BLOCKED** | unplugged requirement + run stopped |
| V7 Event/battery measurement | **NOT VERIFIED** | not in this run's scope list |
| V8 Recents / force-stop | **PASS** (truthful state); recovery needs the user | UI + ADB |
| V9 Reboot | **BLOCKED** | run stopped; PIN requires a genuine user unlock |
| Dashboard counters | Explained (historical; test-mode offers excluded) | DB + prefs |
| Safety gate | **PASS** | 0 real dispatch lines; all eligible offers blocked |
