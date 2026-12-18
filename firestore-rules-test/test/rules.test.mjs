// Firestore security rules, executed in the Firestore emulator against the
// repo's firestore.rules. Demo project only: never touches real data.
//
//   firebase emulators:exec --only firestore --project demo-shyblack \
//     "npm --prefix firestore-rules-test test"
import { readFileSync } from "node:fs";
import { after, before, beforeEach, describe, test } from "node:test";
import {
  assertFails,
  assertSucceeds,
  initializeTestEnvironment,
} from "@firebase/rules-unit-testing";
import { deleteDoc, doc, getDoc, setDoc, updateDoc } from "firebase/firestore";

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-shyblack",
    firestore: { rules: readFileSync(new URL("../../firestore.rules", import.meta.url), "utf8") },
  });
});
after(async () => env?.cleanup());

const NOW = Date.UTC(2026, 11, 18);
const seed = {
  users: { uidA: { activeSessionId: "sA", sessionStartedAt: NOW, lastPayment: null } },
  sessions: {
    sA: { uid: "uidA", createdAt: NOW, revokedAt: null, revokedReason: null },
    sB: { uid: "uidB", createdAt: NOW, revokedAt: null, revokedReason: null },
  },
  entitlements: { uidA: { mode: "live", uid: "uidA", status: "active", activatedAt: NOW, expiresAt: NOW + 1 } },
  payments: {
    order_A: { mode: "live", uid: "uidA", orderId: "order_A", status: "captured" },
    order_B: { mode: "live", uid: "uidB", orderId: "order_B", status: "captured" },
  },
  mandates: { uidA: { mode: "test", uid: "uidA", status: "active", tokenId: "token_A" } },
  renewals: { uidA_1: { mode: "test", uid: "uidA", status: "notified" } },
  webhookEvents: { evt_1: { type: "payment.captured", result: "granted" } },
  auditLog: { a1: { type: "entitlement_granted", uid: "uidA" } },
  mandateTokens: { token_A: { uid: "uidA", customerId: "cust_A" } },
  tokenEvents: { token_A: { status: "active", at: NOW } },
};

beforeEach(async () => {
  await env.clearFirestore();
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    for (const [col, docs] of Object.entries(seed)) {
      for (const [id, data] of Object.entries(docs)) await setDoc(doc(db, col, id), data);
    }
  });
});

const asA = () => env.authenticatedContext("uidA").firestore();
const asB = () => env.authenticatedContext("uidB").firestore();
const anon = () => env.unauthenticatedContext().firestore();

describe("owner can read only their own records", () => {
  test("own user, session, entitlement, payment, mandate, renewal", async () => {
    const db = asA();
    for (const [c, id] of [
      ["users", "uidA"], ["sessions", "sA"], ["entitlements", "uidA"],
      ["payments", "order_A"], ["mandates", "uidA"], ["renewals", "uidA_1"],
    ]) {
      await assertSucceeds(getDoc(doc(db, c, id)));
    }
  });

  test("another user's records are refused", async () => {
    const db = asB();
    for (const [c, id] of [
      ["users", "uidA"], ["sessions", "sA"], ["entitlements", "uidA"],
      ["payments", "order_A"], ["mandates", "uidA"], ["renewals", "uidA_1"],
    ]) {
      await assertFails(getDoc(doc(db, c, id)));
    }
    await assertFails(getDoc(doc(asA(), "payments", "order_B")));
  });

  test("signed-out clients read nothing", async () => {
    const db = anon();
    for (const [c, id] of [["users", "uidA"], ["entitlements", "uidA"], ["payments", "order_A"]]) {
      await assertFails(getDoc(doc(db, c, id)));
    }
  });
});

describe("clients can never write payment state", () => {
  test("cannot grant itself an entitlement (create, update or delete)", async () => {
    const db = asA();
    await assertFails(setDoc(doc(db, "entitlements", "uidA"), { status: "active", expiresAt: NOW * 2 }));
    await assertFails(updateDoc(doc(db, "entitlements", "uidA"), { expiresAt: NOW * 2 }));
    await assertFails(updateDoc(doc(db, "entitlements", "uidA"), { mode: "live" }));
    await assertFails(deleteDoc(doc(db, "entitlements", "uidA")));
    await assertFails(setDoc(doc(asB(), "entitlements", "uidB"), { status: "active" }));
  });

  test("cannot create or modify payments", async () => {
    const db = asA();
    await assertFails(setDoc(doc(db, "payments", "order_new"), { uid: "uidA", status: "captured" }));
    await assertFails(updateDoc(doc(db, "payments", "order_A"), { status: "captured", mode: "live" }));
    await assertFails(deleteDoc(doc(db, "payments", "order_A")));
  });

  test("cannot change mandate status, renewals, sessions or user", async () => {
    const db = asA();
    await assertFails(updateDoc(doc(db, "mandates", "uidA"), { status: "cancelled" }));
    await assertFails(setDoc(doc(db, "mandates", "uidA"), { status: "active", mode: "live" }));
    await assertFails(updateDoc(doc(db, "renewals", "uidA_1"), { status: "captured" }));
    await assertFails(updateDoc(doc(db, "sessions", "sA"), { revokedAt: null }));
    await assertFails(setDoc(doc(db, "sessions", "sNew"), { uid: "uidA", revokedAt: null }));
    await assertFails(updateDoc(doc(db, "users", "uidA"), { activeSessionId: "sNew" }));
  });
});

describe("server-only collections", () => {
  for (const [c, id] of [
    ["webhookEvents", "evt_1"], ["auditLog", "a1"], ["mandateTokens", "token_A"], ["tokenEvents", "token_A"],
  ]) {
    test(`${c}: no client read or write, even for the owner`, async () => {
      await assertFails(getDoc(doc(asA(), c, id)));
      await assertFails(setDoc(doc(asA(), c, "x"), { uid: "uidA" }));
      await assertFails(deleteDoc(doc(asA(), c, id)));
    });
  }

  test("unknown collections are closed", async () => {
    await assertFails(getDoc(doc(asA(), "anything", "x")));
    await assertFails(setDoc(doc(asA(), "anything", "x"), { a: 1 }));
  });
});
