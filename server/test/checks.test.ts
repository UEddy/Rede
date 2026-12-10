import { describe, expect, it } from "vitest";
import { checkClaim } from "../src/claims.js";
import { CoinGecko } from "../src/coingecko.js";
import { imitates, parseSite } from "../src/domain.js";
import { buildRegistry, checkPlatform, type CgExchange } from "../src/platform.js";
import { checkToken } from "../src/token.js";
import { walletValue } from "../src/wallet.js";
import { BONK, coingeckoRoutes, fixture, mockFetch, RECORDED_AT, RISKY, type Route } from "./mock.js";

const exchanges: CgExchange[] = [1, 2, 3, 4].flatMap((p) => fixture(`exchanges_p${p}.json`));
const registry = buildRegistry(exchanges);
const noAge = async () => null;

function cg(routes: Route[] = coingeckoRoutes) {
  const f = mockFetch(routes);
  return { cg: new CoinGecko({ allowPublicFallback: true, fetch: f }), f };
}

describe("parseSite", () => {
  it("reads addresses in every form people paste them", () => {
    expect(parseSite("binance.com")?.domain).toBe("binance.com");
    expect(parseSite("https://www.binance.com/en/login")?.domain).toBe("binance.com");
    expect(parseSite("go to https://coinbase.secure-verify.io/login now")?.subdomain).toBe("coinbase");
    expect(parseSite("bіnance.com")?.punycode).toBe(true); // Cyrillic і
    expect(parseSite("not a site")).toBeNull();
    expect(parseSite("localhost")).toBeNull();
  });
});

describe("imitates", () => {
  it("catches typos, look-alike letters and brand-plus-bait names", () => {
    expect(imitates("c0inbase", "coinbase")?.reason).toBe("homoglyph");
    expect(imitates("xn--bnance-pvf", "binance")?.reason).toBe("homoglyph");
    expect(imitates("krakken", "kraken")?.reason).toBe("typo");
    expect(imitates("binance-support", "binance")?.reason).toBe("brand-plus-words");
    expect(imitates("coinbase", "coinbase")).toBeNull();
    expect(imitates("finance", "binance")).not.toBeNull(); // one letter off a big brand is still suspicious
    expect(imitates("weather", "binance")).toBeNull();
  });
});

describe("checkPlatform (F5)", () => {
  it("knows every exchange CoinGecko tracks", () => {
    expect(registry.count).toBe(898);
    expect(registry.byDomain.get("coinbase.com")?.id).toBe("gdax");
  });

  it("confirms the real exchange", async () => {
    const r = await checkPlatform("https://www.coinbase.com/signin", registry, noAge);
    expect(r.verdict).toBe("known_exchange");
    expect(r.exchange?.name).toBe("Coinbase Exchange");
    expect(r.reasons.join(" ")).toMatch(/never call or message you first/);
  });

  it.each([
    ["c0inbase.com", "homoglyph"],
    ["xn--bnance-pvf.com", "homoglyph"],
    ["krakken.com", "typo"],
    ["binance-support.net", "brand-plus-words"],
    ["kraken.app", "other-domain"],
    ["https://coinbase.secure-verify.io/login", "brand-in-subdomain"],
  ])("flags %s as an imitation (%s)", async (url, reason) => {
    const r = await checkPlatform(url, registry, async () => 12);
    expect(r.verdict).toBe("impersonation");
    expect(r.imitates?.reason).toBe(reason);
    expect(r.reasons.join(" ")).toMatch(/registered 12 days ago/);
  });

  it("says when a site is not a tracked exchange", async () => {
    const r = await checkPlatform("https://quantumprofit-ai.io/dashboard", registry, async () => 40);
    expect(r.verdict).toBe("not_tracked");
    expect(r.headline).toBe("Not a known exchange.");
  });

  it("rejects text without an address", async () => {
    expect((await checkPlatform("hello", registry, noAge)).verdict).toBe("invalid");
  });
});

describe("checkClaim (F6)", () => {
  it("catches a price SOL never traded at", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", price: 312.4, date: "2026-12-02" }, RECORDED_AT);
    expect(r.verdict).toBe("fake_price");
    expect(r.coin?.id).toBe("solana");
    expect(r.real!.high).toBeLessThan(100);
  });

  it("accepts a price that matches the chart", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "solana", price: 60, date: "2026-12-09" }, RECORDED_AT);
    expect(r.verdict).toBe("consistent");
  });

  it("catches an inflated gain", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", gainPct: 38, since: "2026-11-15" }, RECORDED_AT);
    expect(r.verdict).toBe("inflated_gain");
    expect(r.real!.changePct!).toBeLessThan(0);
  });

  it("flags coins CoinGecko doesn't list", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "QTMX", price: 4.2 }, RECORDED_AT);
    expect(r.verdict).toBe("unknown_asset");
  });
});

describe("checkToken (F7)", () => {
  it("recognises a listed token by address", async () => {
    const { cg: c } = cg();
    const r = await checkToken(c, BONK, RECORDED_AT);
    expect(r.verdict).toBe("listed");
    expect(r.token?.coingeckoId).toBe("bonk");
    expect(r.token?.liquidityUsd).toBeGreaterThan(100_000);
    expect(r.signals.map((s) => s.id)).toContain("authorities_ok");
  });

  it("finds the real mint from a name", async () => {
    const { cg: c } = cg();
    const r = await checkToken(c, "$BONK", RECORDED_AT);
    expect(r.token?.address).toBe(BONK);
    expect(r.matches?.[0].id).toBe("bonk");
  });

  it("rates a fresh, illiquid, unlisted token as high risk", async () => {
    const { cg: c } = cg();
    const r = await checkToken(c, RISKY, RECORDED_AT);
    expect(r.verdict).toBe("high_risk");
    const ids = r.signals.map((s) => s.id);
    expect(ids).toEqual(expect.arrayContaining(["low_liquidity", "new_token", "unlisted", "low_score"]));
  });

  it("catches a token pretending to be BONK", async () => {
    const info = fixture("gt_risky_info.json");
    info.data.attributes.symbol = "BONK";
    info.data.attributes.name = "Bonk";
    const { cg: c } = cg([[new RegExp(`/tokens/${RISKY}/info`), () => info], ...coingeckoRoutes]);
    const r = await checkToken(c, RISKY, RECORDED_AT);
    expect(r.verdict).toBe("impostor");
    expect(r.real?.address).toBe(BONK);
  });

  it("explains an unknown name", async () => {
    const { cg: c } = cg();
    expect((await checkToken(c, "QTMX", RECORDED_AT)).verdict).toBe("not_found");
  });
});

describe("walletValue (F4)", () => {
  const owner = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
  const rpc: Route = [
    /api\.mainnet-beta\.solana\.com/,
    (_u, init) => {
      const { method, params } = JSON.parse(String(init!.body));
      if (method === "getBalance") return { jsonrpc: "2.0", id: 1, result: { value: 2_500_000_000 } };
      const legacy = params[1].programId.startsWith("Tokenkeg");
      const accounts = legacy
        ? [{ account: { data: { parsed: { info: { mint: BONK, tokenAmount: { uiAmount: 10_000_000 } } } } } }]
        : [];
      return { jsonrpc: "2.0", id: 1, result: { value: accounts } };
    },
  ];

  it("prices SOL and tokens through CoinGecko", async () => {
    const { cg: c, f } = cg([rpc, ...coingeckoRoutes]);
    const v = await walletValue(c, f, "https://api.mainnet-beta.solana.com", owner, "usd");
    expect(v.sol).toBe(2.5);
    // 2.5 SOL × $60.80 + 10M BONK × $0.0000019
    expect(v.totalUsd).toBeCloseTo(2.5 * 60.8049 + 10_000_000 * 0.000001904, 1);
    expect(v.holdings[0].mint).toBe("So11111111111111111111111111111111111111112");
  });

  it("converts to the user's currency", async () => {
    const { cg: c, f } = cg([rpc, ...coingeckoRoutes]);
    const v = await walletValue(c, f, "https://api.mainnet-beta.solana.com", owner, "NGN");
    expect(v.currency).toBe("ngn");
    expect(v.total / v.totalUsd).toBeCloseTo(81403 / 59.62, 0);
  });

  it("uses CoinGecko's wallet balances with a Pro key, without any RPC call", async () => {
    const f = mockFetch([[/pro-api\.coingecko\.com\/api\/v3\/onchain\/wallets\/.+\/balances\?networks=solana/, () => fixture("cg_wallet_balances.json")]]);
    const c = new CoinGecko({ apiKey: "k", fetch: f });
    const v = await walletValue(c, f, "https://rpc.invalid", owner, "usd");
    expect(v.sol).toBeCloseTo(72.043, 3);
    expect(v.totalUsd).toBeCloseTo(4299.55 + 19, 2);
    expect(v.unpriced).toBe(1);
    expect(f.calls.some((u) => u.includes("rpc.invalid"))).toBe(false);
  });

  it("rejects a bad address", async () => {
    const { cg: c, f } = cg();
    await expect(walletValue(c, f, "x", "not-an-address")).rejects.toThrow(RangeError);
  });
});
