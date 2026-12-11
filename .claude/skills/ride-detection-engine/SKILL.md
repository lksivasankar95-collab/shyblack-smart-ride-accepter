---
name: ride-detection-engine
description: Work on how ShyBlack finds Uber, Rapido and Ola driver offers, covering accessibility event handling, window enumeration, node-text collection, foreground and background (overlay/home-screen) detection, the periodic tick, the screenshot + ML Kit OCR fallback, OCR sanitization, platform attribution and detection reliability. Use when offers are missed, falsely detected, detected late, or when OCR misbehaves.
---

# Ride Detection Engine

## Objective
Every genuine offer from an enabled platform is identified once, quickly, and attributed to the
correct platform. Non-offers (own UI, payment apps, launcher, other apps, idle ride screens) are never
recorded as offers.

## When to use
- "Offer not detected", "detected twice", "detected from home screen / overlay fails", "OCR wrong".
- Changes to `ShyBlackAccessibilityService` capture/inspect paths, `WindowInspectionPolicy`,
  `WindowSelectionPolicy` (`OcrTargetSelector`), `OcrOfferPolicy`, `DetectionCadence`,
  `OfferIntakeGuard`, `TextNormalizer`, `RidePlatform` package/keyword lists, `UberOrderDetectionEngine.isUberOrderText`.
- Fare values and eligibility: use `fare-validation-engine`.

## Pipeline (verify against code before relying on it)
1. `onAccessibilityEvent` → package resolution → self-package skip → ride-context record →
   UPI/secure-app gating → `isMonitoringActive()` → platform enabled → non-ride events throttled (800 ms).
2. `captureScreen` on main looper: `inspectRelevantWindows()` (all `getWindows()` roots + `rootInActiveWindow`,
   only ride packages traversed, `collectText` depth ≤ 48, ≤ 6000 chars, password nodes skipped).
3. Per snapshot: `WindowInspectionPolicy.shouldInspect` → min text → expired → platform enabled →
   offer test (Uber: `UberOrderDetectionEngine.isUberOrderText` with action required; others
   `FareExtractor.looksLikeOffer`) → `guard.tryBegin` → `worker.execute(evaluateAndRecord)`.
4. No relevant snapshot: OCR plan (`OcrTargetSelector.select`) → `tryOcrFallback` (API 30+,
   `takeScreenshot`, crop, mask own panel, ML Kit Latin) → `OcrOfferPolicy.sanitize/isGenuineCandidate`
   → `recordOcrDetection` → `evaluateAndRecord`. Otherwise retry up to 3 times, 80 ms apart.
5. Periodic tick (800 ms) re-runs capture while ride context is < 1 h old.

Known defects to account for: H1 (null-root OCR branch unreachable), H2 (continuous OCR),
H5/H6 (threads, prefs I/O), M3 (action node choice). See `project-audit/references/known-issues.md`.

## Required inspection steps
1. Read the pipeline sections above in the current code, and confirm line ranges.
2. Read the related unit tests (`WindowInspectionPolicyTest`, `WindowSelectionPolicyTest`, `OcrOfferPolicyTest`,
   `UberOrderDetectionEngineTest`, `DetectionCadenceTest`, `OfferIntakeGuardTest`).
3. Collect evidence for the reported symptom: logcat `ShyBlackDiag` lines `node-skip … reason=`,
   `win-summary`, `win#`, `ocr-target#`, `ocr-start`, `ocr-text`, `ocr-reject`, `detect offerId=`,
   and the Diagnostics screen / `getDiagnostics` counters (`ocrRejectionCount`, `lastOcrRejection`, `windowInspection`).
4. Get a real UI dump of the offer screen if possible (`uiautomator dump`) to see what the tree exposes.

## Workflow
1. Classify the symptom using the `node-skip` reason or the OCR rejection reason (`no-verified-window`,
   `platform-mismatch`, `short-ocr-text`, `not-offer`, `in-flight`, `screenshot-failure`, …).
2. Reproduce with a captured text sample as a JVM unit test of the relevant policy (sanitize PII in fixtures).
3. Fix in the pure policy when possible; touch the service only for plumbing.
4. Preserve attribution rules: platform derives only from the verified window/root package; titles,
   foreground app and OCR text never assign a platform.
5. Re-run Gradle tests; then validate on device with `real-device-testing` (label results).

## Safety restrictions
- Never inspect or OCR ShyBlack's own windows, protected payment apps, IMEs, or System UI as offers.
- Never broaden package lists to rider/passenger apps (`com.ubercab`, `com.rapido.passenger`, Ola customer app).
- OCR bitmaps must stay transient (never written to disk, never uploaded). OCR text must not be logged with PII.
- Do not lower detection coverage to save battery. Coordinate trade-offs with `performance-optimization`.

## Validation checklist
- [ ] Regression test reproduces the original miss/false positive and now passes.
- [ ] All Kotlin unit tests pass.
- [ ] Negative cases tested: own panel text, payment app, idle ride screen, expired offer, disabled platform.
- [ ] Device evidence (if claimed) shows `detect offerId=` for a genuine offer with REAL DEVICE label and timestamp.
- [ ] Latency recorded (`eventToIdentifiedMs`, `totalMs` from `ShyBlackTiming`).

## Expected deliverables
Root-cause statement, changed files, new tests, before/after detection evidence, latency numbers.

## Failure handling
- Tree exposes no text and OCR never runs: suspect H1; confirm from `win#… root=false` lines before changing code.
- Cannot obtain a genuine offer: say so and do not substitute synthetic screens as proof of device success.
- OCR misreads: capture `ocr-text` lengths and sanitized samples; adjust `OcrOfferPolicy`/misread recovery with tests.

## Example triggers
- "Uber offers on the home screen aren't detected."
- "Rapido Tamil offers are missed."
- "Our floating panel's ₹50 is being detected as an offer."
- "Why does OCR run every second while Uber is idle?"
