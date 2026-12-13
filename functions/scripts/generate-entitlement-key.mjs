// Generates the ECDSA P-256 key pair that signs entitlement tokens.
// Run once, by the owner, on a trusted machine:
//   node functions/scripts/generate-entitlement-key.mjs <output-dir>
// Then:
//   firebase functions:secrets:set ENTITLEMENT_SIGNING_KEY --data-file <output-dir>/entitlement-private.pem
//   set the User env var SHYBLACK_ENTITLEMENT_PUBLIC_KEY to the single-line value printed below
// Keep the private key OUT of the repository; delete the local file after
// storing it in Secret Manager.
import { generateKeyPairSync } from "node:crypto";
import { mkdirSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";

const dir = process.argv[2];
if (!dir) {
  console.error("usage: node generate-entitlement-key.mjs <output-dir outside the repo>");
  process.exit(1);
}
const out = resolve(dir);
if (out.toLowerCase().includes("shyblack_smart_ride_accepter")) {
  console.error("Refusing to write a private key inside the repository.");
  process.exit(1);
}
mkdirSync(out, { recursive: true });
const { privateKey, publicKey } = generateKeyPairSync("ec", { namedCurve: "P-256" });
const privPath = join(out, "entitlement-private.pem");
writeFileSync(privPath, privateKey.export({ type: "pkcs8", format: "pem" }), { mode: 0o600 });
const spkiB64 = publicKey.export({ type: "spki", format: "der" }).toString("base64");
console.log("Private key written to:", privPath);
console.log("Public key (SHYBLACK_ENTITLEMENT_PUBLIC_KEY, safe to embed in the app):");
console.log(spkiB64);
