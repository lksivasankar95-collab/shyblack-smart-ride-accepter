// Builds the public ShyBlack website into ../../website (Firebase Hosting
// public dir). Static HTML, no runtime dependencies.
//
//   node tools/website/build.mjs
//
// Release metadata comes from tools/website/release.json, written by
// stage-apk.mjs from a verified release APK. Without it the Download page
// shows a "no release available" fallback and no download link.
import { copyFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const HERE = dirname(fileURLToPath(import.meta.url));
const OUT = join(HERE, "..", "..", "website");
export const SITE = "https://shyblack-trading-intelli-3ce5b.web.app";
const EMAIL = "shyblacktrader@gmail.com";
const TELEGRAM = "https://t.me/+4P_CvYDkLJAwNDg9";
const UPDATED = "19 December 2026";
const TERMS_UPDATED = "24 December 2026";
/** Refund policy text unchanged since the first release. */
const REFUND_UPDATED = "24 December 2026";
const RELEASE = existsSync(join(HERE, "release.json"))
  ? JSON.parse(readFileSync(join(HERE, "release.json"), "utf8"))
  : null;
const SHOTS = existsSync(join(HERE, "screens.json"))
  ? JSON.parse(readFileSync(join(HERE, "screens.json"), "utf8"))
  : [];

const esc = (s) => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;");

const NAV = [
  ["/", "Home"],
  ["/features", "Features"],
  ["/how-it-works", "How it works"],
  ["/faq", "FAQ"],
  ["/privacy", "Privacy"],
  ["/contact", "Support"],
];

const LOGO = `<svg width="34" height="34" viewBox="0 0 64 64" aria-hidden="true" focusable="false"><rect width="64" height="64" rx="16" fill="#0d1210" stroke="#39ff14" stroke-width="3"/><path d="M44 18H27a8 8 0 0 0 0 16h10a7 7 0 0 1 0 14H19" fill="none" stroke="#39ff14" stroke-width="7" stroke-linecap="round" stroke-linejoin="round"/></svg>`;

const DISCLAIMER = "ShyBlack is an independent third-party application. It is not affiliated with, endorsed by, or sponsored by Uber, Ola or Rapido.";

function layout(page) {
  const url = SITE + (page.path === "/" ? "/" : page.path);
  const ld = (page.jsonld ?? []).map((o) => `<script type="application/ld+json">${JSON.stringify(o)}</script>`).join("\n");
  const nav = NAV.map(([href, label]) =>
    `<li><a href="${href}"${href === page.path ? ' aria-current="page"' : ""}>${label}</a></li>`).join("");
  return `<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(page.title)}</title>
<meta name="description" content="${esc(page.description)}">
<link rel="canonical" href="${url}">
<meta name="robots" content="index, follow">
<meta name="theme-color" content="#050706">
<meta property="og:type" content="website">
<meta property="og:site_name" content="ShyBlack">
<meta property="og:title" content="${esc(page.title)}">
<meta property="og:description" content="${esc(page.description)}">
<meta property="og:url" content="${url}">
<meta property="og:image" content="${SITE}/assets/og.png">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="ShyBlack Smart Ride Accepter: smarter ride offer filtering for Android">
<meta name="twitter:card" content="summary_large_image">
<link rel="icon" href="/assets/favicon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/site.css">
${ld}
</head>
<body>
<a class="skip" href="#main">Skip to content</a>
<header class="site-header">
  <div class="wrap nav">
    <a class="brand" href="/" aria-label="ShyBlack home">${LOGO}<span>SHY<b>BLACK</b></span></a>
    <button class="nav-toggle" type="button" aria-expanded="false" aria-controls="menu">Menu</button>
    <ul class="menu" id="menu">${nav}<li><a class="cta-link" href="/download">Download APK</a></li></ul>
  </div>
</header>
<main id="main">
${page.body}
</main>
<footer class="site-footer">
  <div class="wrap">
    <nav aria-label="Footer">
      <a href="/download">Download</a><a href="/features">Features</a><a href="/how-it-works">How it works</a>
      <a href="/faq">FAQ</a><a href="/privacy">Privacy Policy</a><a href="/terms">Terms &amp; Conditions</a>
      <a href="/refund">Refund &amp; Cancellation</a><a href="/contact">Contact &amp; Support</a>
    </nav>
    <p class="disclaimer">${DISCLAIMER} Uber, Ola and Rapido are trademarks of their respective owners and are named only to describe compatibility.</p>
    <p>© 2026 ShyBlack. All rights reserved.</p>
  </div>
</footer>
<script>
(function(){var b=document.querySelector('.nav-toggle'),m=document.getElementById('menu');
if(b&&m){b.addEventListener('click',function(){var o=m.classList.toggle('open');b.setAttribute('aria-expanded',o?'true':'false');});}
${page.path === "/" ? "var h={'#privacy':'/privacy','#terms':'/terms','#refund':'/refund','#contact':'/contact'}[location.hash];if(h){location.replace(h);}" : ""}
})();
</script>
</body>
</html>
`;
}

const releaseRows = (r) => `
<table class="meta">
  <tr><th scope="row">Version</th><td>${esc(r.versionName)} (version code ${esc(r.versionCode)})</td></tr>
  <tr><th scope="row">Release date</th><td>${esc(r.releaseDate)}</td></tr>
  <tr><th scope="row">File</th><td class="mono">${esc(r.fileName)}</td></tr>
  <tr><th scope="row">Size</th><td>${(r.sizeBytes / 1048576).toFixed(1)} MB (${r.sizeBytes.toLocaleString("en-IN")} bytes)</td></tr>
  <tr><th scope="row">SHA-256 checksum</th><td class="mono">${esc(r.sha256)}</td></tr>
  <tr><th scope="row">Signing certificate (SHA-256)</th><td class="mono">${esc(r.signerSha256)}</td></tr>
  <tr><th scope="row">Requires</th><td>Android 9 or newer</td></tr>
</table>`;

/** "What's new" from release.json `notes` (plain strings; escaped). */
const releaseNotes = (r) => Array.isArray(r.notes) && r.notes.length > 0 ? `
  <h3 id="notes-h">What's new in ${esc(r.versionName)}</h3>
  <ul class="notes">${r.notes.map((n) => `<li>${esc(n)}</li>`).join("")}</ul>` : "";

const downloadButton = (label = "Download APK") => RELEASE
  ? `<a class="btn btn-primary" href="/download/latest.apk" download>${label} · v${esc(RELEASE.versionName)}</a>`
  : `<a class="btn" href="/download">Download (coming soon)</a>`;

const shotsSection = () => SHOTS.length === 0 ? "" : `
<section aria-labelledby="shots-h">
  <div class="wrap">
    <h2 id="shots-h">Inside the app</h2>
    <p class="muted">Real screens from the current release on an Android phone.</p>
    <div class="shots">
      ${SHOTS.map((s) => `<figure><img src="/assets/screens/${esc(s.file)}" alt="${esc(s.alt)}" width="${s.width}" height="${s.height}" loading="lazy"><figcaption>${esc(s.caption)}</figcaption></figure>`).join("\n      ")}
    </div>
  </div>
</section>`;

const ORG = { "@context": "https://schema.org", "@type": "Organization", name: "ShyBlack", url: SITE + "/", email: EMAIL };
const APP = {
  "@context": "https://schema.org",
  "@type": "SoftwareApplication",
  name: "ShyBlack Smart Ride Accepter",
  operatingSystem: "Android 9 or later",
  applicationCategory: "UtilitiesApplication",
  description: "On-device ride offer detection and fare filtering assistant for drivers on Android.",
  url: SITE + "/",
  downloadUrl: RELEASE ? SITE + "/download/latest.apk" : undefined,
  softwareVersion: RELEASE?.versionName,
  offers: { "@type": "Offer", price: "0", priceCurrency: "INR" },
  publisher: { "@type": "Organization", name: "ShyBlack" },
};

const FAQ = [
  ["Is ShyBlack an official Uber, Ola or Rapido app?", "No. ShyBlack is an independent third-party application. It is not affiliated with, endorsed by, or sponsored by Uber, Ola or Rapido."],
  ["Is ShyBlack affiliated with any ride-hailing platform?", "No. The platform names are used only to describe which driver apps ShyBlack can read offers from. ShyBlack has no partnership with any of them."],
  ["Which Android versions are supported?", "Android 9 (API level 28) or newer. The current release is developed and tested on a recent Motorola phone; behaviour can differ on other devices, manufacturer skins and driver-app versions."],
  ["Why does ShyBlack need the Accessibility permission?", "Android's Accessibility service is the only way for an app to read what another app shows on screen. ShyBlack uses it to read ride offer cards (fare, pickup distance) from supported driver apps, and to take a screenshot for on-device text recognition when the text cannot be read directly. If you turn on one of the optional paid features (automatic acceptance, auto reject or the multi-clicker), the same service is used to tap the driver app's buttons. ShyBlack ignores its own screens and payment apps."],
  ["How does fare filtering work?", "You set a minimum fare and a maximum pickup distance, either once for all apps or separately for each driver app. Every detected offer is compared with your limits and marked eligible or ignored. If the fare or the pickup distance cannot be read reliably, the offer is never treated as eligible."],
  ["How do I install the APK?", "Download the APK from the Download page, open it, allow your browser to install unknown apps when Android asks, then tap Install. The Download page has the full step-by-step guide and the SHA-256 checksum to verify the file."],
  ["Is ShyBlack free?", "Downloading the app and using offer detection, filtering and history is free. The optional automation features (automatic acceptance, auto reject and the multi-clicker) need a paid pass of ₹69 for 24 hours, paid through Razorpay inside the app. It does not renew automatically. Set-up help is a separate, optional one-time payment of ₹100 (Implementation charges)."],
  ["Does ShyBlack guarantee rides or earnings?", "No. Detection can miss offers, driver apps change their screens, and the platform decides who gets a ride. ShyBlack helps you review offers faster; it guarantees nothing."],
  ["How can I contact support?", `Email ${EMAIL} or join the official ShyBlack Telegram channel, where every new version is announced.`],
];

const pages = [
  {
    path: "/",
    file: "index.html",
    title: "ShyBlack Smart Ride Accepter – Ride Offer Filtering App for Android",
    description: "ShyBlack detects ride offers from supported driver apps on your Android phone and filters them by your minimum fare and pickup distance. On-device, free to download.",
    jsonld: [ORG, { "@context": "https://schema.org", "@type": "WebSite", name: "ShyBlack", url: SITE + "/" }, APP],
    body: `
<section class="hero">
  <div class="wrap">
    <p class="eyebrow">Ride offer detection &amp; filtering for Android</p>
    <h1>Smarter Ride <span class="accent">Offer Filtering</span></h1>
    <p class="lead">ShyBlack Smart Ride Accepter watches ride offers from supported driver apps on your phone, reads the fare and pickup distance, and tells you at a glance which offers meet the limits you set.</p>
    <div class="btn-row">${downloadButton()}<a class="btn" href="/how-it-works">How it works</a></div>
    <p class="small">Android 9 or newer · Free to download · Not available on Google Play</p>
  </div>
</section>
<section aria-labelledby="what-h">
  <div class="wrap">
    <h2 id="what-h">What ShyBlack does</h2>
    <div class="grid">
      <div class="card"><h3>Detects offers on your phone</h3><p>Reads ride offer cards from the Rapido, Uber and Ola driver apps while you drive, including when the offer appears over another screen.</p></div>
      <div class="card"><h3>Filters by fare</h3><p>Set a minimum fare once, or a different one for each driver app. Offers below it are marked as ignored.</p></div>
      <div class="card"><h3>Filters by pickup distance</h3><p>Set the farthest pickup you will drive to. Works where the driver app shows the pickup distance on the offer.</p></div>
      <div class="card"><h3>Keeps an offer history</h3><p>Every detected offer is saved on your phone with its fare, distance and decision, so you can review your day.</p></div>
    </div>
  </div>
</section>
${shotsSection()}
<section aria-labelledby="how-h">
  <div class="wrap">
    <h2 id="how-h">How it works</h2>
    <ol class="steps">
      <li><strong>Download and install</strong> the APK from this website.</li>
      <li><strong>Allow the permissions</strong> ShyBlack asks for, including its Accessibility service.</li>
      <li><strong>Set your filters</strong>: minimum fare and maximum pickup distance.</li>
      <li><strong>Start monitoring</strong> and open your driver app as usual. Eligible offers are highlighted for you.</li>
    </ol>
    <p><a href="/how-it-works">Read the full setup guide →</a></p>
  </div>
</section>
<section aria-labelledby="req-h">
  <div class="wrap">
    <h2 id="req-h">Requirements</h2>
    <ul>
      <li>Android 9 (API level 28) or newer.</li>
      <li>A supported driver app installed: Rapido, Uber or Ola. (Porter, Namma Yatri and inDrive are experimental and not yet tested on real offers.)</li>
      <li>A Google account to sign in.</li>
    </ul>
    <p class="notice">${DISCLAIMER}</p>
  </div>
</section>
<section aria-labelledby="faq-h">
  <div class="wrap">
    <h2 id="faq-h">Frequently asked questions</h2>
    ${FAQ.slice(0, 4).map(([q, a]) => `<details><summary>${esc(q)}</summary><p>${esc(a)}</p></details>`).join("\n    ")}
    <p><a href="/faq">All questions →</a></p>
  </div>
</section>`,
  },
  {
    path: "/features",
    file: "features.html",
    title: "Features – Ride Offer Detection, Fare and Pickup Filters | ShyBlack",
    description: "On-device ride offer detection for Rapido, Uber and Ola driver apps, minimum fare and pickup distance filters per platform, and local offer history.",
    jsonld: [APP],
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">Features</p>
  <h1>Everything ShyBlack does, <span class="accent">and what it doesn't</span></h1>
  <p class="lead">A ride offer detector and filtering assistant for drivers on Android. Here is exactly what the current release can do.</p>
</div></section>
<section aria-labelledby="f1"><div class="wrap">
  <h2 id="f1">On-device ride offer detection</h2>
  <p>ShyBlack's Accessibility service reads the text of the ride offer card shown by a supported driver app. When the text is not readable that way, it takes a screenshot and reads it with Google ML Kit text recognition, which runs entirely on the phone. A foreground notification shows while monitoring is on.</p>
  <div class="grid">
    <div class="card"><h3>Rapido, Uber, Ola</h3><p>Fare and pickup distance are read and filtered.</p></div>
    <div class="card"><h3>Porter, Namma Yatri, inDrive</h3><p>Experimental and not yet tested on real offers: the app only tries to record their offer screens. No filtering or actions.</p></div>
    <div class="card"><h3>Works in the background</h3><p>Monitoring keeps running while the driver app is on screen and restarts after a phone reboot or app update.</p></div>
  </div>
</div></section>
<section aria-labelledby="f2"><div class="wrap">
  <h2 id="f2">Fare filtering with a configurable minimum fare</h2>
  <p>Set the lowest fare you accept. Offers below it are marked <em>ignored</em>; offers at or above it are marked <em>eligible</em>. You can keep one minimum for all apps or set a different one for each driver app.</p>
  <h2 id="f3">Pickup distance filtering</h2>
  <p>Set the farthest pickup (up to 50 km) you are willing to drive. This works where the driver app shows the pickup distance on the offer card. An offer whose pickup distance cannot be read is never treated as eligible.</p>
  <h2 id="f4">Platform-specific settings</h2>
  <p>Turn each driver app on or off, and give each its own minimum fare and pickup limit under <em>Rules per platform</em>.</p>
  <h2 id="f5">Offer history and local storage</h2>
  <p>Detected offers are saved in a database on your phone with fare, distance, platform and the filter decision. History stays on the device; it is not uploaded to ShyBlack.</p>
</div></section>
<section aria-labelledby="f6"><div class="wrap">
  <h2 id="f6">Optional automation (paid, off by default)</h2>
  <p>The app also includes optional automation for Rapido, Uber and Ola. Each feature is <strong>off by default</strong>, must be switched on by you in Settings, and needs an active ₹69 pass for 24 hours, bought in the app through Razorpay:</p>
  <ul>
    <li><strong>Automatic acceptance</strong>: taps the driver app's Accept button for offers that meet your fare and distance limits, after a confirmation dialog when you switch it on, and only after safety checks (the offer must still be on screen, the right driver app in front, no payment app open); it keeps working during a phone call.</li>
    <li><strong>Auto reject</strong>: taps the driver app's own Reject or Skip button on offers that clearly fail your filters.</li>
    <li><strong>Multi-clicker</strong>: taps points you place yourself, only while that driver app's offer card is on screen.</li>
  </ul>
  <p class="notice warn">Automation does not guarantee a ride. The platform decides who gets each trip, offers can be withdrawn, and driver apps may not respond to automated taps. You are responsible for following each platform's driver terms.</p>
</div></section>
<section aria-labelledby="lim"><div class="wrap">
  <h2 id="lim">Honest limitations</h2>
  <ul>
    <li>Some offers can be missed or read late, for example when the phone is slow, the screen is off, or a driver app changes its layout.</li>
    <li>On-screen text recognition can misread numbers; uncertain fares are never treated as eligible.</li>
    <li>Behaviour can differ between phone brands, Android versions and driver-app versions.</li>
    <li>ShyBlack does not guarantee rides, bookings or earnings.</li>
    <li>ShyBlack is not on Google Play; it is installed from this website as an APK.</li>
  </ul>
  <p class="notice">${DISCLAIMER}</p>
</div></section>`,
  },
  {
    path: "/how-it-works",
    file: "how-it-works.html",
    title: "How It Works – Set Up ShyBlack Ride Offer Detector on Android",
    description: "Step-by-step setup for ShyBlack: download the APK, install it, grant Android permissions, set fare and pickup distance filters, and watch eligible ride offers.",
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">How it works</p>
  <h1>Set up ShyBlack in <span class="accent">six steps</span></h1>
  <p class="lead">From download to your first filtered ride offer in a few minutes.</p>
</div></section>
<section><div class="wrap">
  <ol class="steps">
    <li><strong>Download the APK.</strong> Open the <a href="/download">Download page</a> on your Android phone and tap <em>Download APK</em>.</li>
    <li><strong>Install the app.</strong> Open the downloaded file. If Android asks, allow your browser to <em>install unknown apps</em>, then tap <em>Install</em>. Full details are on the Download page.</li>
    <li><strong>Sign in and grant permissions.</strong> Sign in with Google, then follow the in-app prompts to enable: the ShyBlack Accessibility service (reads offer cards), notifications (shows that monitoring is running), display over other apps (the floating ShyBlack panel), and unrestricted battery use (so Android does not stop monitoring).</li>
    <li><strong>Configure your filters.</strong> Choose your driver apps, set a minimum fare and a maximum pickup distance, and optionally give each app its own limits under <em>Rules per platform</em>.</li>
    <li><strong>Open your driver app.</strong> Start monitoring in ShyBlack, then go online in Rapido, Uber or Ola as you normally do.</li>
    <li><strong>See eligible offers.</strong> ShyBlack marks each detected offer as eligible or ignored and saves it in History, so you can decide faster.</li>
  </ol>
  <p class="notice">ShyBlack only reads screens of the driver apps you enable. It ignores its own screens and payment apps, and nothing is tapped in a ride app unless you turn on one of the optional automation features yourself.</p>
</div></section>`,
  },
  {
    path: "/download",
    file: "download.html",
    title: "Download ShyBlack APK – Latest Verified Android Release",
    description: RELEASE
      ? `Download ShyBlack Smart Ride Accepter ${RELEASE.versionName} for Android 9+. Version code, file size, release date, SHA-256 checksum and step-by-step installation guide.`
      : "Download ShyBlack Smart Ride Accepter for Android 9+. Release details and installation guide.",
    jsonld: [APP],
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">Download</p>
  <h1>Download <span class="accent">ShyBlack</span> for Android</h1>
  <p class="lead">The latest verified release, signed by ShyBlack. Check the SHA-256 checksum below if you want to confirm the file is genuine.</p>
  ${RELEASE ? `<div class="btn-row" style="justify-content:flex-start">${downloadButton()}</div>` : `<p class="notice warn">No verified release is published right now. Please check back soon or follow the official Telegram channel for announcements.</p>`}
</div></section>
${RELEASE ? `<section aria-labelledby="rel-h"><div class="wrap">
  <h2 id="rel-h">Release details</h2>
  ${releaseRows(RELEASE)}${releaseNotes(RELEASE)}
  <p class="small">Stable link to the newest version: <a href="/download/latest.apk">${SITE}/download/latest.apk</a> · Machine-readable details: <a href="/release.json">release.json</a></p>
</div></section>` : ""}
<section aria-labelledby="inst-h"><div class="wrap">
  <h2 id="inst-h">How to install the APK</h2>
  <p class="notice warn"><strong>You are installing an app from outside Google Play.</strong> Only download ShyBlack from this website (${SITE.replace("https://", "")}). Never install an APK sent by someone else, and never share your OTPs, UPI PIN or passwords with anyone claiming to be ShyBlack support.</p>
  <ol class="steps">
    <li>Tap <strong>Download APK</strong> above and wait for the download to finish.</li>
    <li>Open the file from the download notification or your <em>Files</em> / <em>Downloads</em> app.</li>
    <li>If Android says installing unknown apps is not allowed, tap <strong>Settings</strong>, turn on <strong>Allow from this source</strong> for your browser, then go back.</li>
    <li>Tap <strong>Install</strong>. If Google Play Protect shows a warning for an unknown developer, read it and choose whether to continue.</li>
    <li>Open ShyBlack and follow the <a href="/how-it-works">setup steps</a>.</li>
  </ol>
  <h3>Updating</h3>
  <p>Install the newer APK over the old one. Your settings and history are kept, because every release is signed with the same certificate.</p>
  <h3>Verify the checksum (optional)</h3>
  <p>On a computer, run <code>certutil -hashfile shyblack-smart-ride-accepter-${RELEASE ? esc(RELEASE.versionName) : "VERSION"}.apk SHA256</code> (Windows) or <code>sha256sum</code> (Linux/macOS) and compare it with the SHA-256 value above.</p>
</div></section>`,
  },
  {
    path: "/faq",
    file: "faq.html",
    title: "FAQ – ShyBlack Smart Ride Accepter Questions and Answers",
    description: "Answers about ShyBlack: affiliation with Uber, Ola and Rapido, supported Android versions, Accessibility permission, fare filtering, APK installation, pricing and support.",
    jsonld: [{
      "@context": "https://schema.org",
      "@type": "FAQPage",
      mainEntity: FAQ.map(([q, a]) => ({ "@type": "Question", name: q, acceptedAnswer: { "@type": "Answer", text: a } })),
    }],
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">FAQ</p>
  <h1>Frequently asked <span class="accent">questions</span></h1>
</div></section>
<section><div class="wrap prose">
  ${FAQ.map(([q, a]) => `<details open><summary>${esc(q)}</summary><p>${esc(a)}</p></details>`).join("\n  ")}
  <p>Still have a question? <a href="/contact">Contact support</a>.</p>
</div></section>`,
  },
  {
    path: "/privacy",
    file: "privacy.html",
    title: "Privacy Policy – ShyBlack Smart Ride Accepter",
    description: "How ShyBlack uses Android permissions, the Accessibility service and on-device OCR, what stays on your phone and what is sent to the backend and Razorpay.",
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">Privacy Policy</p>
  <h1>Privacy <span class="accent">Policy</span></h1>
  <p class="muted">Last updated: ${UPDATED}</p>
</div></section>
<section><div class="wrap prose">
  <p>ShyBlack Smart Ride Accepter ("ShyBlack", "the app") is provided by ShyBlack. This policy explains what the app processes, where it is stored and why. Contact: <a href="mailto:${EMAIL}">${EMAIL}</a>.</p>

  <h2>Accessibility service</h2>
  <p>ShyBlack's main function needs Android's Accessibility service. When you enable it, the app:</p>
  <ul>
    <li>reads the on-screen text of the driver apps you enable (Rapido, Uber, Ola, and in record-only mode Porter, Namma Yatri and inDrive) to find ride offers, the fare and the pickup distance;</li>
    <li>may take a screenshot of the current screen when the offer text cannot be read directly, to recognise the text on the phone;</li>
    <li>taps buttons in a driver app <strong>only</strong> if you have switched on one of the optional automation features (automatic acceptance, auto reject or the multi-clicker).</li>
  </ul>
  <p>ShyBlack does not analyse its own screens or protected payment and UPI apps, Auto reject and the multi-clicker never tap during a phone call; automatic acceptance, if you switch it on, keeps working during a call.</p>

  <h2>On-device text recognition (OCR)</h2>
  <p>Screenshots are processed on your phone with Google ML Kit text recognition. Screenshots are not uploaded to ShyBlack and are not kept after the text is read.</p>

  <h2>Information stored on your phone</h2>
  <ul>
    <li>Detected ride offers: platform, fare, pickup and trip distance, pickup and drop text shown on the offer card, time, and the filter decision (offer history).</li>
    <li>Your settings: enabled platforms, minimum fares, pickup limits and other preferences.</li>
    <li>Action history: each attempt to tap an accept button, its result, and whether the ride app confirmed the acceptance.</li>
    <li>Technical diagnostics used to troubleshoot detection.</li>
  </ul>
  <p>All ride-related information stays on the device, in a local database. None of it is sent to our backend, to analytics, or to any other server. A diagnostics report leaves the phone only if you copy and share it yourself.</p>
  <p>Ride history and action history are deleted automatically after 30 days; pickup and drop text is removed after 7 days. This data is excluded from Android cloud backup and device-to-device transfer, so clearing the app's data, uninstalling, or moving to a new phone deletes it permanently. We cannot restore it, because we never receive it.</p>

  <h2>Information sent to our backend</h2>
  <p>ShyBlack uses Google Firebase (servers in the Mumbai region, asia-south1) for:</p>
  <ul>
    <li><strong>Sign-in:</strong> your Google account email and Firebase user ID.</li>
    <li><strong>Device session:</strong> a session record so that one account is active on one phone at a time.</li>
    <li><strong>Subscription:</strong> your payment orders and their status, the 24-hour access period, and a short-lived signed access token checked by the app.</li>
  </ul>
  <p>Ride offers, offer history, screenshots and screen contents are <strong>not</strong> sent to the backend.</p>

  <h2>Payments</h2>
  <p>Optional paid access is processed by Razorpay. Payment details such as your UPI ID, card or bank information are entered in Razorpay's checkout and handled by Razorpay under its own privacy policy; ShyBlack receives only the payment status, amount, order and payment identifiers, and the email and phone number provided at checkout.</p>

  <h2>Android permissions</h2>
  <ul>
    <li><strong>Accessibility service</strong>: offer detection (and the optional automation), as described above.</li>
    <li><strong>Notifications</strong>: shows that monitoring is running.</li>
    <li><strong>Display over other apps</strong>: the floating ShyBlack panel.</li>
    <li><strong>Foreground service and run at start-up</strong>: keeps monitoring running and restores it after a reboot or update.</li>
    <li><strong>Ignore battery optimisations</strong>: requested so Android does not stop monitoring.</li>
    <li><strong>Internet</strong>: sign-in, subscription status and payments.</li>
  </ul>

  <h2>Sharing</h2>
  <p>We do not sell personal information. Information is shared only with the service providers named above (Google Firebase, Razorpay) to run the service, or when required by law.</p>

  <h2>Retention and deletion</h2>
  <p>On-device data is deleted automatically after 30 days (pickup and drop text after 7 days), when you clear history in the app, when you clear app data, or when you uninstall; it is not backed up and cannot be recovered. Account, session and payment records on the backend are kept while needed to provide the service and to meet accounting and legal obligations. To request deletion of your account data, email <a href="mailto:${EMAIL}">${EMAIL}</a> from the email address you signed in with.</p>

  <h2>Children</h2>
  <p>ShyBlack is intended for adult drivers and is not directed at children.</p>

  <h2>Changes</h2>
  <p>We will update this page when the app's data handling changes and change the date above.</p>
</div></section>`,
  },
  {
    path: "/terms",
    file: "terms.html",
    title: "Terms & Conditions – ShyBlack Smart Ride Accepter",
    description: "Terms for using ShyBlack Smart Ride Accepter, including your responsibilities with ride-hailing platforms, paid access and limitations of the app.",
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">Terms</p>
  <h1>Terms &amp; <span class="accent">Conditions</span></h1>
  <p class="muted">Last updated: ${TERMS_UPDATED}</p>
</div></section>
<section><div class="wrap prose">
  <p>By installing or using ShyBlack Smart Ride Accepter you agree to these terms.</p>
  <ul>
    <li>You use the app lawfully and are responsible for your own ride decisions.</li>
    <li>You are responsible for complying with the terms and policies of every ride-hailing platform you use, including any rules about third-party or automation tools.</li>
    <li>The app does not guarantee that every offer is detected, that any ride is assigned, or any level of earnings.</li>
    <li>Features can change or stop working when Android or a driver app changes.</li>
    <li>Optional paid access (₹69 for 24 hours) unlocks the automation features (automatic acceptance, auto reject, multi-clicker) for that period only. It does not renew automatically. Implementation charges (₹100, one time only) are a separate, optional payment for set-up guidance through our Telegram channel and the in-app User guide; they do not add access time. See the <a href="/refund">Refund &amp; Cancellation Policy</a>.</li>
    <li>Do not misuse the app, interfere with third-party services, or attempt unauthorised access to ShyBlack systems.</li>
    <li>The app is provided "as is", to the extent permitted by law.</li>
  </ul>
  <h2 id="third-party-disclaimer">Third-Party Ride Platform Disclaimer</h2>
  <p>ShyBlack is an independent ride-offer assistance application and is not affiliated with, endorsed by, or officially connected to Uber, Ola, Rapido, or any other third-party ride platform.</p>
  <p>The application may use Android Accessibility Services and other authorized Android capabilities to identify and display ride-offer information, subject to applicable permissions and platform restrictions.</p>
  <p>ShyBlack does not guarantee ride acceptance, booking confirmation, or ride allocation. Only the respective third-party platform can confirm whether a ride has been successfully accepted.</p>
  <p>Users are responsible for reviewing and complying with the terms, policies, and requirements of each third-party platform.</p>
  <p>ShyBlack does not bypass platform security mechanisms or claim authorization from third-party platforms.</p>
  <p>Questions: <a href="mailto:${EMAIL}">${EMAIL}</a>.</p>
</div></section>`,
  },
  {
    path: "/refund",
    file: "refund.html",
    title: "Refund & Cancellation Policy – ShyBlack Smart Ride Accepter",
    description: "Refund and cancellation terms for ShyBlack's optional ₹69 24-hour access pass paid through Razorpay.",
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">Refunds</p>
  <h1>Refund &amp; <span class="accent">Cancellation</span></h1>
  <p class="muted">Last updated: ${REFUND_UPDATED}</p>
</div></section>
<section><div class="wrap prose">
  <h2>What you buy</h2>
  <p>A one-time pass of <strong>₹69</strong> that unlocks the optional automation features (automatic acceptance, auto reject and the multi-clicker) for <strong>24 hours</strong> from the moment the payment is confirmed. Payment is processed by Razorpay inside the app. The pass does not renew automatically and no AutoPay mandate is created.</p>
  <p><strong>Implementation charges (optional):</strong> a separate one-time payment of <strong>₹100</strong> for set-up guidance through our Telegram channel and the User guide in the app. It does not add access time. If you are charged more than once, the extra payment is refunded.</p>
  <h2>Cancellation</h2>
  <p>Because each pass is a single 24-hour purchase, there is nothing to cancel: if you do not buy another pass, no further payment is taken.</p>
  <h2>Refunds</h2>
  <ul>
    <li>If you were charged but the 24-hour access was not activated, or you were charged twice for the same purchase, contact us and the payment will be refunded after verification.</li>
    <li>Other refund requests are reviewed case by case, subject to applicable consumer-protection law.</li>
    <li>Approved refunds go back to the original payment method through Razorpay. Your bank decides how long it takes to appear.</li>
    <li>When a payment is refunded, the remaining access time it bought is removed.</li>
  </ul>
  <p>Billing support: <a href="mailto:${EMAIL}">${EMAIL}</a>. Please include the order ID or payment ID shown in the app's payment history.</p>
</div></section>`,
  },
  {
    path: "/contact",
    file: "contact.html",
    title: "Contact & Support – ShyBlack Smart Ride Accepter",
    description: "Get help with ShyBlack: email support, the official Telegram update channel, and what to include in a support request.",
    jsonld: [ORG],
    body: `
<section class="page-hero"><div class="wrap">
  <p class="eyebrow">Support</p>
  <h1>Contact &amp; <span class="accent">Support</span></h1>
</div></section>
<section><div class="wrap">
  <div class="grid">
    <div class="card"><h3>Email</h3><p><a href="mailto:${EMAIL}">${EMAIL}</a></p><p class="small">For help, billing, privacy and data deletion requests.</p></div>
    <div class="card"><h3>Official Telegram channel</h3><p><a href="${TELEGRAM}" rel="noopener">Join the ShyBlack channel</a></p><p class="small">Every new version is announced here first.</p></div>
  </div>
  <h2 style="margin-top:32px">Before you write</h2>
  <ul>
    <li>Include your phone model, Android version and the ShyBlack version (Settings → About).</li>
    <li>For payments, include the order ID or payment ID from the app's payment history.</li>
    <li>ShyBlack support will never ask for your UPI PIN, OTPs or passwords.</li>
  </ul>
</div></section>`,
  },
];

const NOT_FOUND = layout({
  path: "/404",
  title: "Page not found – ShyBlack",
  description: "This page does not exist.",
  body: `<section class="page-hero"><div class="wrap"><h1>Page <span class="accent">not found</span></h1><p class="lead">The page you are looking for does not exist.</p><div class="btn-row" style="justify-content:flex-start"><a class="btn btn-primary" href="/">Go to home</a><a class="btn" href="/download">Download</a></div></div></section>`,
}).replace('<meta name="robots" content="index, follow">', '<meta name="robots" content="noindex">').replace(/<link rel="canonical"[^>]*>\n/, "");

function build() {
  mkdirSync(join(OUT, "assets"), { recursive: true });
  for (const p of pages) writeFileSync(join(OUT, p.file), layout(p));
  writeFileSync(join(OUT, "404.html"), NOT_FOUND);
  copyFileSync(join(HERE, "site.css"), join(OUT, "assets", "site.css"));
  copyFileSync(join(HERE, "og.png"), join(OUT, "assets", "og.png"));
  if (SHOTS.length) {
    mkdirSync(join(OUT, "assets", "screens"), { recursive: true });
    for (const sh of SHOTS) copyFileSync(join(HERE, "screens", sh.file), join(OUT, "assets", "screens", sh.file));
  }
  writeFileSync(join(OUT, "assets", "favicon.svg"), LOGO.replace(' aria-hidden="true" focusable="false"', ' xmlns="http://www.w3.org/2000/svg"'));
  writeFileSync(join(OUT, "robots.txt"), `User-agent: *\nAllow: /\n\nSitemap: ${SITE}/sitemap.xml\n`);
  const today = new Date().toISOString().slice(0, 10);
  writeFileSync(join(OUT, "sitemap.xml"), `<?xml version="1.0" encoding="UTF-8"?>\n<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n${pages.map((p) => `  <url><loc>${SITE}${p.path === "/" ? "/" : p.path}</loc><lastmod>${today}</lastmod></url>`).join("\n")}\n</urlset>\n`);
  if (RELEASE) writeFileSync(join(OUT, "release.json"), JSON.stringify(RELEASE, null, 2) + "\n");
  console.log(`built ${pages.length} pages + 404 into ${OUT}${RELEASE ? ` (release ${RELEASE.versionName})` : " (no release)"}`);
}

export const PAGES = pages.map((p) => ({ path: p.path, file: p.file }));
if (process.argv[1] && fileURLToPath(import.meta.url) === process.argv[1]) build();
