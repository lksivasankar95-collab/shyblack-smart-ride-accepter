// Firestore rules tests (EMULATOR). Clients may only READ their own
// user, session, entitlement, payment, mandate and renewal documents;
// every write is denied (all writes go through Cloud Functions / Admin SDK).
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, test } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import {
  collection, deleteDoc, doc, getDoc, getDocs, query, setDoc, updateDoc, where,
} from "firebase/firestore";

const OWNER = "uidA";
const OTHER = "uidB";
let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-shyblack",
    // RULES_PATH lets a mutation check run the suite against a broken copy.
    firestore: {
      rules: readFileSync(process.env.RULES_PATH ?? new URL("../firestore.rules", import.meta.url), "utf8"),
    },
  });
});
after(async () => env?.cleanup());

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "users/uidA"), { activeSessionId: "s1" });
    await setDoc(doc(db, "users/uidB"), { activeSessionId: "s2" });
    await setDoc(doc(db, "sessions/s1"), { uid: OWNER, status: "active" });
    await setDoc(doc(db, "sessions/s2"), { uid: OTHER, status: "active" });
    await setDoc(doc(db, "entitlements/uidA"), { status: "active", expiresAt: 1 });
    await setDoc(doc(db, "entitlements/uidB"), { status: "active", expiresAt: 1 });
    await setDoc(doc(db, "payments/order_A"), { uid: OWNER, status: "captured" });
    await setDoc(doc(db, "payments/order_B"), { uid: OTHER, status: "captured" });
    await setDoc(doc(db, "mandates/uidA"), { status: "active" });
    await setDoc(doc(db, "mandates/uidB"), { status: "active" });
    await setDoc(doc(db, "renewals/r_A"), { uid: OWNER, status: "notified" });
    await setDoc(doc(db, "renewals/r_B"), { uid: OTHER, status: "notified" });
    for (const c of ["webhookEvents", "auditLog", "mandateTokens", "tokenEvents"]) {
      await setDoc(doc(db, `${c}/x`), { uid: OWNER });
    }
  });
});

const owner = () => env.authenticatedContext(OWNER).firestore();
const anon = () => env.unauthenticatedContext().firestore();

const ownDocs = ["users/uidA", "sessions/s1", "entitlements/uidA", "payments/order_A", "mandates/uidA", "renewals/r_A"];
const otherDocs = ["users/uidB", "sessions/s2", "entitlements/uidB", "payments/order_B", "mandates/uidB", "renewals/r_B"];
const internal = ["webhookEvents/x", "auditLog/x", "mandateTokens/x", "tokenEvents/x"];

describe("reads", () => {
  test("owner can read each of their own documents", async () => {
    for (const p of ownDocs) await assertSucceeds(getDoc(doc(owner(), p)));
  });
  test("owner cannot read another user's documents", async () => {
    for (const p of otherDocs) await assertFails(getDoc(doc(owner(), p)));
  });
  test("signed-out clients can read nothing", async () => {
    for (const p of [...ownDocs, ...internal]) await assertFails(getDoc(doc(anon(), p)));
  });
  test("internal collections are unreadable even by the owner", async () => {
    for (const p of internal) await assertFails(getDoc(doc(owner(), p)));
  });
  test("queries must be limited to the caller's own uid", async () => {
    for (const c of ["sessions", "payments", "renewals"]) {
      await assertSucceeds(getDocs(query(collection(owner(), c), where("uid", "==", OWNER))));
      await assertFails(getDocs(collection(owner(), c)));
      await assertFails(getDocs(query(collection(owner(), c), where("uid", "==", OTHER))));
    }
  });
});

describe("writes are always denied", () => {
  test("owner cannot grant, extend or revive anything", async () => {
    const db = owner();
    await assertFails(setDoc(doc(db, "entitlements/uidA"), { status: "active", expiresAt: 9e15 }));
    await assertFails(updateDoc(doc(db, "entitlements/uidA"), { expiresAt: 9e15 }));
    await assertFails(setDoc(doc(db, "entitlements/uidNew"), { status: "active" }));
    await assertFails(updateDoc(doc(db, "sessions/s1"), { status: "active" }));
    await assertFails(setDoc(doc(db, "sessions/forged"), { uid: OWNER, status: "active" }));
    await assertFails(updateDoc(doc(db, "users/uidA"), { activeSessionId: "forged" }));
    await assertFails(setDoc(doc(db, "payments/order_fake"), { uid: OWNER, status: "captured" }));
    await assertFails(updateDoc(doc(db, "payments/order_A"), { status: "captured" }));
    await assertFails(updateDoc(doc(db, "mandates/uidA"), { status: "active" }));
    await assertFails(setDoc(doc(db, "renewals/r_fake"), { uid: OWNER, status: "captured" }));
  });
  test("owner cannot delete their documents (e.g. a refund or revocation record)", async () => {
    for (const p of ownDocs) await assertFails(deleteDoc(doc(owner(), p)));
  });
  test("internal collections cannot be written", async () => {
    for (const p of internal) await assertFails(setDoc(doc(owner(), p), { uid: OWNER }));
    await assertFails(setDoc(doc(owner(), "webhookEvents/evt_forged"), { processed: true }));
  });
  test("signed-out clients cannot write", async () => {
    await assertFails(setDoc(doc(anon(), "entitlements/uidA"), { status: "active" }));
    await assertFails(setDoc(doc(anon(), "anything/x"), { a: 1 }));
  });
  test("unknown collections are closed", async () => {
    await assertFails(setDoc(doc(owner(), "random/x"), { a: 1 }));
    await assertFails(getDoc(doc(owner(), "random/x")));
  });
});
