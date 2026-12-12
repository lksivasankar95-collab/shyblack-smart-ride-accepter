# Diagnostics export privacy audit (Phase 3)

Date: 2026-12-12. Evidence level: **UNIT** (`test/diagnostics_export_test.dart`, 6 tests). The native `getDeviceReport` / `shareText` methods compile and are covered by the debug build, but have **not been run on a device**.

## 1. Design

- **Allow-list, not deny-list.** `DiagnosticsExport.build` copies only named keys: 24 device keys, 7 per-platform keys, 8 settings, 21 health counters and status codes, and 25 per-offer fields. A field added elsewhere in the app does not reach the export unless someone adds it here.
- **Second-line scrub.** Every string goes through `DiagnosticsRedactor.scrub` (emails, UUIDs, runs of 8+ digits) *before* non-code characters are stripped. Stripping first would turn `a@b.com` into `ab.com` and hide it from the detector; a test caught this order.
- **Leak gate before sharing.** The Diagnostics screen runs `findLeaks` on the final text and refuses to show Share or Copy if anything matches.
- **User-initiated only.** Nothing is uploaded. Share opens the Android chooser (`ACTION_SEND text/plain`). No new dependency, no FileProvider, no network permission.
- **Times rounded to the minute** (UTC). Offers are numbered `seq` 1..50; no id is exported.

## 2. Mission exclusion list

| Must exclude | How | Test |
|---|---|---|
| Credentials and tokens | Never read by native or Dart export code | `known` list check |
| Phone numbers | Not read; any 8+ digit run in a string is redacted | phone in `actionLabel` and `verificationEvidence` |
| Customer or driver names | No name field exists; free-text fields (`decisionReason`, `failureReason`, `lastError`, `lastDecisionReason`) are excluded | hostile values seeded, asserted absent |
| Exact pickup or drop locations | `pickupAddress`/`dropAddress` not exported; only `pickupKm` rounded to 0.1 | addresses seeded, asserted absent |
| Account identifiers | No serial, `ANDROID_ID` or account read (`deviceReport` has none); unknown device keys are dropped by the allow-list | `serial`, `androidId`, `accountEmail` seeded, asserted absent |
| Unnecessary screenshots or personal data | No images; `riderRating`, `paymentType`, `category`, `fingerprint`, `dedupeKey` and `lastEventPackage` (foreground app history) excluded | seeded, asserted absent |

## 3. Retained fields and why

| Field | Why it is needed | Risk |
|---|---|---|
| manufacturer, model, Android release/SDK, density, font scale | OEM / version / layout compatibility | Low: not unique to a person |
| app versions of ride apps and ShyBlack | Layout drift between versions | Low |
| a11y enabled/bound, overlay, notifications, battery optimization, background restriction, standby bucket | The main OEM failure causes | Low |
| fare (2 dp), confidence, eligibility, outcome, decision/dispatch/verification codes | The root-cause question itself | Low: a fare without time, place or person |
| `actionLabel` (letters only, ≤ 24 chars) | Diagnoses U5 (non-English button labels) | Low: digits and symbols stripped; a phone number cannot survive |
| `failed_foreground_platform_conflict:com.ubercab.driver` | Names the conflicting **ride app package**, not user data | Low |

## 4. Review of the produced export

The test builds an export from 60 hostile synthetic offers plus a hostile device map and snapshot. It asserts that none of the following appear:

- `+91 98765 43210`, `9876543210`, the email, the UUID
- `12 MG Road`, the full address, `Lake View`
- the dedupe key, the fingerprint, `ZN5224DQ2V`, the android id
- `com.whatsapp`, `4.87`, `Cash`, `Exception`

It also asserts that the useful signal is kept: the model, `sdkInt`, `decisionCode`, `ACTION_BLOCKED`, the conflict reason, `pickupKm 1.2`, the `Accept` label and the platform evidence.

**Residual risks** (documented, not hidden):

1. **Coarse identifiers.** Fare plus minute timestamps for 50 offers could in principle be matched against the ride platform's own records by someone who has those records. They are needed for the diagnosis, and the export is shared only by the user.
2. **`actionLabel` letters.** If an app put a person's name on the Accept button, the letters would survive. No such layout is known.
3. **Native report output not yet inspected on a real device.** `getDeviceReport` has been compiled but never run (no device attached).

## 5. Verdict

**PASS (UNIT).** The design and tests meet the exclusion list. On-device inspection of one real export is required before it is called complete in the field; see REMAINING_BLOCKERS.md.
