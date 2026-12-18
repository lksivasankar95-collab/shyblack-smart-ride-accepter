# ShyBlack public website + APK download + app links — 2026-12-18

Labels: **PRODUCTION** (checked over HTTPS on the live site), **LOCAL**, **WIDGET/UNIT**, **BUILD**.

## Decisions (owner, 2026-12-18)

- The brief assumed automatic acceptance is hard-blocked. The code says otherwise
  (`ComplianceGate.PLATFORM_ACCEPTANCE_AUTHORIZED = true`; the LIVE ₹69 product is
  `auto_accept_24h`). Owner chose **"disclose, don't promote"**: marketing is about detection
  and filtering; one Features section and the Privacy Policy honestly describe the optional,
  paid, off-by-default automation (automatic acceptance, auto reject, multi-clicker).
- Public APK is signed with the existing release key (QA key, SHA-256 `9a964a13…515239`), so
  public users and the owner's phone share one update path.

## 1–4. Website

| Item | Value |
|---|---|
| Production URL | **https://shyblack-trading-intelli-3ce5b.web.app/** (Firebase Hosting default domain; no custom domain is configured) |
| Hosting | Firebase Hosting, project `shyblack-trading-intelli-3ce5b`, site `shyblack-trading-intelli-3ce5b`, public dir `website/` |
| Deploy | `firebase deploy --only hosting` — release complete (functions not deployed; `PAYMENT_MODE` untouched = live) |
| Replaced | the previous one-page site (13 Dec) on the same site; its content is in git history. Old anchors `/#privacy`, `/#terms`, `/#refund`, `/#contact` forward to the new pages |
| Pages | `/` · `/features` · `/how-it-works` · `/download` · `/faq` · `/privacy` · `/terms` · `/refund` · `/contact` (+ 404) |
| Source | `tools/website/build.mjs` (generator), `site.css`, `og.png`; output in `website/` |

## 5–7. SEO

- Unique title + meta description per page, canonical URLs on `web.app`, Open Graph + Twitter
  card (1200×630 `og.png`), `lang`, viewport, one `h1`, landmarks, alt text, no `noindex`
  (404 only), `.html` URLs 301 → clean URLs, HTTP → HTTPS 301.
- Structured data (accurate only): Organization, WebSite, SoftwareApplication (free download,
  no ratings), FAQPage.
- `robots.txt` (allow all + sitemap) and `sitemap.xml` (9 URLs).
- Lighthouse 12, mobile, PRODUCTION: `/` Perf 93 · A11y 100 · BP 100 · SEO 100;
  `/download` 100/100/100/100; `/privacy` 100/100/100/100.
- **Search Console: NOT verified, sitemap NOT submitted, indexing NOT requested** — no access
  from this machine. Steps in §15. No indexing or ranking is claimed.

## 8–10. APK

| Item | Value |
|---|---|
| Download page | https://shyblack-trading-intelli-3ce5b.web.app/download |
| Stable link | https://shyblack-trading-intelli-3ce5b.web.app/download/latest.apk → 302 → versioned file |
| Versioned file | https://shyblack-trading-intelli-3ce5b.web.app/downloads/shyblack-smart-ride-accepter-1.0.37.apk |
| Version | 1.0.37 (version code 39) |
| Size | 92,441,303 bytes (88.2 MB) |
| SHA-256 | `6044b656f585d994d1a33db8aca2a5eb39dbdd235977b9e3aa52b49a084ee402` |
| Signing | APK Signature Scheme v2, single signer, cert SHA-256 `9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239` (CN=SIVA, OU=SHYBLACK) — owner's release key labelled QA; **not** a debug key; `application-debuggable` absent |
| Staging guard | `tools/website/stage-apk.mjs` refuses wrong package, debuggable builds, failed signature, or a different signer |
| Secrets in APK | 0 of 5 Razorpay secret values / live key id found |
| Served | HTTP 200, `Content-Type: application/vnd.android.package-archive`, `Content-Disposition: attachment`; downloaded bytes' SHA-256 equals the build (PRODUCTION) |
| Git | `website/downloads/` is gitignored (APK not in the public repo) |

## 11. Flutter

- New `lib/features/settings/official_links_card.dart` in Settings → About: Official website,
  Download latest version, Privacy policy, Help & support, Share app, Installed version.
- `MainActivity`: `openOfficialLink` (external browser; only the ShyBlack site or `t.me`) and
  `getAppVersion`. No new permissions. The hard-coded "v1.0.0" label now shows the real version.
- Tests: **424/424 pass** (419 + 5 new in `test/official_links_test.dart`), `flutter analyze`
  no issues. Release build 1.0.37+39 OK (entitlement public key length 124).

## 12. Website tests

| Test | Result |
|---|---|
| `node tools/website/test.mjs` (LOCAL) | PASS 407/407 |
| `node tools/website/test.mjs https://shyblack-trading-intelli-3ce5b.web.app` (PRODUCTION) | **PASS 407/407** — status codes, titles/descriptions unique, canonical, OG, JSON-LD, alt, link text, disclaimer, no guarantee claims, no secrets, every internal link, robots, sitemap, 404 + noindex, `.html` redirect, release.json, latest.apk redirect, APK 200 + content-type + size + SHA-256 |
| `node tools/website/mobile-check.mjs <prod> …` (PRODUCTION, Chrome device emulation) | **PASS 36/36** — 9 pages × phone 390, small phone 360, tablet 800, desktop 1366: no horizontal overflow, mobile menu shown below 860 px |
| Lighthouse (PRODUCTION) | see §5 |

### Verified claims (checked in code before publishing)

- Firestore `(default)` database location: `asia-south1` (Privacy "Mumbai region" is accurate).
- Auto reject and the multi-clicker are also blocked during phone calls and in protected
  payment/UPI apps (`AutoRejectPolicy`, `MultiClickerPolicy`), and both require
  `EntitlementGate.isValid` — the same ₹69 pass as automatic acceptance.
- Porter, Namma Yatri and inDrive are described as experimental and not yet tested on real
  offers (no real offer has been captured yet).

## 13. Installation

**BLOCKED** — 1.0.37 is verified for signature, package, debuggable flag and secrets only;
it has **not been launched on any device yet** (it adds the native `openOfficialLink` and
`getAppVersion` methods). Do not share the download link until it installs and starts cleanly
on the phone. Fallback if it fails: delete `tools/website/release.json`, run
`node tools/website/build.mjs`, `firebase deploy --only hosting` — the Download page then shows
the "no verified release" notice. The phone is not connected (`adb devices` empty). Earlier today the USB link
dropped during transfers. Phone is still on 1.0.35+37 (data intact).

## 14. Screenshots

`reports/WEBSITE/screenshots/` — production, phone/tablet/desktop × home, features, download,
privacy (12 PNGs).

## 15. Remaining manual actions

1. **Connect the phone** (stable cable/port) → install 1.0.37 and check the About links.
2. **App screenshots on the website**: none yet (no rider data may be published). Open
   ShyBlack's Settings, Rules per platform and Subscription screens while connected; they will
   be captured with `screencap`, reviewed for personal data, and added via
   `tools/website/screens.json`.
3. **Google Search Console** (owner's Google account):
   1. https://search.google.com/search-console → Add property → **URL prefix** →
      `https://shyblack-trading-intelli-3ce5b.web.app/` (a Domain property is impossible: no
      DNS control over `web.app`).
   2. Choose **HTML tag**, copy only the `content="…"` token and send it; it will be added as
      `<meta name="google-site-verification">` and redeployed. Then click **Verify**.
   3. Sitemaps → submit `https://shyblack-trading-intelli-3ce5b.web.app/sitemap.xml`.
   4. URL Inspection → `/` → Request indexing.
4. **App icon uses Uber, Rapido and Ola logos** (`mipmap-*/ic_launcher.png`). The website does
   not use it, but the icon itself is a trademark risk; replacing it is recommended.
5. **Review the Refund policy wording** (written from the current payment behaviour; no
   time limits were invented).
6. Optional: a custom domain would rank and look better than `*.web.app`.
