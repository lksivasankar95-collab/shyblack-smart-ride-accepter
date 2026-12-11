# Competitor Comparison (Phase 1)

Researched 2026-12-11 from public web pages and one public GitHub repository.

Evidence classes:
- **A**: verified source code.
- **B**: developer marketing claim.
- **C**: real-device evidence.
- **D**: unknown or undocumented.

No competitor was installed or run on our device. **No class C evidence exists for any competitor.**

## 1. RideClicker (https://rideclicker.com/)

| Item | Finding | Class |
|---|---|---|
| Platforms | Rapido, Ola, Uber, Porter, each marked "✓ Active" | B |
| Mechanism | "Android's built-in Accessibility Service … to read and tap the accept button" | B |
| OCR / nodes / coordinates | not stated | D |
| Duplicates, expiry, verification, retries | not stated | D |
| Android versions | "Works on any Android phone, no rooting required" (no version given) | B |
| Distribution | sideloaded APK from the website, not Google Play; paid via UPI recharge | B |
| Social proof | "10,000+ drivers", "4.8 average". The page says of its testimonials: "Sample feedback … Real reviews to be added". The Uber testimonial is therefore **not real evidence**. | B (self-declared placeholder) |
| Disclaimer | "use it at your own discretion in line with your driver app's terms of service" | B |

**Assessment:** the claim that it accepts on Uber is unsupported. The source is closed, there are no verifiable reviews, and nothing addresses Android 16/17 restrictions.

## 2. Auto Ride Accepter (`arovant.system.helper`, Google Play)
The page fetch returned only the title, "Auto Ride Accepter – Apps on Google Play".

Description, permissions, data safety, install counts and reviews were **not obtained**. Everything about it is class **D**.

## 3. Driver Accept (`com.driveraccept`, Google Play)
The page fetch returned only the title. Everything about it is class **D**.

## 4. Jeeny Auto-Clicker (https://github.com/iHakawaTi/Jeeny-Auto-Clicker)

| Item | Finding | Class |
|---|---|---|
| Platform | Jeeny only (`me.com.easytaxista`) plus a Chrome test mock. **Not Uber, Rapido or Ola.** | A |
| Stack | Flutter + Kotlin AccessibilityService + Supabase; README badge "API 21+"; MIT; 0 stars, 0 forks, 4 commits | A |
| Offer detection | Node tree (`rootInActiveWindow`, `event.source`, all `windows` roots). Regex over `text` and `contentDescription`, gated on keywords such as "accept" and "pickup". **No OCR.** | A |
| Button identification | Substring match on about 20 labels, plus `viewIdResourceName` keywords (`accept_button`, `btn_accept`) | A |
| Click order | 1. `ACTION_CLICK` on the node. 2. `ACTION_CLICK` on a clickable ancestor (≤10 levels). 3. `ACTION_CLICK` on the node again. 4. `dispatchGesture` with a **1 ms stroke** at the node centre, for certain labels. | A |
| The 1 ms stroke | Its comment calls this a "trick" so that apps "with strict touch handlers register it as a genuine instantaneous tap". This is an attempt to slip past an app's touch validation. | A |
| Duplicates | 800 ms debounce only | A |
| Expiry, verification, retries | none visible | A |
| Provenance | Code comments say the logic mirrors "SmartCaptain's" **decompiled** `RideAutomationCoordinator` | A |
| Disclaimer | "may violate that platform's Terms of Service"; "no responsibility for account suspensions" | A |

**Assessment:** this is the only competitor whose code can be read.
- It works where the target app **exposes accessibility nodes** (Jeeny), and it clicks with `ACTION_CLICK` first.
- It does not show acceptance on Uber.
- Its 1 ms "trick" is a circumvention tactic that ShyBlack must not copy (see ANDROID_INPUT_RESEARCH.md).

## 5. Other tools found (marketing only, class B/D)
- **Muver** (`taxi.muver.driver`): an Accessibility Service to "emulate gestures (swipes) to auto accept and decline incoming orders" and read notifications.
- **Maxymo**: a support article says auto-accept needs the user to "set up touch locations" manually, "for advanced users only". These are fixed coordinates, not button detection.
- No public GitHub project for Uber, Rapido or Ola **driver** auto-accept was found. The Medium article "How I Automated Booking OLA CABS" automates the *rider* app, not driver acceptance.

## Comparison with ShyBlack

| Capability | RideClicker | Jeeny AC | Maxymo/Muver | **ShyBlack** |
|---|---|---|---|---|
| Source available | no | yes | no | yes |
| Detection | D | a11y nodes | D / notifications | a11y nodes + **ML Kit OCR** fallback |
| Button location | D | node text / id | **manual fixed coordinates** (Maxymo) | node, or OCR label → pixel button bounds, re-verified |
| Click method | "tap" (D) | ACTION_CLICK → 1 ms gesture | gestures | ACTION_CLICK (node) or 100 ms gesture (OCR) |
| Fare/distance filter | B | regex | B | extractor with misread recovery; pickup limit; fail-closed |
| Duplicate prevention | D | 800 ms debounce | D | deterministic offer identity + TTL + one-tap-per-offer |
| Expiry / stale checks | D | none | D | settle re-check, window freshness, stale-offer cancel |
| Independent acceptance verification | D | none | D | OCR/a11y verify loop; only CONFIRMED counts |
| Real-device Uber acceptance shown | claimed only (B) | no | claimed (B) | **no: 0/11; Uber ignores the tap** (C) |

**Bottom line:**
- No competitor provides verifiable evidence of automated acceptance on **Uber**, and none addresses Android 16/17 data-sensitivity rules.
- The one readable implementation (Jeeny) relies on the target app exposing nodes. Its only extra technique is a touch-validation evasion.
- ShyBlack's validation, dedupe and verification are already more thorough than anything public.

Sources:
- https://rideclicker.com/
- https://play.google.com/store/apps/details?id=arovant.system.helper
- https://play.google.com/store/apps/details?id=com.driveraccept
- https://github.com/iHakawaTi/Jeeny-Auto-Clicker
- https://apkcombo.com/muver/taxi.muver.driver/
- https://maxymo.zendesk.com/hc/en-us/articles/27904661145367
- https://medium.com/android-news/how-i-automated-booking-ola-cabs-7d0483975b48
