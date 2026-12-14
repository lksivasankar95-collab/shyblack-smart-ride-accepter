# External Project Audit — 2026-12-13

Scope: the three references named in the task. Sources were read directly; nothing was copied.

## 1. SmartDrivo — `github.com/webkaleem-creator/smartdrivo`

**NOT INSPECTABLE.**

- `git clone` and the GitHub API both return **HTTP 404 "Repository not found"**.
- The owner account exists (`/users/webkaleem-creator` returns HTTP 200) but has no public repositories.
- The repository is therefore private, renamed or deleted. No source, README or license could be read, and no claim about it is made in this audit.

## 2. Rider — `github.com/syed-roshan01/rider`

Public, Java plus smali, **no license file** (`license: null`), last push 2026-10-23.

### What it actually is (evidence from the tree, not the README)

- `app/original/Ride Accepter-v6.apk` plus `app/original/META-INF/ANDROID.RSA` / `.SF`: the original vendor build and its signature.
- `app/apktool.yml` and **20,298 `.smali` files**: an apktool decompilation. Class names are obfuscated (`app/smali/a/ۥۦۥۡ.smali`), and the original package is `com.auto.accept` (`RideAcceptorService.smali`).
- `app/assets/protected_by_np/ApkControlFlowConfusion_8.0_…txt`: a commercial obfuscator marker from the original vendor.
- `app/patch-fragments/*.smali` and `app/build.ps1 verify` (a "byte-identical round-trip vs Ride Accepter-v6.apk" check): the workflow is to patch someone else's binary and re-sign it with a debug key.
- The README says the core was "reconstructed from the shipped v6 build". The licensing layer (`license/`, `api/`, `supabase/`) is new.

**Conclusion: a modified, re-signed copy of a third-party commercial app, with no license grant.** None of its code or resources can be reused in ShyBlack; doing so would copy copyrighted, unlicensed code. Only two small hand-written Java files were read, to understand the technique.

### Technique (from `TapActuator.java`, `OfferExtractor.java`, `accessibility_service_config.xml`)

| Area | Rider | Notes |
|---|---|---|
| Packages | 10+ apps (Ola, Uber, Rapido, Zomato, Swiggy…) | keyword lists in obfuscated smali |
| Events | `typeWindowStateChanged\|typeWindowContentChanged\|typeNotificationStateChanged`, `notificationTimeout=0`, `flagRetrieveInteractiveWindows` | the same family ShyBlack uses |
| Traversal | recursive `getText`/`getContentDescription`, depth ≤ 25 | no OCR anywhere, so it is blind to Uber's card, whose text is not in the tree |
| Fare | the largest `₹/$/€` number on screen | ShyBlack's `FareExtractor` is stricter: promo and per-km exclusion, ambiguity fails closed |
| Distance | the first two short "km/m" chips in visual order = pickup, drop | the same idea as ShyBlack's `pair_order` |
| Button | a node whose text contains "take/accept/confirm" | — |
| Action | (1) `ACTION_CLICK` on the clickable ancestor, (2) a 60 ms `dispatchGesture` at the label centre, (3) up to 3 retries | ShyBlack has the same two paths, plus authorization, freshness and window checks first |
| Duplicates | a static `lastKey` with a **1200 ms** window | weaker than ShyBlack's persisted 60 s single-flight claim |
| Confirmation | "the accept label is gone after 700 ms" is logged as **`ACCEPTED`** | **unsafe**: an expired, declined or auto-dismissed card also removes the label. ShyBlack never treats a disappearance alone as acceptance |
| **Uber/Ola** | Source comment: *"works on Rapido with no Shizuku (Shizuku stays the Ola/Uber fallback where apps block synthetic clicks)"*. README: *"install/grant Shizuku (or use the ADB fallback) for tap injection"* | **This independently confirms our Uber finding**: the author also saw Uber (and reports Ola) ignore accessibility taps, and works around it with shell-level input injection |

### Why the Shizuku/ADB technique is not adopted

- It injects input through a shell-privileged channel precisely because the platform ignores accessibility-service input. That defeats a platform restriction, which the task (Phase 3, Phase 6) and `CLAUDE.md` rule 6 forbid.
- It needs Shizuku or wireless-ADB pairing on the driver's phone. That is a large security downgrade (shell-level input to every app, including UPI apps), and ShyBlack's UPI/secure-app protections could not cover it.

## 3. Reddit `r/tasker` 1hafl6t (AutoInput and Uber)

**NOT READ.** reddit.com refuses automated fetching in this environment, so the thread content is unknown and is not used as evidence. If the owner pastes the thread text, it can be added.

## 4. Comparison table

| Area | ShyBlack (existing) | External | Real difference | Evidence it works | Safe / policy-compatible | Adopt? |
|---|---|---|---|---|---|---|
| Uber offer reading | a11y text, plus ML Kit OCR when the tree is text-blind (U1/U2 fixes) | Rider: tree text only | Rider cannot read Uber's card at all | ShyBlack: live Uber detections 12-08 (17 action targets), 12-13 | yes | **keep ours** |
| Fare parsing | `FareExtractor`: ambiguity fails closed, promo and per-km exclusion | the largest currency number | Rider can pick a promo or a surge figure | ShyBlack unit suite | yes | **keep ours** |
| Accept action | node `ACTION_CLICK`, else gesture at the verified target | the same two steps plus 3 blind retries | no new technique | — | yes (ours) | **no change** |
| Uber/Ola tap delivery | accessibility gesture only | **Shizuku/ADB input injection** | shell-level injection to bypass the app ignoring a11y input | the author's comment only; not verified by us | **no**: bypasses a platform restriction and weakens device security | **REJECT** |
| Duplicate prevention | persisted single-flight claim (60 s), offer dedupe | a 1.2 s static key | ours is stronger | ShyBlack D1/AR1 tests | yes | **keep ours** |
| Acceptance confirmation | platform phrases, a11y plus OCR, never "gone = accepted" | "label gone = ACCEPTED" | Rider over-reports acceptances | — | Rider's rule is misleading | **REJECT** |
| Futile-retry handling | before UC1: one tap per Uber offer, forever | 3 retries per offer | neither stopped retrying an app that ignores taps | ShyBlack device logs: 0/9 Uber taps took effect | stopping is safe | **NEW: UC1** (see IMPLEMENTATION_DETAILS.md) |
| License | ShyBlack proprietary | Rider: none (decompiled third-party APK) | — | — | **incompatible** | **no code reuse** |
