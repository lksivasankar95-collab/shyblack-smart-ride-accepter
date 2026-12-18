// Stages a verified release APK for the website download.
//
//   node tools/website/stage-apk.mjs <path-to-app-release.apk>
//
// Refuses the APK unless: aapt reports the ShyBlack package and it is NOT
// debuggable, apksigner verifies it, and it is signed with the expected
// ShyBlack release certificate. Then copies it to
// website/downloads/shyblack-smart-ride-accepter-<version>.apk (gitignored),
// writes tools/website/release.json and points /download/latest.apk at it.
import { execFileSync } from "node:child_process";
import { createHash } from "node:crypto";
import { copyFileSync, mkdirSync, readdirSync, readFileSync, statSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const HERE = dirname(fileURLToPath(import.meta.url));
const ROOT = join(HERE, "..", "..");
const PACKAGE = "com.shyblack.shyblack_smart_ride_accepter";
/** ShyBlack release signing certificate (owner approved, 2026-12-18). */
const EXPECTED_SIGNER = "9a964a130b9956544510ef6004a94e20c47dbd512fe0ac4dbbbfe29fbf515239";

const apk = process.argv[2];
if (!apk) throw new Error("usage: stage-apk.mjs <apk>");

const sdk = process.env.ANDROID_HOME || join(process.env.LOCALAPPDATA, "Android", "Sdk");
const bt = join(sdk, "build-tools");
const latest = readdirSync(bt).sort().at(-1);
const tool = (name) => join(bt, latest, name);
const run = (file, args) => execFileSync(file, args, { encoding: "utf8", shell: file.endsWith(".bat") });

const badging = run(tool("aapt.exe"), ["dump", "badging", apk]);
const pkg = /package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'/.exec(badging);
if (!pkg || pkg[1] !== PACKAGE) throw new Error("not the ShyBlack package");
if (/application-debuggable/.test(badging)) throw new Error("refusing a debuggable APK");

const certs = run(tool("apksigner.bat"), ["verify", "--print-certs", apk]);
const signers = [...certs.matchAll(/certificate SHA-256 digest: ([0-9a-f]{64})/g)].map((m) => m[1]);
if (signers.length !== 1 || signers[0] !== EXPECTED_SIGNER) {
  throw new Error("APK is not signed with the ShyBlack release certificate");
}

const versionName = pkg[3];
const versionCode = Number(pkg[2]);
const fileName = `shyblack-smart-ride-accepter-${versionName}.apk`;
const bytes = readFileSync(apk);
const sha256 = createHash("sha256").update(bytes).digest("hex");
mkdirSync(join(ROOT, "website", "downloads"), { recursive: true });
copyFileSync(apk, join(ROOT, "website", "downloads", fileName));

const release = {
  versionName,
  versionCode,
  fileName,
  url: `/downloads/${fileName}`,
  sizeBytes: statSync(apk).size,
  sha256,
  signerSha256: EXPECTED_SIGNER,
  minAndroid: "9 (API 28)",
  releaseDate: new Date().toISOString().slice(0, 10),
};
writeFileSync(join(HERE, "release.json"), JSON.stringify(release, null, 2) + "\n");

const fbPath = join(ROOT, "firebase.json");
const fb = JSON.parse(readFileSync(fbPath, "utf8"));
fb.hosting.redirects = [
  { source: "/download/latest.apk", destination: `/downloads/${fileName}`, type: 302 },
];
writeFileSync(fbPath, JSON.stringify(fb, null, 2) + "\n");
console.log(`staged ${fileName} (${versionCode}) sha256=${sha256}`);
