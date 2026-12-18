// Responsive check + screenshots with real device emulation (Chrome DevTools
// Protocol, no extra packages).
//
//   node tools/website/mobile-check.mjs <baseUrl> <outDir>
//
// For each page and each device, fails if the page scrolls horizontally or
// the viewport meta is ignored; saves a full-page PNG per page/device.
import { spawn } from "node:child_process";
import { mkdirSync, mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { PAGES } from "./build.mjs";

const [base, outDir] = process.argv.slice(2);
if (!base || !outDir) throw new Error("usage: mobile-check.mjs <baseUrl> <outDir>");
mkdirSync(outDir, { recursive: true });
const CHROME = process.env.CHROME ?? "C:/Program Files/Google/Chrome/Application/chrome.exe";
const DEVICES = [
  { name: "android-phone", width: 390, height: 844, dpr: 2, mobile: true, ua: "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36" },
  { name: "small-phone", width: 360, height: 740, dpr: 2, mobile: true, ua: "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36" },
  { name: "tablet", width: 800, height: 1280, dpr: 1.5, mobile: true, ua: "Mozilla/5.0 (Linux; Android 13; Tablet) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36" },
  { name: "desktop", width: 1366, height: 900, dpr: 1, mobile: false, ua: null },
];

const port = 9333;
const chrome = spawn(CHROME, ["--headless=new", "--disable-gpu", `--remote-debugging-port=${port}`, `--user-data-dir=${mkdtempSync(join(tmpdir(), "sbchrome-"))}`, "about:blank"], { stdio: "ignore" });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function target() {
  for (let i = 0; i < 50; i++) {
    try {
      const list = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
      const page = list.find((t) => t.type === "page");
      if (page) return page.webSocketDebuggerUrl;
    } catch { /* not up yet */ }
    await sleep(200);
  }
  throw new Error("chrome did not start");
}

const ws = new WebSocket(await target());
await new Promise((r) => ws.addEventListener("open", r, { once: true }));
let seq = 0;
const pending = new Map();
const waiters = [];
ws.addEventListener("message", (e) => {
  const m = JSON.parse(e.data);
  if (m.id && pending.has(m.id)) { pending.get(m.id)(m); pending.delete(m.id); }
  if (m.method) for (const w of waiters.splice(0)) w(m);
});
const send = (method, params = {}) => new Promise((res, rej) => {
  const id = ++seq;
  pending.set(id, (m) => (m.error ? rej(new Error(m.error.message)) : res(m.result)));
  ws.send(JSON.stringify({ id, method, params }));
});
const loaded = () => new Promise((res) => {
  const check = (m) => (m.method === "Page.loadEventFired" ? res() : waiters.push(check));
  waiters.push(check);
});

await send("Page.enable");
let fails = 0;
const results = [];
for (const dev of DEVICES) {
  await send("Emulation.setDeviceMetricsOverride", { width: dev.width, height: dev.height, deviceScaleFactor: dev.dpr, mobile: dev.mobile });
  await send("Emulation.setTouchEmulationEnabled", { enabled: dev.mobile });
  if (dev.ua) await send("Emulation.setUserAgentOverride", { userAgent: dev.ua });
  for (const { path } of PAGES) {
    const done = loaded();
    await send("Page.navigate", { url: base + path });
    await done;
    await sleep(300);
    const { result } = await send("Runtime.evaluate", {
      returnByValue: true,
      expression: `({ sw: document.documentElement.scrollWidth, iw: window.innerWidth, h: document.documentElement.scrollHeight, toggle: getComputedStyle(document.querySelector('.nav-toggle')).display })`,
    });
    const v = result.value;
    const overflow = v.sw > v.iw + 1;
    const navOk = dev.width < 860 ? v.toggle !== "none" : v.toggle === "none";
    if (overflow || v.iw !== dev.width || !navOk) fails++;
    results.push(`${overflow || !navOk || v.iw !== dev.width ? "FAIL" : "ok  "} ${dev.name.padEnd(13)} ${path.padEnd(14)} viewport=${v.iw} scrollWidth=${v.sw} menuButton=${v.toggle}`);
    if (["/", "/features", "/download", "/privacy"].includes(path) && dev.name !== "small-phone") {
      const h = Math.min(v.h, 6000);
      await send("Emulation.setDeviceMetricsOverride", { width: dev.width, height: h, deviceScaleFactor: dev.dpr, mobile: dev.mobile });
      const shot = await send("Page.captureScreenshot", { format: "png", captureBeyondViewport: true });
      writeFileSync(join(outDir, `${dev.name}${path === "/" ? "-home" : path.replace("/", "-")}.png`), Buffer.from(shot.data, "base64"));
      await send("Emulation.setDeviceMetricsOverride", { width: dev.width, height: dev.height, deviceScaleFactor: dev.dpr, mobile: dev.mobile });
    }
  }
}
console.log(results.join("\n"));
console.log(`${fails === 0 ? "PASS" : "FAIL"}: ${results.length - fails}/${results.length} page×device checks without horizontal overflow (${base})`);
ws.close();
chrome.kill();
process.exitCode = fails === 0 ? 0 : 1;
