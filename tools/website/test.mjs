// Website checks: SEO metadata, links, robots/sitemap, structured data,
// basic accessibility, secrets, and (when released) APK download + checksum.
//
//   node tools/website/test.mjs            # serve ./website locally and test it
//   node tools/website/test.mjs <baseUrl>  # test a deployed site over HTTPS
//
// Exits non-zero on any failure.
import { createHash } from "node:crypto";
import { existsSync, readFileSync, statSync } from "node:fs";
import { createServer } from "node:http";
import { dirname, extname, join } from "node:path";
import { fileURLToPath } from "node:url";
import { PAGES, SITE } from "./build.mjs";

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = join(HERE, "..", "..", "website");
const remote = process.argv[2];
let fails = 0;
let passes = 0;
const ok = (cond, msg) => { if (cond) passes++; else { fails++; console.log("FAIL", msg); } };

/** Local server mimicking Firebase Hosting cleanUrls + the latest.apk redirect. */
function serve() {
  const fb = JSON.parse(readFileSync(join(HERE, "..", "..", "firebase.json"), "utf8"));
  const types = { ".html": "text/html; charset=utf-8", ".css": "text/css", ".svg": "image/svg+xml", ".png": "image/png", ".txt": "text/plain", ".xml": "application/xml", ".json": "application/json", ".apk": "application/vnd.android.package-archive" };
  return new Promise((res) => {
    const srv = createServer((req, rsp) => {
      const path = decodeURIComponent(new URL(req.url, "http://x").pathname);
      const red = (fb.hosting.redirects ?? []).find((r) => r.source === path);
      if (red) { rsp.writeHead(red.type ?? 301, { Location: red.destination }); return rsp.end(); }
      if (path.endsWith(".html")) { rsp.writeHead(301, { Location: path.slice(0, -5) }); return rsp.end(); }
      let file = join(ROOT, path === "/" ? "index.html" : path);
      if (!existsSync(file) || statSync(file).isDirectory()) file = join(ROOT, path + ".html");
      if (!existsSync(file)) { rsp.writeHead(404, { "Content-Type": types[".html"] }); return rsp.end(readFileSync(join(ROOT, "404.html"))); }
      rsp.writeHead(200, { "Content-Type": types[extname(file)] ?? "application/octet-stream" });
      rsp.end(readFileSync(file));
    }).listen(0, () => res({ srv, base: `http://127.0.0.1:${srv.address().port}` }));
  });
}

const attr = (html, re) => (re.exec(html) ?? [])[1];

async function main() {
  const local = remote ? null : await serve();
  const base = remote ?? local.base;
  const get = (p, opts) => fetch(base + p, { redirect: "manual", ...opts });

  const titles = new Set();
  const descs = new Set();
  const links = new Set();
  for (const { path } of PAGES) {
    const r = await get(path);
    ok(r.status === 200, `${path} status ${r.status}`);
    const html = await r.text();
    const title = attr(html, /<title>([^<]+)<\/title>/);
    const desc = attr(html, /<meta name="description" content="([^"]+)"/);
    const canon = attr(html, /<link rel="canonical" href="([^"]+)"/);
    ok(title && title.length >= 20 && title.length <= 75, `${path} title length ${title?.length}`);
    ok(desc && desc.length >= 70 && desc.length <= 175, `${path} description length ${desc?.length}`);
    ok(!titles.has(title), `${path} duplicate title`); titles.add(title);
    ok(!descs.has(desc), `${path} duplicate description`); descs.add(desc);
    ok(canon === SITE + (path === "/" ? "/" : path), `${path} canonical ${canon}`);
    ok(/<html lang="en">/.test(html), `${path} lang`);
    ok(/name="viewport" content="width=device-width, initial-scale=1"/.test(html), `${path} viewport`);
    ok((html.match(/<h1[\s>]/g) ?? []).length === 1, `${path} exactly one h1`);
    ok(!/noindex/.test(html), `${path} must not be noindex`);
    for (const p of ["og:title", "og:description", "og:url", "og:image"]) ok(html.includes(`property="${p}"`), `${path} ${p}`);
    ok(/<main id="main">/.test(html) && /<header/.test(html) && /<footer/.test(html), `${path} landmarks`);
    for (const img of html.match(/<img [^>]*>/g) ?? []) ok(/ alt="[^"]+"/.test(img), `${path} img alt: ${img.slice(0, 60)}`);
    for (const a of html.match(/<a [^>]*>([\s\S]*?)<\/a>/g) ?? []) ok(a.replace(/<[^>]+>/g, "").trim().length > 0 || / aria-label="/.test(a), `${path} empty link text`);
    for (const m of html.matchAll(/<script type="application\/ld\+json">([\s\S]*?)<\/script>/g)) {
      let parsed = null;
      try { parsed = JSON.parse(m[1]); } catch { /* fail below */ }
      ok(parsed && parsed["@context"] === "https://schema.org", `${path} JSON-LD parses`);
      ok(!JSON.stringify(parsed).includes("aggregateRating"), `${path} no fabricated ratings`);
    }
    ok(html.includes("not affiliated with, endorsed by, or sponsored by Uber, Ola or Rapido"), `${path} affiliation disclaimer`);
    ok(!/guaranteed? (earnings|rides|booking)/i.test(html.replace(/Does ShyBlack guarantee[^?]*\?/g, "").replace(/(does not|doesn't|no|never|not) guarantee[s]?[^.]*/gi, "")), `${path} no guarantee claims`);
    for (const bad of ["rzp_live_", "rzp_test_", "PRIVATE KEY", "AIza", "key_secret"]) ok(!html.includes(bad), `${path} leaks ${bad}`);
    for (const m of html.matchAll(/href="(\/[^"#]*)"/g)) links.add(m[1]);
  }

  for (const l of links) {
    const r = await get(l, { method: l.endsWith(".apk") ? "HEAD" : "GET" });
    ok([200, 301, 302].includes(r.status), `link ${l} status ${r.status}`);
  }

  const robots = await (await get("/robots.txt")).text();
  ok(/User-agent: \*\nAllow: \//.test(robots) && robots.includes(`Sitemap: ${SITE}/sitemap.xml`), "robots.txt");
  const sitemap = await (await get("/sitemap.xml")).text();
  const locs = [...sitemap.matchAll(/<loc>([^<]+)<\/loc>/g)].map((m) => m[1]).sort();
  const want = PAGES.map((p) => SITE + (p.path === "/" ? "/" : p.path)).sort();
  ok(JSON.stringify(locs) === JSON.stringify(want), "sitemap lists exactly the pages");
  ok(sitemap.startsWith('<?xml version="1.0" encoding="UTF-8"?>') && sitemap.includes("http://www.sitemaps.org/schemas/sitemap/0.9"), "sitemap format");

  const nf = await get("/no-such-page");
  ok(nf.status === 404, `404 status ${nf.status}`);
  ok(/noindex/.test(await nf.text()), "404 is noindex");
  const dup = await get("/features.html");
  ok([301, 302].includes(dup.status) && dup.headers.get("location")?.endsWith("/features"), ".html redirects to clean URL");

  const relFile = join(HERE, "release.json");
  if (existsSync(relFile)) {
    const rel = JSON.parse(readFileSync(relFile, "utf8"));
    const live = await (await get("/release.json")).json();
    ok(live.sha256 === rel.sha256 && live.versionCode === rel.versionCode, "release.json served");
    const red = await get("/download/latest.apk");
    ok(red.status === 302 && red.headers.get("location")?.endsWith(rel.url), `latest.apk redirect ${red.status}`);
    const apk = await get(rel.url);
    ok(apk.status === 200, `APK status ${apk.status}`);
    ok((apk.headers.get("content-type") ?? "").startsWith("application/vnd.android.package-archive"), `APK content-type ${apk.headers.get("content-type")}`);
    const buf = Buffer.from(await apk.arrayBuffer());
    ok(buf.length === rel.sizeBytes, `APK size ${buf.length} vs ${rel.sizeBytes}`);
    ok(createHash("sha256").update(buf).digest("hex") === rel.sha256, "APK SHA-256 matches release.json");
  } else {
    const dl = await (await get("/download")).text();
    ok(dl.includes("No verified release is published") && !dl.includes(".apk\" download"), "no-release fallback");
  }

  console.log(`${fails === 0 ? "PASS" : "FAIL"}: ${passes} checks passed, ${fails} failed (${base})`);
  process.exitCode = fails === 0 ? 0 : 1;
  local?.srv.close();
  local?.srv.closeAllConnections?.();
}
main();
