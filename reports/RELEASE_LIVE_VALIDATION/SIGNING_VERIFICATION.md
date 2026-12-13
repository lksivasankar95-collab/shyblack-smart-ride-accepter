# Signing Verification

No secret values were read, printed or stored. Only presence (SET/unset) and file paths were checked.

## Exact missing configuration
| Variable read by `android/app/build.gradle.kts` | Process env | Windows User / Machine env |
|---|---|---|
| `SHYBLACK_KEYSTORE_PATH` | unset | unset |
| `SHYBLACK_KEY_ALIAS` | unset | unset |
| `SHYBLACK_KEYSTORE_PASSWORD` | unset | unset |
| `SHYBLACK_KEY_PASSWORD` | unset | unset |

**Name mismatch:** the task names `SHYBLACK_STORE_PASSWORD`, but the build reads **`SHYBLACK_KEYSTORE_PASSWORD`**. Setting only `SHYBLACK_STORE_PASSWORD` would still fail. No untracked `android/key.properties` exists.

## Keystores found on this PC (identity NOT chosen by Claude)
| Path | Note |
|---|---|
| `C:\Users\acer\shyblack-release-signing\shyblack-release-new.jks` | name suggests the ShyBlack release key. **Owner must confirm** |
| `C:\Users\acer\shyblack-release-signing\backup\shyBlackMoneyTracker-old-20261025-153840.jks` | name suggests a different app (Money Tracker) |
| `C:\Users\acer\Downloads\shyBlackMoneyTracker.jks` | same |
| `evidence\usb_e2e_20261204_200917\shyblack_e2e_release.jks` | **QA E2E test key (CN=ShyBlack E2E, OU=QA). Must NOT be the release identity.** Git-ignored (`.gitignore:79 *.jks`) |

**Security finding:** the tracked file `evidence/usb_e2e_20261204_200917/keystore_generation.txt` is a UTF-16 PowerShell error transcript of the keytool command that created the QA key, and it includes a fragment of that command's password expression. It only concerns the QA key, but treat that key as compromised and never use it for release. Removing it from Git history needs an owner decision (history rewrite). It was not changed here.

## Device certificate
The installed app (`com.shyblack.shyblack_smart_ride_accepter` 1.0.14/16) is signed by **CN=Android Debug** (cert SHA-256 `454793cc3bc04b452b139f6b388b07822526fe7181d22aa5065fd452fd089e7c`). Any genuine release key differs, so `adb install -r` of a release APK will fail with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`.

## Keystore backup and recovery (no secrets)
- Keep **two offline copies** of the release `.jks` (e.g. an encrypted USB drive and an encrypted cloud vault) plus its alias. Store the passwords in a password manager, never in the repo, scripts or reports.
- Record the certificate SHA-256 (`keytool -list -v -keystore <path> -alias <alias>`) in `RELEASE_BUILD_REPORT.md` after the first release, so later builds can be checked against it.
- Losing the key means no future update can install over existing release installs (users must uninstall and lose data). Every future release must use the same key.

## Owner action to unblock (PowerShell, in the build terminal only, values typed by you)
```
$env:SHYBLACK_KEYSTORE_PATH = 'C:\Users\acer\shyblack-release-signing\<confirmed>.jks'
$env:SHYBLACK_KEY_ALIAS = '<alias>'
$env:SHYBLACK_KEYSTORE_PASSWORD = Read-Host 'store password'   # do not paste into chat
$env:SHYBLACK_KEY_PASSWORD = Read-Host 'key password'
```

**Verdict: BLOCKED** (credentials not configured; release identity not confirmed).
