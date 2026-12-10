import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { CoinGecko } from "../src/coingecko.js";
import { checkToken } from "../src/token.js";
import { fixture, mockFetch, type Route } from "./mock.js";

/** Recorded from CoinGecko's onchain data (GeckoTerminal) on 2026-12-10 at about 16:45 UTC. */
const AT = Date.parse("2026-12-10T16:46:00Z");
const BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const FRESH = "4tiefphNHJ5yX42SL8sbXVtMK9y2VZ5F48QN7j6rpump"; // "Get Rich Once" on pump.fun, minutes old
const METEORA = "Db4NsjsNbe7aHhmZaQdH2i3fMUSAoNhc4dtDbeP4DQbN";
const WALLET = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";

const routes: Route[] = [
  ...[["bonk", BONK], ["fresh", FRESH], ["meteora", METEORA]].flatMap(([n, m]) => [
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
    expect(r.headline).toMatch(/^Risky: \$GRO is \d+ minutes old, [\d,.]+ USD in its pools\.$/);
    expect(r.signals[0]!.level).toBe("danger");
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

  it("says when an address isn't a token", async () => {
    expect((await checkToken(cg(), WALLET, "usd", AT)).verdict).toBe("not_a_token");
    expect((await checkToken(cg(), "hello", "usd", AT)).verdict).toBe("not_a_token");
  });

  it("is served at /v1/token with attribution", async () => {
    const f = mockFetch(routes);
    const app = createApp({ cg: new CoinGecko({ allowPublicFallback: true, fetch: f }), fetch: f, rpcMainnet: "x", rpcDevnet: "x", sessionSecret: "s", siwsDomains: [], now: () => AT });
    const r = await (await app.request(`/v1/token?mint=${FRESH}`)).json();
    expect(r.verdict).toBe("risky");
    expect(r.attribution.text).toBe("Data by CoinGecko");
    expect((await app.request("/v1/token")).status).toBe(400);
  });
});
