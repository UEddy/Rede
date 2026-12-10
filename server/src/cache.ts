/** Small in-memory TTL cache. Good enough for one Worker isolate or one Node process. */
export class TtlCache {
  private store = new Map<string, { expires: number; value: unknown }>();

  constructor(private now: () => number = Date.now, private maxEntries = 2000) {}

  get<T>(key: string): T | undefined {
    const hit = this.store.get(key);
    if (!hit) return undefined;
    if (hit.expires <= this.now()) {
      this.store.delete(key);
      return undefined;
    }
    return hit.value as T;
  }

  set(key: string, value: unknown, ttlSeconds: number): void {
    if (this.store.size >= this.maxEntries) {
      const oldest = this.store.keys().next().value;
      if (oldest !== undefined) this.store.delete(oldest);
    }
    this.store.set(key, { expires: this.now() + ttlSeconds * 1000, value });
  }
}
