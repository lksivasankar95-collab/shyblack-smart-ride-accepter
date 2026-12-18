# Admin roles and per-user Razorpay mode: report (2026-12-18)

Status: **implemented and tested, NOT deployed.** The functions deploy is waiting for owner approval.
Labels: UNIT, EMULATOR, REAL (production data, read back).

## Design

| Item | Rule |
|---|---|
| Roles | `normal_user` (default) and `admin_user`. |
| Source of truth | The Firestore `users/{uid}.role` AND the Firebase custom claim `admin: true` must agree. If they disagree, the result is `role_conflict`: no admin rights and no payments (fail closed). |
| Assignment | New users get `normal_user` / `live` / `active` in `startSession`, on the server. An existing role is never changed by signing in. Roles change only through the `adminSetRole` callable (Admin SDK). |
| Client input | Ignored. Any `role` or `paymentMode` the client sends is never read. The mode comes from the verified ID token plus Firestore. |
| Payment mode | Admin uses Razorpay **TEST** keys. A normal user uses `PAYMENT_MODE` (**LIVE** in production). Mode is chosen per call, not globally. |
| Grants | A captured payment grants access only if its mode equals the payer's current trusted mode. TEST money never grants to a normal user. LIVE money never grants to an admin (it is recorded only). |
| Admin's existing LIVE pass | It stays valid until it expires (owner decision). No TEST purchase is allowed over it. |
| Role change safety | Admin only. Requires a sign-in within the last 5 minutes (`auth_time`). The last admin cannot be removed (`meta/admins` index). On demotion, refresh tokens are revoked. Every change is written to `roleAudit` (who, when, from, to). Setting the same role again repairs a role/claim mismatch. |
| Transient lookup failure | Throws. The payment transaction aborts with nothing recorded: the webhook returns 500 and Razorpay redelivers; `verifyPayment` leaves the payment pending. A real capture is never lost. |
| AutoPay | The scheduler runs per mode with that mode's keys. A debit is skipped (`payer_mode_changed`) if the payer's role changed. LIVE AutoPay is still disabled (`AUTOPAY_ENABLED`). |
| Firestore rules | Unchanged except for a comment. Every client write was already denied; `meta` and `roleAudit` fall under deny-all. The admin claim grants nothing in the rules. |

## Files changed

Backend:
- `functions/src/core/roles.ts`: new.
- `functions/src/core/config.ts`
- `functions/src/core/model.ts`
- `functions/src/core/common.ts`
- `functions/src/core/mode.ts`
- `functions/src/core/service.ts`
- `functions/src/core/autopay.ts`
- `functions/src/index.ts`: caller resolution, per-caller `deps()`, `payerMode`, admin callables `adminListUsers` / `adminSetRole` / `adminRoleHistory`, scheduler runs both modes.

Backend tests:
- `functions/test/roles.test.ts`: new, 22 tests.
- `functions/test/{autopay,mode,service}.test.ts`: fixtures only.

Rules:
- `firestore.rules`: comment only.
- `firestore-rules-test/test/rules.test.mjs`: +4 tests.

Flutter:
- `lib/features/admin/admin_api.dart`: new.
- `lib/features/admin/admin_users_page.dart`: new.
- `lib/features/settings/settings_page.dart`: admin entry shown only when the server says admin.
- `lib/features/subscription/subscription_models.dart`: `isAdmin`, error texts.
- `lib/features/subscription/subscription_api.dart`: one forced ID-token refresh on `role_conflict`.
- `test/admin_users_page_test.dart`: new, 3 tests.
- `pubspec.yaml`: 1.0.39+41.

## Test results

| Suite | Result | Label |
|---|---|---|
| Functions (`npm test`) | 99/99 pass (22 new role tests) | UNIT |
| Firestore rules (emulator) | 15/15 pass (4 new) | EMULATOR |
| Role wiring, real functions in the emulator: admin and normal user, claims, promote/demote, last admin, conflict | 21/21 pass | EMULATOR |
| Flutter `flutter test` | 427/427 pass; `flutter analyze` clean | UNIT |
| Kotlin `testDebugUnitTest` | 695/695 pass | UNIT |

The emulator check ran with `PAYMENT_MODE=live` and **dummy LIVE keys**, so LIVE Razorpay was unreachable. Only one genuine Razorpay TEST order was created, by the admin; it was not paid. The temp files were removed and `.env.local` was restored.

## Production change already made (owner request, step 3)

The script verified, then set:
- **Checks passed:** the email matches the owner-approved UID (`V4c5…`, full value kept locally); emailVerified; not disabled; the Firestore role is exactly `admin_user`; no admin index existed yet.
- **What was set:**
  - custom claim `{admin: true}`;
  - `meta/admins = [owner UID]`;
  - `paymentMode: "test"` (display only);
  - a `roleAudit` entry with reason `owner_bootstrap`.

The readback confirmed every value (REAL). The audit afterwards shows 4 auth users and exactly 1 with a claim and 1 with a role. Payment collections were unchanged: payments 29, mandates 2, renewals 0, webhookEvents 12.

**Rollback:** remove the claim (`setCustomUserClaims(uid, {})`). The currently deployed backend ignores both the role and the claim.

## Deploy plan (needs approval)

1. Done: the admin bootstrap above. It had to come first, because the new backend treats a role without a claim as a conflict.
2. `firebase deploy --only functions --project shyblack-trading-intelli-3ce5b`. This deploys 12 existing functions plus 3 new admin callables.
   - Unchanged: `PAYMENT_MODE` (live), every secret, webhook URLs and secrets, `AUTOPAY_ENABLED`.
3. Rules: no deploy needed (comment-only change).
4. After the deploy, run a read-only smoke test. The LIVE webhook should still answer `missing_signature`. An admin sign-in should show TEST mode; a normal account should still show LIVE.
5. App 1.0.39+41: install only with your separate approval.

**Rollback:** redeploy the previous functions from git commit `f0acf09` (`git stash` / checkout of `functions/`, then deploy). No data migration is needed. The new fields are additive.

## Known limits

- A demoted admin cannot cancel a leftover TEST mandate from the app, because their mode is now LIVE. Its debits are skipped (`payer_mode_changed`). It is TEST money only.
- After a role change, the user's app picks up the claim on its next token refresh (within 1 h). The app forces one refresh automatically on `role_conflict`.
- `adminListUsers` lists the first 100 users, or does an exact-match search by email or UID.

## APK 1.0.39+41 (built, NOT installed, NOT published)

| Check | Result |
|---|---|
| File | `build/app/outputs/flutter-apk/app-release.apk`, 92,441,467 bytes |
| SHA-256 | `ffbcd6377c98f0f3136a100b97803275e23b63f4bde003854fcd1cc9a427eb82` |
| Signer (v2) | QA cert `9a964a13…f515239` (same key as the phone's build) |
| Package / version | `com.shyblack.shyblack_smart_ride_accepter`, 1.0.39 (41), not debuggable |
| Secret scan | 0 Razorpay keys, secrets or private keys in the APK |

The APK also contains the uncommitted 1.0.38 speed fix. It must not be installed before the functions deploy: the admin screen calls the new admin callables, which return not-found until they are deployed.
