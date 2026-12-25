/**
 * Expense Tracker (com.shyblack.finance): 7 free days, then UPI autopay of
 * ₹99 a month or ₹999 a year with Razorpay Subscriptions.
 *
 * It shares this deployment and the Razorpay keys with the ride app and nothing
 * else: every record lives in its own `expense*` collection, and no ride
 * collection is read or written here.
 *
 * There is no webhook. Access is only ever needed when the app asks, so
 * `status` asks Razorpay itself whenever a payment may have changed it.
 */
import { createHash } from "node:crypto";
import type { PaymentMode } from "./mode";
import type { Store } from "./store";

export const EC = {
  accounts: "expenseAccounts", // keyed by email hash
  devices: "expenseDevices", // keyed by device hash
  subscriptions: "expenseSubscriptions", // keyed by Razorpay sub_ id
  plans: "expensePlans", // `${mode}_${plan}_${amount}`
} as const;

export type PlanName = "monthly" | "yearly";
export const PLANS: Readonly<Record<PlanName, { amount: number; period: PlanName; cycles: number }>> = {
  // `cycles` is how many payments one approval covers: 10 years.
  monthly: { amount: 9900, period: "monthly", cycles: 120 },
  yearly: { amount: 99900, period: "yearly", cycles: 10 },
};

const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;
export const TRIAL_MS = 7 * DAY;
/** How long a payment page works; an old page cannot become a second approval. */
const PAGE_LIFE_MS = HOUR;
const PAGE_REUSE_MS = HOUR / 2;
/** A renewal can take a while to clear, and Razorpay retries a failed one for days. */
const RENEWAL_GRACE_MS = 3 * DAY;
const LIVE = ["authenticated", "active", "pending"];
const CLOSED = ["cancelled", "completed", "expired"];

export interface AccountDoc {
  uid: string | null;
  /** Shown in the Firebase console so the owner can find a person. */
  email: string | null;
  trialStartedAt: number;
  trialEndsAt: number;
  trialBlocked: boolean;
  paidUntil: number;
  plan: PlanName | null;
  /** Set by the owner in the Firebase console only. Admins pay in TEST mode. */
  isAdmin: boolean;
}

export interface SubscriptionDoc {
  emailHash: string;
  mode: PaymentMode;
  plan: PlanName;
  status: string;
  paidCount: number;
  startAt: number | null;
  cancelAtEnd: boolean;
  shortUrl: string;
  createdAt: number;
}
type Sub = SubscriptionDoc & { id: string };

export interface RemoteSubscription {
  status: string;
  paidCount: number;
  /** Unix seconds, null before the first cycle. */
  currentStart: number | null;
  currentEnd: number | null;
}

export interface ExpenseGateway {
  createPlan(input: { period: PlanName; amount: number; name: string }): Promise<string>;
  createSubscription(input: {
    planId: string; cycles: number; startAtSec: number | null; expireBySec: number;
  }): Promise<{ id: string; shortUrl: string }>;
  getSubscription(id: string): Promise<RemoteSubscription>;
  cancelSubscription(id: string, atCycleEnd: boolean): Promise<void>;
}

export interface ExpenseDeps {
  store: Store;
  /** Razorpay with that mode's own keys. */
  gateway(mode: PaymentMode): ExpenseGateway;
  /** What normal users pay with ("live" in production). */
  normalMode: PaymentMode;
  /** Removes the login, unless the same person also uses the ride app. */
  removeLogin(uid: string): Promise<void>;
  warn(message: string, data: Record<string, unknown>): void;
  now(): number;
}

export class ExpenseError extends Error {
  constructor(readonly code: "invalid-argument" | "failed-precondition" | "unavailable", message: string) {
    super(message);
  }
}

const sha256 = (text: string) => createHash("sha256").update(text).digest("hex");

/** ravi.kumar+2@gmail.com and ravikumar@gmail.com are one inbox, so one trial. */
export function normalizeEmail(email: string): string {
  const [rawName, rawDomain] = email.trim().toLowerCase().split("@");
  if (!rawName || !rawDomain) throw new ExpenseError("invalid-argument", "bad_email");
  const domain = rawDomain === "googlemail.com" ? "gmail.com" : rawDomain;
  let name = rawName.split("+")[0];
  if (domain === "gmail.com") name = name.replace(/\./g, "");
  return `${name}@${domain}`;
}
export const emailHash = (email: string) => sha256(normalizeEmail(email));

/** The phone id is stored only as a hash; null when the app sent none. */
export function deviceHash(device: unknown): string | null {
  const id = typeof device === "string" ? device.trim() : "";
  return /^[\w-]{8,128}$/.test(id) ? sha256(`device:${id}`) : null;
}

/** Opens the account. The first time, starts 7 free days unless this phone had them. */
function openAccount(d: ExpenseDeps, hash: string, user: ExpenseUser, device: string | null): Promise<AccountDoc> {
  return d.store.runTransaction(async (tx) => {
    const found = await tx.get<AccountDoc>(EC.accounts, hash);
    const claim = device ? await tx.get<{ emailHash: string }>(EC.devices, device) : null;
    if (!found && !device) throw new ExpenseError("failed-precondition", "no_device");
    const now = d.now();
    const free = !claim || claim.emailHash === hash;
    const doc: AccountDoc = found
      ? { ...found, uid: user.uid, email: user.email }
      : {
          uid: user.uid, email: user.email, trialStartedAt: now, trialEndsAt: free ? now + TRIAL_MS : now,
          trialBlocked: !free, paidUntil: 0, plan: null, isAdmin: false,
        };
    if (device && !claim) tx.set(EC.devices, device, { emailHash: hash, createdAt: now });
    if (!found || found.uid !== user.uid || found.email !== user.email) tx.set(EC.accounts, hash, doc);
    return doc;
  });
}

async function openSubscriptions(d: ExpenseDeps, hash: string): Promise<Sub[]> {
  const ids = await d.store.listIdsWhere(EC.subscriptions, "emailHash", hash);
  const docs = await d.store.runTransaction((tx) =>
    Promise.all(ids.map(async (id) => ({ id, doc: await tx.get<SubscriptionDoc>(EC.subscriptions, id) }))));
  return docs
    .flatMap(({ id, doc }) => (doc && !CLOSED.includes(doc.status) ? [{ ...doc, id }] : []))
    .sort((a, b) => b.createdAt - a.createdAt);
}

/** Stores what Razorpay says. Paid time and the payment count only ever go up. */
function applySubscription(
  d: ExpenseDeps, id: string, status: string, paidCount: number, paidUntil: number,
): Promise<{ account: AccountDoc; sub: Sub }> {
  return d.store.runTransaction(async (tx) => {
    const sub = await tx.get<SubscriptionDoc>(EC.subscriptions, id);
    const account = sub && (await tx.get<AccountDoc>(EC.accounts, sub.emailHash));
    if (!sub || !account) throw new ExpenseError("failed-precondition", "unknown_subscription");
    const nextSub: SubscriptionDoc = {
      ...sub,
      status: CLOSED.includes(sub.status) ? sub.status : status,
      paidCount: Math.max(sub.paidCount, paidCount),
    };
    const paid = paidCount > sub.paidCount && paidUntil > 0;
    const nextAccount: AccountDoc = paid
      ? { ...account, paidUntil: Math.max(account.paidUntil, paidUntil), plan: sub.plan }
      : account;
    tx.set(EC.subscriptions, id, nextSub);
    if (paid) tx.set(EC.accounts, sub.emailHash, nextAccount);
    return { account: nextAccount, sub: { ...nextSub, id } };
  });
}

async function refresh(d: ExpenseDeps, sub: Sub) {
  const remote = await d.gateway(sub.mode).getSubscription(sub.id);
  // While a renewal is failing, the current cycle has not been paid for yet.
  const paidTo = ["pending", "halted"].includes(remote.status) ? remote.currentStart : remote.currentEnd;
  return applySubscription(d, sub.id, remote.status, remote.paidCount, remote.paidCount > 0 && paidTo ? paidTo * 1000 : 0);
}

async function stopNow(d: ExpenseDeps, sub: Sub) {
  await d.gateway(sub.mode).cancelSubscription(sub.id, false);
  await applySubscription(d, sub.id, "cancelled", sub.paidCount, 0);
}

const renews = (sub: Sub) => LIVE.includes(sub.status) && !sub.cancelAtEnd;
/** When the free or paid time really ends, before any grace for a renewal. */
const endOf = (a: AccountDoc) => Math.max(a.paidUntil, a.trialEndsAt);

function describe(d: ExpenseDeps, a: AccountDoc, subs: Sub[], email: string) {
  const now = d.now();
  const sub = subs.find(renews) ?? null;
  const ends = endOf(a);
  // Only a payment that follows free or paid days gets grace. Approving autopay after
  // the time has ended opens nothing until the first payment arrives.
  const until = ends + (sub && (sub.paidCount > 0 || sub.startAt) ? RENEWAL_GRACE_MS : 0);
  return {
    email,
    state: until <= now ? "expired" : a.trialEndsAt > now && a.paidUntil <= now ? "trial" : "paid",
    until,
    ends,
    autopay: !!sub,
    paymentFailed: sub?.status === "pending",
    plan: sub?.plan ?? a.plan,
    trialBlocked: a.trialBlocked,
    test: modeOf(d, a) === "test",
    now,
    prices: { monthly: PLANS.monthly.amount / 100, yearly: PLANS.yearly.amount / 100 },
  };
}
const modeOf = (d: ExpenseDeps, a: AccountDoc): PaymentMode => (a.isAdmin === true ? "test" : d.normalMode);

/** The Razorpay plan for this price, made once per mode. A new price makes a new plan. */
async function planId(d: ExpenseDeps, mode: PaymentMode, plan: PlanName): Promise<string> {
  const { amount, period } = PLANS[plan];
  const key = `${mode}_${plan}_${amount}`;
  const known = await d.store.runTransaction((tx) => tx.get<{ id: string }>(EC.plans, key));
  if (known) return known.id;
  const id = await d.gateway(mode).createPlan({ period, amount, name: `Expense Tracker - ShyBlack (${plan})` });
  await d.store.runTransaction(async (tx) => tx.set(EC.plans, key, { id, createdAt: d.now() }));
  return id;
}

export interface ExpenseUser {
  uid: string;
  /** Verified by Google. */
  email: string;
}

/** Everything the app can ask for. Nothing in `data` can set a price, mode or role. */
export async function handleExpense(d: ExpenseDeps, user: ExpenseUser, data: Record<string, unknown>) {
  const { action, plan } = data;
  const hash = emailHash(user.email);
  let account = await openAccount(d, hash, user, deviceHash(data.device));
  let subs = await openSubscriptions(d, hash);
  const refreshAll = async () => {
    const fresh: Sub[] = [];
    for (const sub of subs) {
      const r = await refresh(d, sub);
      account = r.account;
      fresh.push(r.sub);
    }
    subs = fresh;
  };

  switch (action) {
    case "status": {
      // Ask Razorpay when a first payment, renewal or cancellation may have happened.
      const due = d.now() > endOf(account) - DAY;
      if (subs.some((s) => due || s.status !== "active")) {
        await refreshAll().catch((e) => d.warn("Expense refresh failed", { error: String(e) }));
      }
      return describe(d, account, subs, user.email);
    }
    case "sync":
      await refreshAll();
      return describe(d, account, subs, user.email);

    case "checkout": {
      if (plan !== "monthly" && plan !== "yearly") throw new ExpenseError("invalid-argument", "bad_plan");
      await refreshAll();
      // Two approvals would mean two payments every month.
      if (subs.some(renews)) throw new ExpenseError("failed-precondition", "already_on");
      const now = d.now();
      const mode = modeOf(d, account);
      // Free or paid days that are left stay: the first payment is taken after them.
      const startAt = endOf(account) - now > HOUR ? endOf(account) : null;
      const reusable = subs.find((s) => s.status === "created" && s.plan === plan && s.mode === mode &&
        s.startAt === startAt && now - s.createdAt < PAGE_REUSE_MS);
      for (const old of subs) {
        if (old === reusable || old.cancelAtEnd) continue;
        // Best effort for an unused page: it stops working by itself within the hour.
        await stopNow(d, old).catch((e) => d.warn("Could not stop expense subscription", { id: old.id, error: String(e) }));
      }
      if (reusable) return { url: reusable.shortUrl };
      const made = await d.gateway(mode).createSubscription({
        planId: await planId(d, mode, plan),
        cycles: PLANS[plan].cycles,
        startAtSec: startAt === null ? null : Math.floor(startAt / 1000),
        expireBySec: Math.floor((now + PAGE_LIFE_MS) / 1000),
      });
      const doc: SubscriptionDoc = {
        emailHash: hash, mode, plan, status: "created", paidCount: 0, startAt, cancelAtEnd: false,
        shortUrl: made.shortUrl, createdAt: now,
      };
      await d.store.runTransaction(async (tx) => tx.set(EC.subscriptions, made.id, doc));
      return { url: made.shortUrl };
    }

    case "cancel_autopay": {
      await refreshAll();
      for (const sub of subs.filter(renews)) {
        if (sub.status === "active") {
          await d.gateway(sub.mode).cancelSubscription(sub.id, true);
          sub.cancelAtEnd = true;
          const { id, ...doc } = sub;
          await d.store.runTransaction(async (tx) => tx.set(EC.subscriptions, id, doc));
        } else {
          // Nothing has been charged for the coming cycle, so there is none to finish.
          await stopNow(d, sub);
          sub.status = "cancelled";
        }
      }
      return describe(d, account, subs, user.email);
    }

    case "delete_account": {
      await refreshAll();
      // Autopay must end first. If Razorpay does not confirm, the account stays.
      for (const sub of subs) {
        if (CLOSED.includes(sub.status)) continue;
        if (sub.status !== "created") await stopNow(d, sub);
        else await stopNow(d, sub).catch((e) => d.warn("Could not stop expense subscription", { id: sub.id, error: String(e) }));
      }
      // The hash stays, so the free days cannot be used again.
      await d.store.runTransaction(async (tx) => {
        const latest = await tx.get<AccountDoc>(EC.accounts, hash);
        if (latest) tx.set(EC.accounts, hash, { ...latest, uid: null, email: null });
      });
      await d.removeLogin(user.uid);
      return { deleted: true };
    }
    default:
      throw new ExpenseError("invalid-argument", "bad_action");
  }
}
