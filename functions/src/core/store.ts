/**
 * Minimal transactional document store. Production uses Firestore
 * (firestoreStore.ts); tests use MemoryStore. Like Firestore, a transaction
 * must perform all reads before any write.
 */
export interface Tx {
  get<T>(collection: string, id: string): Promise<T | null>;
  set(collection: string, id: string, data: object): void;
}

export interface Store {
  runTransaction<T>(fn: (tx: Tx) => Promise<T>): Promise<T>;
  /** uids whose entitlement is still marked active but has expired. */
  listExpiredActiveEntitlements(nowMs: number): Promise<string[]>;
  /** Ids of documents whose `field` equals `value` (at most 500). */
  listIdsWhere(collection: string, field: string, value: string): Promise<string[]>;
}

export class MemoryStore implements Store {
  readonly data = new Map<string, Map<string, object>>();
  private queue: Promise<unknown> = Promise.resolve();

  private col(name: string): Map<string, object> {
    let c = this.data.get(name);
    if (!c) {
      c = new Map();
      this.data.set(name, c);
    }
    return c;
  }

  doc<T>(collection: string, id: string): T | null {
    const v = this.col(collection).get(id);
    return v ? (structuredClone(v) as T) : null;
  }

  all<T>(collection: string): T[] {
    return [...this.col(collection).values()].map(
      (v) => structuredClone(v) as T,
    );
  }

  runTransaction<T>(fn: (tx: Tx) => Promise<T>): Promise<T> {
    // Serialise transactions, like Firestore's optimistic retries would.
    const run = this.queue.then(async () => {
      const writes: Array<[string, string, object]> = [];
      const tx: Tx = {
        get: async <U>(c: string, id: string) => {
          if (writes.length > 0) {
            throw new Error("Transaction read after write");
          }
          return this.doc<U>(c, id);
        },
        set: (c, id, d) => {
          writes.push([c, id, structuredClone(d)]);
        },
      };
      const result = await fn(tx);
      for (const [c, id, d] of writes) this.col(c).set(id, d);
      return result;
    });
    this.queue = run.catch(() => undefined);
    return run;
  }

  async listExpiredActiveEntitlements(nowMs: number): Promise<string[]> {
    return [...this.col("entitlements").entries()]
      .filter(([, v]) => {
        const e = v as { status?: string; expiresAt?: number };
        return e.status === "active" && (e.expiresAt ?? 0) <= nowMs;
      })
      .map(([k]) => k);
  }

  async listIdsWhere(collection: string, field: string, value: string): Promise<string[]> {
    return [...this.col(collection).entries()]
      .filter(([, v]) => (v as Record<string, unknown>)[field] === value)
      .map(([k]) => k);
  }
}
