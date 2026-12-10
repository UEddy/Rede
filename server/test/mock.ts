import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import type { FetchLike } from "../src/coingecko.js";

const dir = fileURLToPath(new URL("./fixtures/", import.meta.url));
export const fixture = (name: string): any => JSON.parse(readFileSync(dir + name, "utf8"));

/** Recorded on 2026-12-10; `now` for tests that look at price history. */
export const RECORDED_AT = 1796892710000;
export const BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
export const RISKY = "EbVmaeDwiXbGrSgsEcTb84dfbVcJYGMtydFU2MYqcjgj";

export type Route = [RegExp, (url: string, init?: RequestInit) => unknown | Response];

/**
 * A fetch that answers from recorded CoinGecko responses. Unknown URLs fail the test loudly,
 * so no test can reach the network by accident.
 */
export function mockFetch(routes: Route[]): FetchLike & { calls: string[] } {
  const calls: string[] = [];
  const f = (async (url: string, init?: RequestInit) => {
    calls.push(url);
    for (const [re, handler] of routes) {
      if (re.test(url)) {
        const out = handler(url, init);
        if (out instanceof Response) return out;
        return new Response(JSON.stringify(out), { status: 200, headers: { "content-type": "application/json" } });
      }
    }
    throw new Error(`Unmocked URL: ${url}`);
  }) as FetchLike & { calls: string[] };
  f.calls = calls;
  return f;
}

export const status = (code: number) => () => new Response("{}", { status: code });

/** Routes for the keyless public API, which the recorded fixtures came from. */
export const coingeckoRoutes: Route[] = [
  [/\/exchanges\?per_page=250&page=\d+$/, (u) => fixture(`exchanges_p${/&page=(\d+)/.exec(u)![1]}.json`)],
  [/\/search\?query=solana$/i, () => fixture("search_solana.json")],
  [/\/search\?query=sol$/i, () => fixture("search_solana.json")],
  [/\/search\?query=bonk$/i, () => fixture("search_bonk.json")],
  [/\/search\?query=qc$/i, () => fixture("search_qc.json")],
  [/\/search\?query=/, () => ({ coins: [] })],
  [/\/coins\/solana\/market_chart\?/, () => fixture("mc_solana_30d.json")],
  [/\/coins\/bonk\?/, () => fixture("coins_bonk.json")],
  [/\/coins\/uquid-coin\?/, () => ({ platforms: { ethereum: "0x8806926Ab68EB5a7b909DcAf6FdBe5d93271D6e2" } })],
  [/\/simple\/price\?/, () => fixture("simple_price.json")],
  [new RegExp(`/tokens/${BONK}/info`), () => fixture("gt_token_info.json")],
  [new RegExp(`/tokens/${BONK}/pools`), () => fixture("gt_token_pools.json")],
  [new RegExp(`/tokens/${RISKY}/info`), () => fixture("gt_risky_info.json")],
  [new RegExp(`/tokens/${RISKY}/pools`), () => fixture("gt_risky_pools.json")],
  [/\/simple\/networks\/solana\/token_price\//, () => fixture("gt_token_price.json")],
];
