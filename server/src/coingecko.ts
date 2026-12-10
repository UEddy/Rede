import { TtlCache } from "./cache.js";

export type FetchLike = (input: string, init?: RequestInit) => Promise<Response>;

export interface CoinGeckoOptions {
  /** CoinGecko Pro API key (Analyst plan). Server secret, never sent to the app. */
  apiKey?: string;
  /**
   * Development only: with no key, use the keyless public API and the public GeckoTerminal API
   * (same onchain response format). Production always runs with a Pro key.
   */
  allowPublicFallback?: boolean;
  fetch?: FetchLike;
  cache?: TtlCache;
}

export class CoinGeckoError extends Error {
  constructor(public status: number, public path: string, message: string) {
    super(message);
  }
}

const PRO_BASE = "https://pro-api.coingecko.com/api/v3";
const PUBLIC_BASE = "https://api.coingecko.com/api/v3";
const PUBLIC_ONCHAIN_BASE = "https://api.geckoterminal.com/api/v2";

/** Thin CoinGecko client: one place for the key, caching and error handling. */
export class CoinGecko {
  private fetchImpl: FetchLike;
  private cache: TtlCache;

  constructor(private opts: CoinGeckoOptions) {
    this.fetchImpl = opts.fetch ?? ((input, init) => fetch(input, init));
    this.cache = opts.cache ?? new TtlCache();
    if (!opts.apiKey && !opts.allowPublicFallback) {
      throw new Error("COINGECKO_API_KEY is not set");
    }
  }

  get mode(): "pro" | "public" {
    return this.opts.apiKey ? "pro" : "public";
  }

  /** Builds the request URL for a path such as `/exchanges` or `/onchain/networks/solana/...`. */
  url(path: string, params: Record<string, string | number | undefined> = {}): string {
    let base = PRO_BASE;
    let p = path;
    if (!this.opts.apiKey) {
      if (path.startsWith("/onchain/")) {
        base = PUBLIC_ONCHAIN_BASE;
        p = path.slice("/onchain".length);
      } else {
        base = PUBLIC_BASE;
      }
    }
    const qs = Object.entries(params)
      .filter(([, v]) => v !== undefined && v !== "")
      .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`)
      .join("&");
    return `${base}${p}${qs ? `?${qs}` : ""}`;
  }

  async get<T>(path: string, params: Record<string, string | number | undefined> = {}, ttlSeconds = 60): Promise<T> {
    const url = this.url(path, params);
    const cached = this.cache.get<T>(url);
    if (cached !== undefined) return cached;

    const headers: Record<string, string> = { accept: "application/json" };
    if (this.opts.apiKey) headers["x-cg-pro-api-key"] = this.opts.apiKey;

    const res = await this.fetchImpl(url, { headers });
    if (!res.ok) {
      // Never echo the request headers: they hold the key.
      throw new CoinGeckoError(res.status, path, `CoinGecko ${res.status} on ${path}`);
    }
    const body = (await res.json()) as T;
    this.cache.set(url, body, ttlSeconds);
    return body;
  }
}
