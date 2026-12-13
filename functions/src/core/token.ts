import { createSign, createVerify } from "node:crypto";

/**
 * Entitlement token checked offline by the Android app before every tap.
 *
 * Format: base64url(JSON payload) + "." + base64url(ECDSA P-256 / SHA-256
 * DER signature over the ASCII bytes of the first part). ECDSA P-256 is used
 * because Ed25519 is not available on Android below API 33 (minSdk is 28).
 */
export interface EntitlementTokenPayload {
  v: 1;
  uid: string;
  sid: string;
  /** Server time the token was issued (ms since epoch). */
  iat: number;
  /** Token expiry: min(iat + TTL, subscription expiry). */
  exp: number;
  /** Subscription expiry (ms since epoch), for display only. */
  subExp: number;
}

export function signEntitlementToken(
  payload: EntitlementTokenPayload,
  privateKeyPem: string,
): string {
  const body = Buffer.from(JSON.stringify(payload)).toString("base64url");
  const signer = createSign("SHA256");
  signer.update(body);
  const sig = signer.sign(privateKeyPem).toString("base64url");
  return `${body}.${sig}`;
}

/** Used by tests; the app has its own Kotlin verifier. */
export function verifyEntitlementToken(
  token: string,
  publicKeyPem: string,
): EntitlementTokenPayload | null {
  const parts = token.split(".");
  if (parts.length !== 2) return null;
  const verifier = createVerify("SHA256");
  verifier.update(parts[0]);
  if (!verifier.verify(publicKeyPem, Buffer.from(parts[1], "base64url"))) {
    return null;
  }
  return JSON.parse(Buffer.from(parts[0], "base64url").toString("utf8"));
}
