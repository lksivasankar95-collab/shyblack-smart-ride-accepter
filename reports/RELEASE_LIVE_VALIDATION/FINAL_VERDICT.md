# Final verdict: release APK live device test

Date: 2026-12-12. **Overall: BLOCKED at step 2 (release signing not configured).**

| Step | Result | Evidence type |
|---|---|---|
| 1 Pre-build checks | **PASS** (signing **BLOCKED**) | BUILD + UNIT: analyze clean, Flutter 274/274, Kotlin 351/351, no safety or eligibility file changed |
| 2 Build release APK | **BLOCKED** | BUILD: `:app:packageRelease` signing gate, exit 1 |
| 3 Install on device | **NOT DONE** | REAL DEVICE preflight only (debug build installed) |
| 4 Permission preflight | **PASS for the installed debug build** | REAL DEVICE |
| 5 Live testing | **NOT TESTED** | none |
| 6 Reports | done | this folder |

**Nothing was fabricated.** The stale Dec-11 QA-signed release APK was **not** installed or presented as this build.

## To unblock (owner actions)

1. **Provide release signing in your own environment.** Do not paste passwords into chat. For example, in PowerShell before the build:
   ```
   $env:SHYBLACK_KEYSTORE_PATH="<path to .jks>"; $env:SHYBLACK_KEY_ALIAS="<alias>"
   $env:SHYBLACK_KEYSTORE_PASSWORD="<...>"; $env:SHYBLACK_KEY_PASSWORD="<...>"
   ```
   Or set them as User environment variables and restart the session. Also state whether the key is the QA key (CN=ShyBlack E2E) or a production key.
2. **Authorize the switch from debug to release.** It needs one uninstall of the debug build, which wipes its (near-empty, today-only) data and its permissions; they must be re-granted afterwards. Alternatively, keep testing on the debug build, labelled as such.
