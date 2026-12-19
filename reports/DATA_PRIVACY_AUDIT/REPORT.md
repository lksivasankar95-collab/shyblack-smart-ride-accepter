# Local data privacy audit and third-party disclaimer (2026-12-19, 1.0.42+44)

The owner's permanent rule is that all ride-related data stays on the device and the backend is for payments only. It is recorded in `CLAUDE.md` and is release-blocking.

Labels: **UNIT** (static source scan and tests), **BUILD**. There was no device action.

## 1. Data-flow audit

| Outbound path | What it sends | Ride data? |
|---|---|---|
| `lib/features/subscription/subscription_api.dart` (Firebase callable functions) | `sessionId`, Razorpay `orderId`/`paymentId`/`signature`, AutoPay flags | **No** |
| `lib/features/admin/admin_api.dart` | Admin user `query`, `uid`, `role` | **No** |
| `android/.../entitlement/EntitlementRefresher.kt` (HTTPS `getEntitlement`) | Firebase ID token and `sessionId` | **No** |
| Firebase Auth (Google Sign-In) | Account sign-in | **No** |
| Diagnostics export | Clipboard only, user-initiated, allow-listed and redacted fields (`DiagnosticsExport`) | Stays local unless the user shares it |
| Android backup / device transfer | `allowBackup="false"`; `data_extraction_rules.xml` excludes root, file, database, sharedpref and external | **No** |

Other checks:
- **Backend** (`functions/src`): it uses Firestore collections for users, sessions, entitlements, payments, mandates, renewals and admin roles. It has no ride fields: the scan for fare, pickup, OCR, addresses, acceptance and attempt names is empty. `firestore.rules` denies everything else by default.
- **Packages:** no analytics, crash-reporting, cloud database, `http` or `dio` package in either `pubspec.yaml` or Gradle.
- **Not verified:** whether Google ML Kit's bundled on-device text recognition sends SDK usage metrics to Google. Recognition itself runs on the device, and ShyBlack never passes OCR text or images to any network API.

### Gap found and fixed

The v9 history tables (`acceptance_events`, `action_attempts`, `action_provider_diagnostics`) were not covered by:
- the 30-day retention;
- "Clear ride history";
- `deleteOlderThan`.

They now follow the same on-device retention and clearing as `offers` (`SqliteRideOfferRepository`, UNIT tested).

## 2. Honest reinstall and deletion wording

The in-app `docs/legal/PRIVACY_POLICY.md` and `website/privacy.html` now say:
- ride history, action history and diagnostics are on the phone only;
- they are deleted automatically after 30 days, and pickup/drop text after 7 days;
- they are excluded from cloud backup and device transfer, so clearing app data, uninstalling or changing phones deletes them permanently;
- we cannot restore them because we never receive them.

The previous text ("until you clear it in the app or uninstall") left out the automatic 30-day deletion.

## 3. Third-Party Ride Platform Disclaimer

The owner's text, verbatim:
- in the app: `docs/legal/THIRD_PARTY_PLATFORM_DISCLAIMER.md` as `Policy.disclaimer`, which appears under Subscription → Policies, plus a Settings → About tile and `Disclosures.thirdPartyDisclaimer`;
- on the website: a "Third-Party Ride Platform Disclaimer" section in `website/terms.html`.

**Note for the owner.** The disclaimer says the app uses Accessibility "to identify and display ride-offer information". ShyBlack also taps accept buttons when the optional Automatic acceptance, Auto reject or Multi-clicker features are on. The website FAQ and the in-app `Disclosures.platformPolicy` say this, but the disclaimer itself does not. Consider adding a sentence such as "and, when you enable optional automation features, to tap buttons in the ride app on your behalf". It was not changed without the owner's approval.

## 4. Guard test

`test/data_privacy_guard_test.dart` (7 tests) fails the build if:
- any Dart or Kotlin file outside the three payment/account files uses a network API;
- those files reference ride storage;
- analytics, crash-reporting or cloud-database packages are added;
- backend code gains ride-history fields;
- backup exclusions are removed;
- the disclaimer is missing from the app or the website.

## 5. Results

| Check | Result |
|---|---|
| `flutter analyze` | No issues |
| Flutter tests | **445 / 445 passed** (+7 guard/disclaimer, +3 retention) |
| Kotlin tests | No Kotlin changed in this step; last run 732 / 732 (1.0.41) |
| Release | 1.0.42+44, see `RELEASE_SHA256.txt` |

## 6. Files changed

- `CLAUDE.md`: Local data privacy section.
- `lib/data/repositories/sqlite_ride_offer_repository.dart`: v9 tables added to retention, clear and deleteOlderThan.
- `lib/core/compliance.dart`: `thirdPartyDisclaimer`.
- `lib/features/subscription/policy_page.dart`: `Policy.disclaimer`.
- `lib/features/settings/settings_page.dart`: About tile.
- `docs/legal/THIRD_PARTY_PLATFORM_DISCLAIMER.md`: new.
- `docs/legal/PRIVACY_POLICY.md`: data row and retention.
- `website/terms.html`, `website/privacy.html`.
- `test/data_privacy_guard_test.dart`: new.
- `test/multi_platform_engine_test.dart`: retention tests.
- `pubspec.yaml`: 1.0.42+44.
