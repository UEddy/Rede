/**
 * What must hold across every Worker instance: sign-in nonces, the abuse limits, the free test
 * SOL a new vault gets, Seeker owners' reports, vault lookups and breach headlines from the news. In production one Durable
 * Object keeps them; tests and the local Node server use the in-memory version.
 */
export interface Ledger {
  /** True the first time a key is used, false after that. */
  once(key: string, ttlMs: number): Promise<boolean>;
  /** Counts one use of `key` and says whether it is still within `limit` uses per window. */
  take(key: string, limit: number, windowMs: number): Promise<boolean>;
  /** Adds `value` to a short list kept under `key` (at most 20, newest kept). Each value lasts `ttlMs` from when it was last added. */
  add(key: string, value: string, ttlMs: number): Promise<boolean>;
  /** The list kept under `key`, or an empty one. */
  members(key: string): Promise<string[]>;
}

interface Entry {
  count: number;
  expiresAt: number;
  values?: string[];
  /** When each value in `values` lapses; lists stored before this existed lapse with the whole entry. */
  until?: number[];
}

/** The shared rules, over any key-value store with expiry. */
export class LedgerRules implements Ledger {
  constructor(
    private readonly store: { get(k: string): Promise<Entry | undefined>; put(k: string, v: Entry): Promise<void> },
    private readonly now: () => number = Date.now,
  ) {}

  async once(key: string, ttlMs: number): Promise<boolean> {
    const t = this.now();
    const e = await this.store.get(key);
    if (e && e.expiresAt > t) return false;
    await this.store.put(key, { count: 1, expiresAt: t + ttlMs });
    return true;
  }

  async take(key: string, limit: number, windowMs: number): Promise<boolean> {
    const t = this.now();
    const e = await this.store.get(key);
    const live = e && e.expiresAt > t ? e : { count: 0, expiresAt: t + windowMs };
    if (live.count >= limit) return false;
    await this.store.put(key, { count: live.count + 1, expiresAt: live.expiresAt });
    return true;
  }

  async add(key: string, value: string, ttlMs: number): Promise<boolean> {
    const t = this.now();
    const kept = this.live(await this.store.get(key), t).filter(([v]) => v !== value).concat([[value, t + ttlMs]]).slice(-20);
    await this.store.put(key, {
      count: kept.length,
      expiresAt: Math.max(...kept.map(([, u]) => u)),
      values: kept.map(([v]) => v),
      until: kept.map(([, u]) => u),
    });
    return true;
  }

  /** The values still in date, each with when it lapses. */
  private live(e: Entry | undefined, t: number): [string, number][] {
    if (!e || e.expiresAt <= t) return [];
    return (e.values ?? []).map((v, i): [string, number] => [v, e.until?.[i] ?? e.expiresAt]).filter(([, u]) => u > t);
  }

  async members(key: string): Promise<string[]> {
    return this.live(await this.store.get(key), this.now()).map(([v]) => v);
  }
}

export function memoryLedger(now: () => number = Date.now): Ledger {
  const m = new Map<string, Entry>();
  return new LedgerRules({ get: async (k) => m.get(k), put: async (k, v) => void m.set(k, v) }, now);
}

/** Minimal shapes of the Durable Object APIs used here, so this file needs no Workers types. */
interface DoStorage {
  get<T>(key: string): Promise<T | undefined>;
  put<T>(key: string, value: T): Promise<void>;
  delete(key: string): Promise<boolean>;
  list<T>(opts: { limit?: number }): Promise<Map<string, T>>;
  setAlarm(time: number): Promise<void>;
  getAlarm(): Promise<number | null>;
}
interface DoState {
  storage: DoStorage;
  blockConcurrencyWhile<T>(fn: () => Promise<T>): Promise<T>;
}
export interface DoNamespace {
  idFromName(name: string): unknown;
  get(id: unknown): { fetch(url: string, init?: RequestInit): Promise<Response> };
}

/**
 * The Durable Object. A single instance ("ledger") handles every request in turn, so a count
 * can't be raced. Expired keys are swept by a daily alarm.
 */
export class LedgerObject {
  private readonly rules: LedgerRules;

  constructor(private readonly state: DoState) {
    const s = state.storage;
    this.rules = new LedgerRules({ get: (k) => s.get<Entry>(k), put: (k, v) => s.put(k, v) });
  }

  async fetch(req: Request): Promise<Response> {
    const b = (await req.json()) as { op: "once" | "take" | "add" | "members"; key: string; value?: string; ttlMs?: number; limit?: number; windowMs?: number };
    if ((await this.state.storage.getAlarm()) == null) await this.state.storage.setAlarm(Date.now() + 86_400_000);
    if (b.op === "members") return Response.json({ ok: true, values: await this.rules.members(b.key) });
    const ok =
      b.op === "once"
        ? await this.rules.once(b.key, b.ttlMs ?? 86_400_000)
        : b.op === "add"
          ? await this.rules.add(b.key, String(b.value ?? ""), b.ttlMs ?? 86_400_000)
          : await this.rules.take(b.key, b.limit ?? 1, b.windowMs ?? 60_000);
    return Response.json({ ok });
  }

  async alarm(): Promise<void> {
    const now = Date.now();
    const all = await this.state.storage.list<Entry>({ limit: 5000 });
    for (const [k, v] of all) if (v.expiresAt <= now) await this.state.storage.delete(k);
    await this.state.storage.setAlarm(now + 86_400_000);
  }
}

/** The Worker's side: sends each call to the one ledger object. */
export function durableLedger(ns: DoNamespace): Ledger {
  const stub = () => ns.get(ns.idFromName("ledger"));
  const send = async (body: object) => {
    const r = await stub().fetch("https://ledger/", { method: "POST", body: JSON.stringify(body) });
    if (!r.ok) throw new Error(`ledger ${r.status}`);
    return (await r.json()) as { ok: boolean; values?: string[] };
  };
  const call = async (body: object) => (await send(body)).ok;
  return {
    once: (key, ttlMs) => call({ op: "once", key, ttlMs }),
    take: (key, limit, windowMs) => call({ op: "take", key, limit, windowMs }),
    add: (key, value, ttlMs) => call({ op: "add", key, value, ttlMs }),
    members: async (key) => (await send({ op: "members", key })).values ?? [],
  };
}
