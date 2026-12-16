# Dependency Audit

## Added
| Artifact | Version | Scope | Source |
|---|---|---|---|
| `dev.rikka.shizuku:api` | 13.1.5 | implementation | Maven Central (official RikkaApps) |
| `dev.rikka.shizuku:provider` | 13.1.5 | implementation | Maven Central (official RikkaApps) |
| Transitive: `dev.rikka.shizuku:aidl`, `dev.rikka.shizuku:shared` 13.1.5; `androidx.annotation:annotation` 1.3.0 (runtime) | | | Maven Central |

## Verification (2026-12-16)
- **Latest version:** `https://repo1.maven.org/maven2/dev/rikka/shizuku/api/maven-metadata.xml` lists `<latest>13.1.5</latest>` and `<release>13.1.5</release>`, `lastUpdated 20230921012957`. The provider metadata is identical. 13.1.5 is the newest official API, about 3 years old.
- **AAR contents** (downloaded to the scratchpad and inspected; not executed):
  - `api` manifest has `minSdkVersion 24`. ShyBlack's minSdk is 28, so it is compatible.
  - `provider` manifest has `minSdkVersion 23`. It adds `<uses-permission moe.shizuku.manager.permission.API_V23>` and meta-data `moe.shizuku.client.V3_SUPPORT=true`.
  - `proguard.txt` keeps `moe.shizuku.api.BinderContainer` and its `CREATOR`. The R8 result is in TEST_RESULTS.md.
- **Public API checked with `javap`:** `rikka.shizuku.Shizuku` exposes `pingBinder`, `getVersion`, `isPreV11`, `getUid`, `getSELinuxContext`, `getServerPatchVersion`, `checkSelfPermission`, `shouldShowRequestPermissionRationale`, `requestPermission`, `checkRemotePermission`, the listeners, `bindUserService`, `transactRemote` and `exit`. There is **no public `newProcess`** in 13.x. ShyBlack uses none of `bindUserService`, `transactRemote` or `exit`, and the `ShizukuSafetyTest` source scan enforces this.
- **Provider behaviour** (`javap -c`):
  - `onCreate` calls `Sui.isSui()` / `Sui.init(packageName)` unless `disableAutomaticSuiInitialization()` is called first.
  - On phones without Sui this is a single binder lookup that does nothing.
  - Turning it off needs code that runs before providers, i.e. a custom `Application` class. That class does not exist and would touch unrelated startup code, so the behaviour is left at the library default and documented here.

## Not added
- No unofficial Shizuku fork, no Shizuku APK, and no installation on the phone.
- No Flutter plugin. The Dart side uses only `flutter/services.dart`.

## APK size
Debug APK: 216,133,207 bytes, SHA-256 `8e37ea8fc376cb3bf400ecbc0b9242d7a84422948e73c32f7b8cfccdf355ca30`. No size baseline was built for comparison. The Shizuku AARs total about 58 KB compressed.
