import type { Firestore } from "firebase-admin/firestore";
import type { Store, Tx } from "./core/store";

export class FirestoreStore implements Store {
  constructor(private readonly db: Firestore) {}

  runTransaction<T>(fn: (tx: Tx) => Promise<T>): Promise<T> {
    return this.db.runTransaction(async (t) => {
      const tx: Tx = {
        get: async <U>(c: string, id: string) => {
          const snap = await t.get(this.db.collection(c).doc(id));
          return snap.exists ? (snap.data() as U) : null;
        },
        set: (c, id, data) => {
          t.set(this.db.collection(c).doc(id), data);
        },
      };
      return fn(tx);
    });
  }

  async listExpiredActiveEntitlements(nowMs: number): Promise<string[]> {
    const snap = await this.db
      .collection("entitlements")
      .where("status", "==", "active")
      .where("expiresAt", "<=", nowMs)
      .limit(500)
      .get();
    return snap.docs.map((doc) => doc.id);
  }

  async listIdsWhere(collection: string, field: string, value: string): Promise<string[]> {
    const snap = await this.db.collection(collection).where(field, "==", value).limit(500).get();
    return snap.docs.map((doc) => doc.id);
  }
}
