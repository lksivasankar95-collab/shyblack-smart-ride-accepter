# Security Audit

Audit date: 2026-12-04

## Security posture

- No backend, network client, API credential, hardcoded secret, cleartext endpoint, or remote upload path was found.
- SQLite and `SharedPreferences` use application-private storage. Android backup is disabled.
- Screenshots used for native OCR are processed in memory and recycled; the Flutter detection-lab temporary file is deleted in `finally`.
- Pending intents are explicit and immutable. The foreground service is not exported. The accessibility service is exported only with Android's `BIND_ACCESSIBILITY_SERVICE` permission.
- The exported launcher activity no longer honors operator-control extras in non-debuggable builds.
- Rider/passenger package visibility was removed; only driver apps needed for notification navigation remain queried.

## Sensitive permissions/capabilities

| Capability | Need and status |
|---|---|
| Accessibility service | Core detection capability; high trust. Retrieves windows and can take screenshots. Android user consent is mandatory and not bypassed. |
| `SYSTEM_ALERT_WINDOW` | Used by the floating control panel. Permission is checked through Android settings. |
| Foreground service + special use | Declared with a specific subtype and non-exported service for continuous monitoring. |
| Notifications | Runtime handling exists for Android 13+. Fare/platform can appear in user-visible notifications; lock-screen exposure follows user/system notification settings. |

No gesture-dispatch capability is declared. Real actions use a clickable accessibility node only after the independent gate. `realPlatformActionsAllowed` remains false by default and test mode forcibly resets it to false.

## Play Protect and policy

Accessibility plus overlays can legitimately trigger Play Protect, banking-app, OEM, or store-policy warnings. This audit did not hide capabilities, suppress security systems, or attempt evasion. Distribution requires transparent disclosure, accessibility-policy eligibility, privacy documentation, and store review.

## Remaining security risks

- A rooted/debuggable device can inspect private data and alter preferences; this is outside normal Android isolation.
- Accessibility/OCR necessarily observes visible ride-app content. Minimize retention and disclose behavior.
- Release currently uses debug signing in Gradle. This is a deployment blocker; signing credentials were not changed because authorization/credentials were not provided.
- No device or Play Protect classification test was possible in this environment.

## PHASE 2 VALIDATION

### Production signing workflow

Release builds no longer use Android's debug signing key. The authorized release environment must provide:

- `SHYBLACK_KEYSTORE_PATH`: absolute path to a protected keystore outside the repository.
- `SHYBLACK_KEY_ALIAS`: authorized signing alias.
- `SHYBLACK_KEYSTORE_PASSWORD`: injected by the CI secret store or protected terminal session.
- `SHYBLACK_KEY_PASSWORD`: injected by the same secure mechanism.

Authorized one-time keystore creation may use Android Studio or `keytool`, for example:

```text
keytool -genkeypair -v -keystore <secure-external-path> -alias <authorized-alias> -keyalg RSA -keysize 4096 -validity 10000
```

Passwords must be entered interactively or supplied by the organization secret manager, never placed in command history, Gradle files, `.env` files, or source control. Back up the keystore and recovery material in the approved credential vault. Losing it can prevent future application updates.

The keystore extensions and `key.properties` are already ignored. This audit did not create credentials, a keystore, or a signed artifact. Real platform actions remain disabled.

## PHASE 3 VALIDATION

No production signing variables or credentials are present, so release signing remains correctly blocked. The connected device authorized ADB during this phase, but the audited package is not installed. No permission was granted, no private application data was read, no ride app was launched, and no real or simulated acceptance action was attempted.

`realPlatformActionsAllowed` remains false. The environment-only signing model and debug-key prohibition remain unchanged.
