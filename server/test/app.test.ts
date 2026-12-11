import { describe, expect, it } from "vitest";
import { createApp, depsFromConfig } from "../src/app.js";
import { issueSession } from "../src/auth.js";
import { CoinGecko } from "../src/coingecko.js";
import { BONK, coingeckoRoutes, mockFetch, RECORDED_AT, status, type Route } from "./mock.js";

function app(routes: Route[] = coingeckoRoutes, extra: { rateLimit?: number; apiKey?: string } = {}) {
  const rdap: Route = [/rdap\.org/, () => ({ events: [{ eventAction: "registration", eventDate: "2026-12-01T00:00:00Z" }] })];
  const iana: Route = [/data\.iana\.org/, () => ({ services: [] })];
  const f = mockFetch([iana, rdap, ...routes]);
  const cg = new CoinGecko({ apiKey: extra.apiKey, allowPublicFallback: true, fetch: f });
  return {
    f,
    app: createApp({
      cg,
      fetch: f,
      rpcMainnet: "https://api.mainnet-beta.solana.com",
      rpcDevnet: "https://api.devnet.solana.com",
      sessionSecret: "test-secret",
      siwsDomains: ["reved.pages.dev"],
      now: () => RECORDED_AT,
      rateLimit: extra.rateLimit,
    }),
  };
}

describe("API", () => {
  it("reports health and data mode", async () => {
    const res = await app().app.request("/health");
    expect(await res.json()).toEqual({ ok: true, coingecko: "public" });
  });

  it("serves Digital Asset Links for the release APK", async () => {
    const [link] = await (await app().app.request("/.well-known/assetlinks.json")).json();
    expect(link.target.package_name).toBe("app.reved");
    expect(link.target.sha256_cert_fingerprints[0]).toMatch(/^([0-9A-F]{2}:){31}[0-9A-F]{2}$/);
  });

  it("checks a platform and credits CoinGecko", async () => {
    const res = await app().app.request("/v1/platform?url=binance-support.net");
    const body = await res.json();
    expect(res.status).toBe(200);
    expect(body.verdict).toBe("impersonation");
    expect(body.domainAgeDays).toBe(9);
    expect(body.attribution.text).toBe("Data provided by CoinGecko");
  });

  it("loads the exchange list once", async () => {
    const { app: a, f } = app();
    await a.request("/v1/platform?url=kraken.com");
    await a.request("/v1/platform?url=okx.com");
    expect(f.calls.filter((u) => u.includes("/exchanges?")).length).toBe(4);
  });

  it("checks screenshot claims and returns the worst verdict", async () => {
    const res = await app().app.request("/v1/claims", {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ claims: [{ asset: "SOL", price: 60, date: "2026-12-09" }, { asset: "SOL", price: 312 }] }),
    });
    const body = await res.json();
    expect(body.verdict).toBe("fake_price");
    expect(body.results).toHaveLength(2);
  });

  it.each([
    ["/v1/platform", 400],
    ["/v1/token", 400],
    ["/v1/wallet/value?owner=nope", 401],
    ["/nothing", 404],
  ])("answers %s with %i", async (path, code) => {
    expect((await app().app.request(path)).status).toBe(code);
  });

  it("turns CoinGecko rate limits into a retryable 503 without leaking details", async () => {
    const res = await app([[/\/exchanges\?/, status(429)], ...coingeckoRoutes]).app.request("/v1/platform?url=kraken.com");
    expect(res.status).toBe(503);
    expect(JSON.stringify(await res.json())).not.toMatch(/key|pro-api/i);
  });

  it("sends the key only to CoinGecko, as a header", async () => {
    const seen: RequestInit[] = [];
    const { app: a } = app(
      [[/pro-api\.coingecko\.com\/api\/v3\/exchanges\?/, (_u, init) => (seen.push(init!), [])], ...coingeckoRoutes],
      { apiKey: "test-key" },
    );
    await a.request("/v1/platform?url=kraken.com");
    expect((seen[0].headers as Record<string, string>)["x-cg-pro-api-key"]).toBe("test-key");
  });

  it("rate-limits each client", async () => {
    const { app: a } = app(coingeckoRoutes, { rateLimit: 2 });
    const hit = () => a.request("/v1/platform?url=kraken.com", { headers: { "cf-connecting-ip": "1.2.3.4" } });
    expect((await hit()).status).toBe(200);
    expect((await hit()).status).toBe(200);
    expect((await hit()).status).toBe(429);
  });

  it("keeps a shared limit on token, profit and site checks per network", async () => {
    const { app: a } = app(coingeckoRoutes, { rateLimit: 1000 });
    const hit = (ip: string) => a.request("/v1/token", { headers: { "cf-connecting-ip": ip } });
    for (let i = 0; i < 60; i++) expect((await hit("5.6.7.8")).status).toBe(400);
    expect((await hit("5.6.7.8")).status).toBe(429);
    expect((await hit("5.6.7.9")).status).toBe(400);
    // Site checks draw on the same allowance: each one can reach a registry's RDAP server.
    expect((await a.request("/v1/platform", { headers: { "cf-connecting-ip": "5.6.7.8" } })).status).toBe(429);
  });

  it("counts a signed-in phone's checks by its wallet, so phones on one network don't share them", async () => {
    const { app: a } = app(coingeckoRoutes, { rateLimit: 1000 });
    const ip = "9.9.9.9";
    const one = (await issueSession("One11111111111111111111111111111111111111111", "test-secret")).token;
    const two = (await issueSession("Two11111111111111111111111111111111111111111", "test-secret")).token;
    const hit = (token?: string) =>
      a.request("/v1/token", { headers: { "cf-connecting-ip": ip, ...(token ? { authorization: `Bearer ${token}` } : {}) } });
    for (let i = 0; i < 60; i++) expect((await hit(one)).status).toBe(400);
    expect((await hit(one)).status).toBe(429);
    // Another wallet on the same network still has its own checks, and so does a phone not signed in.
    expect((await hit(two)).status).toBe(400);
    expect((await hit()).status).toBe(400);
    // A forged session counts as not signed in.
    expect((await hit(one.replace(/.$/, (ch) => (ch === "A" ? "B" : "A")))).status).toBe(400);
  });
});

describe("wallet value", () => {
  const OWNER = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM";
  const valueRoutes: Route[] = [
    [/\/onchain\/wallets\//, () => ({ data: { attributes: { balances: [
      { network: "solana", address: "So11111111111111111111111111111111111111112", token_type: "native", symbol: "SOL", decimals: 9, balance_raw: "2500000000", balance: "2.5", price_usd: "100", value_usd: "250" },
    ] } } })],
    ...coingeckoRoutes,
  ];
  const get = async (token?: string, owner = OWNER) =>
    app(valueRoutes, { apiKey: "k" }).app.request(`/v1/wallet/value?owner=${owner}`, token ? { headers: { authorization: `Bearer ${token}` } } : {});

  it("needs the sign-in session", async () => {
    expect((await get()).status).toBe(401);
    expect((await get("forged.123.abc")).status).toBe(401);
  });

  it("only values the wallet that signed in", async () => {
    const { token } = await issueSession("Other1111111111111111111111111111111111111", "test-secret");
    expect((await get(token)).status).toBe(403);
  });

  it("values the signed-in wallet", async () => {
    const { token } = await issueSession(OWNER, "test-secret");
    const res = await get(token);
    expect(res.status).toBe(200);
    expect((await res.json()).totalUsd).toBe(250);
  });
});

describe("identity for wallets", () => {
  it("serves the app icon and a small home page", async () => {
    const { app: a } = app();
    const icon = await a.request("/favicon.png");
    expect(icon.headers.get("content-type")).toBe("image/png");
    const bytes = new Uint8Array(await icon.arrayBuffer());
    expect([...bytes.slice(1, 4)].map((b) => String.fromCharCode(b)).join("")).toBe("PNG");
    expect(await (await a.request("/")).text()).toMatch(/CoinGecko/);
  });
});

describe("health", () => {
  it("names the live deploy when Cloudflare provides it", async () => {
    const deps = depsFromConfig({
      SESSION_SECRET: "s".repeat(32),
      ALLOW_PUBLIC_FALLBACK: "true",
      CF_VERSION_METADATA: { id: "abc", timestamp: "2026-12-10T10:00:00Z" },
    });
    const res = await createApp(deps).request("/health");
    expect(await res.json()).toMatchObject({ ok: true, version: { id: "abc", deployedAt: "2026-12-10T10:00:00Z" } });
  });
});

describe("safety alerts", () => {
  it("lists breaches newest first, each with steps and sources", async () => {
    const body = await (await app().app.request("/v1/alerts")).json();
    expect(body.alerts.length).toBeGreaterThan(3);
    expect(body.updated).toBe(body.alerts[0].date);
    const dates = body.alerts.map((a: { date: string }) => a.date);
    expect([...dates].sort().reverse()).toEqual(dates);
    for (const a of body.alerts) {
      expect(a.steps.length).toBeGreaterThan(0);
      expect(a.sources.length).toBeGreaterThan(0);
      for (const s of a.sources) expect(s.url).toMatch(/^https:\/\//);
    }
    expect(body.basics.length).toBeGreaterThan(3);
  });
});
