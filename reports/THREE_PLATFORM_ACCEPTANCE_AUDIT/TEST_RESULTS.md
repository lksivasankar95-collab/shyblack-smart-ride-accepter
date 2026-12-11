# Test Results (build 1.0.5+7)

| Suite | Command | Result | Label | Log |
|---|---|---|---|---|
| Static analysis | `flutter analyze` | **No issues found** (exit 0) | UNIT/static | `reports/UBER_MATCH_BUTTON_FIX/logs/analyze.txt` |
| Dart/Flutter | `flutter test` | **134 passed, 0 failed** | UNIT | `…/logs/flutter_test.txt` |
| Kotlin JVM | `gradlew :app:testDebugUnitTest` | **284 tests, 0 failures, 0 errors, 0 skipped** (32 suites; counted from JUnit XML). Was 274; +10 new | UNIT | `…/logs/kotlin_test.txt` |
| Release build | `flutter build apk --release` (env signing) | Built, 82.5 MB, apksigner verifies, cert SHA-256 `cbec7421…63a6` | build | `…/logs/release_build.txt`, `…/logs/apk_info.txt` |
| Install | `adb install -r` | Success. Device APK SHA-256 = built APK SHA-256 `4d779d79f8ad9cc2e8a611b70c176f10b903ad43fdaf1387a91bad4740338423`. a11y bound (capabilities=161), both services running | REAL DEVICE | `…/logs/install.txt` |

## New regression tests (`GestureSettlePolicyTest`, all pass)
1. Card still sliding up (2267 → 2226) → RECHECK, not tap.
2. Settled card at the same position → DISPATCH.
3. Offer gone before dispatch → CANCEL.
4. Different fare (different offer) → CANCEL.
5. Different accept label → CANCEL.
6. Unknown expected fare → never taps.
7. Unreadable fare frame → RECHECK, then CANCEL at the budget.
8. Card that never settles → CANCEL after the recheck budget.
9. Movement exactly at the 8 px tolerance → DISPATCH.
10. OCR text of a still-showing Uber card → STILL_OFFERING (never CONFIRMED).

## Button identification with legitimate evidence
- Uber: the real device logs show OCR locating "Match" inside Uber's window on 8 genuine offer instances, and the settle re-capture agreeing within 0–1 px on 4 of them.
- Rapido / Ola: there is no legitimate offer-screen evidence with auto-accept on. No synthetic screens were used as proof.

## Not covered
- The `ShyBlackAccessibilityService` dispatch and verification glue still has no instrumented test (existing known issue).
- Passing tests do **not** make the project complete; see `FINAL_VERDICT.md`.
