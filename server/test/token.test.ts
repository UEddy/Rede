import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { CoinGecko } from "../src/coingecko.js";
import { checkToken } from "../src/token.js";
import { countedLiquidity } from "../src/token.js";
import { fixture, mockFetch, type Route } from "./mock.js";

/** Recorded from CoinGecko's onchain data (GeckoTerminal) on 2026-12-10 at about 16:45 UTC. */
const AT = Date.parse("2026-12-10T16:46:00Z");
const BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const FRESH = "4tiefphNHJ5yX42SL8sbXVtMK9y2VZ5F48QN7j6rpump"; // "Get Rich Once" on pump.fun, minutes old
const METEORA = "Db4NsjsNbe7aHhmZaQdH2i3fMUSAoNhc4dtDbeP4DQbN";
const WALLET = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
/** Recorded the same day at about 21:39 UTC: the coins people paste most, which must never read as scams. */
const WELL_KNOWN: [string, string, string][] = [
  ["usdc", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", "USDC"],
  ["usdt", "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", "USDT"],
  ["wsol", "So11111111111111111111111111111111111111112", "SOL"],
  ["jup", "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", "JUP"],
  ["skr", "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", "SKR"],
];

const routes: Route[] = [
  ...[["bonk", BONK], ["fresh", FRESH], ["meteora", METEORA], ...WELL_KNOWN.map(([n, m]) => [n, m])].flatMap(([n, m]) => [
    [new RegExp(`/tokens/${m}/info`), () => fixture(`token/${n}_info.json`)] as Route,
    [new RegExp(`/tokens/${m}/pools`), () => fixture(`token/${n}_pools.json`)] as Route,
  ]),
  [/\/tokens\/\w+\/(info|pools)/, () => new Response(JSON.stringify({ errors: [{ status: "404" }] }), { status: 404 })],
  [/simple\/price\?ids=usd-coin&vs_currencies=ngn/, () => ({ "usd-coin": { ngn: 1500 } })],
];
const cg = () => new CoinGecko({ allowPublicFallback: true, fetch: mockFetch(routes) });

describe("checkToken (F7)", () => {
  it("calls a minutes-old pump.fun token with almost no liquidity risky", async () => {
    const r = await checkToken(cg(), FRESH, "usd", AT);
    expect(r.verdict).toBe("risky");
    expect(r.symbol).toBe("GRO");
    expect(r.poolAgeHours!).toBeLessThan(1);
    expect(r.liquidity!.amount).toBeLessThan(1_000);
    expect(r.headline).toMatch(/^Risky: \$GRO is \d+ minutes old and has \$[\d,.]+ in its pools\.$/);
    expect(r.signals[0]!.level).toBe("danger");
  });

  it("reads the trading so far: few wallets, many trades, a falling price", async () => {
    const r = await checkToken(cg(), FRESH, "usd", AT);
    expect(r.signals.some((s) => s.text.startsWith("Only 16 wallets made 232 trades since it started trading."))).toBe(true);
    expect(r.signals.some((s) => s.text === "It fell 75% since it started trading.")).toBe(true);
    // An ordinary young pool with many traders gets neither.
    const m = await checkToken(cg(), METEORA, "usd", AT);
    expect(m.signals.some((s) => /wallets made|fell|up \d+%/.test(s.text))).toBe(false);
  });

  it("gives liquidity in your currency", async () => {
    const r = await checkToken(cg(), FRESH, "ngn", AT);
    expect(r.liquidity!.currency).toBe("ngn");
    expect(r.signals.some((s) => /NGN sits in its pools/.test(s.text))).toBe(true);
  });

  it("flags a brand-new pool even with some liquidity", async () => {
    const r = await checkToken(cg(), METEORA, "usd", AT);
    expect(r.verdict).toBe("risky");
    expect(r.signals.some((s) => s.level === "caution" && /thin/.test(s.text))).toBe(true);
  });

  it("treats a listed coin with deep pools as established", async () => {
    const r = await checkToken(cg(), BONK, "usd", AT);
    expect(r.coingeckoId).toBe("bonk");
    expect(r.mintAuthority).toBe(false);
    expect(r.freezeAuthority).toBe(false);
    expect(r.holders).toBeGreaterThan(1_000_000);
    expect(["established", "caution"]).toContain(r.verdict);
    expect(r.signals.every((s) => s.level !== "danger")).toBe(true);
  });

  it.each(WELL_KNOWN)("calls %s established, with its own price", async (_n, mint, symbol) => {
    const r = await checkToken(cg(), mint, "usd", AT);
    expect(r.verdict).toBe("established");
    expect(r.signals.every((s) => s.level !== "danger")).toBe(true);
    expect(r.headline.startsWith(`$${symbol} is a coin CoinGecko lists and has `)).toBe(true);
    expect(r.headline).toMatch(/ lists and has \$[\d,]+ in its (20 busiest )?pools\./);
    expect(r.signals.some((x) => /^(Its oldest trading pool opened .* ago|Its 20 busiest pools have traded for .* or more)\.$/.test(x.text))).toBe(true);
    if (symbol === "USDC" || symbol === "USDT") expect(Math.abs(r.priceUsd! - 1)).toBeLessThan(0.02);
  });

  it("states the real reasons, in a sentence", async () => {
    const r = await checkToken(cg(), METEORA, "usd", AT);
    expect(r.headline).not.toMatch(/young or thinly traded|has more can/);
    expect(r.headline).toMatch(/^Risky: \$\S+ (is|has|can)/);
  });

  it("names a copy of a listed coin's ticker, and leaves the real one alone", async () => {
    // The fresh pump.fun token, wearing $SKR's ticker, at its own address.
    const FAKE = "ExQRYF7hBqGnLHSWg3nbZ2zSPMNfW8qkVc5d3rTxpump";
    const swap = (o: unknown) => JSON.parse(JSON.stringify(o).replaceAll(FRESH, FAKE).replaceAll('"GRO"', '"SKR"').replaceAll("Get Rich Once", "Seeker"));
    const seeker = { coins: [{ id: "seeker-2", name: "Seeker", symbol: "skr", market_cap_rank: 410 }, { id: "skr-copy", name: "SKR", symbol: "SKR", market_cap_rank: null }] };
    const copyRoutes: Route[] = [
      [new RegExp(`/tokens/${FAKE}/info`), () => swap(fixture("token/fresh_info.json"))],
      [new RegExp(`/tokens/${FAKE}/pools`), () => swap(fixture("token/fresh_pools.json"))],
      [/\/search\?query=SKR/, () => seeker],
      [/\/coins\/seeker-2\?/, () => ({ platforms: { solana: WELL_KNOWN[4][1] } })],
      ...routes,
    ];
    const c = new CoinGecko({ allowPublicFallback: true, fetch: mockFetch(copyRoutes) });
    const r = await checkToken(c, FAKE, "usd", AT);
    expect(r.verdict).toBe("risky");
    expect(r.copies).toEqual({ id: "seeker-2", name: "Seeker", symbol: "SKR", mint: WELL_KNOWN[4][1] });
    expect(r.headline).toMatch(/^Risky: \$SKR isn't the real \$SKR: that one is at SKRb…ZhW3/);
    expect(r.signals[0].text).toBe("It isn't the real $SKR (Seeker). CoinGecko lists $SKR on Solana at SKRb…ZhW3, a different address.");
    // The real SKR is listed, so it is never compared with itself.
    const real = await checkToken(c, WELL_KNOWN[4][1], "usd", AT);
    expect(real.copies).toBeUndefined();
  });

  it("says when an address isn't a token", async () => {
    expect((await checkToken(cg(), WALLET, "usd", AT)).verdict).toBe("not_a_token");
    expect((await checkToken(cg(), "hello", "usd", AT)).verdict).toBe("not_a_token");
  });

  it("is served at /v1/token with attribution", async () => {
    const f = mockFetch(routes);
    const app = createApp({ cg: new CoinGecko({ allowPublicFallback: true, fetch: f }), fetch: f, rpcMainnet: "x", rpcDevnet: "x", sessionSecret: "s", siwsDomains: [], now: () => AT });
    const r = await (await app.request(`/v1/token?mint=${FRESH}`)).json();
    expect(r.verdict).toBe("risky");
    expect(r.attribution.text).toBe("Data provided by CoinGecko");
    expect((await app.request("/v1/token")).status).toBe(400);
  });
});

describe("countedLiquidity", () => {
  const pool = (reserve: number, volume: number) => ({
    attributes: { name: "X / USDC", pool_created_at: null, reserve_in_usd: String(reserve), base_token_price_usd: null, volume_usd: { h24: String(volume) } },
  });

  it("leaves out spam pools that claim billions on a few hundred dollars of trades", () => {
    // From USDC's busiest pools: a real SOL/USDC pool and two made-up ones.
    expect(countedLiquidity([pool(14_340_000, 58_840_000), pool(9_980_830_000, 260_000), pool(5_944_610_000, 370_000)])).toBe(14_340_000);
  });

  it("keeps small or busy pools, and falls back to the smallest when all look inflated", () => {
    expect(countedLiquidity([pool(40_000, 0), pool(900_000, 1_000)])).toBe(940_000);
    expect(countedLiquidity([pool(5_000_000_000, 10), pool(3_000_000, 10)])).toBe(3_000_000);
  });
});
