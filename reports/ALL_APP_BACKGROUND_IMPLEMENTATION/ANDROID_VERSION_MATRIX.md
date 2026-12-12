# Android Version Matrix

App: `minSdk 28` (Android 9), `targetSdk 36`. **Only API 37 has been run on a real device.** Other rows are CODE analysis, not results.

| Android (API) | Detection (node text) | OCR fallback / OCR verification | FGS type | Notifications permission | Other relevant rules | Device evidence |
|---|---|---|---|---|---|---|
| 9 (28) | Yes | **No** (`takeScreenshot` needs 30) → CAPABILITY_RESTRICTED | plain FGS | not runtime | `isBackgroundRestricted` available | none |
| 10 (29) | Yes | **No** → CAPABILITY_RESTRICTED | plain | not runtime | — | none |
| 11 (30) | Yes | Yes | plain | not runtime | a11y screenshots introduced | none |
| 12 (31–32) | Yes | Yes | plain | not runtime | FGS start-from-background limits (a11y-bound app exempt in practice; unverified) | none |
| 13 (33) | Yes | Yes | plain | **runtime** (PERMISSION_MISSING if denied) | — | none |
| 14 (34) | Yes | Yes | **specialUse** required | runtime | FGS type enforcement | none |
| 15–16 (35–36) | Yes | Yes | specialUse | runtime | stricter background start | none |
| 17 (37) | Yes | Yes | specialUse | runtime | — | **REAL DEVICE**: moto g57 power, build A171WAAH.31-9-17 |
