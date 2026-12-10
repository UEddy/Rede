import { describe, expect, it } from "vitest";
import { createApp, depsFromConfig } from "../src/app.js";
import { CoinGecko } from "../src/coingecko.js";
import { BONK, coingeckoRoutes, mockFetch, RECORDED_AT, status, type Route } from "./mock.js";

function app(routes: Route[] = coingeckoRoutes, extra: { rateLimit?: number; apiKey?: string } = {}) {
  const rdap: Route = [/rdap\.org/, () => ({ events: [{ eventAction: "registration", eventDate: "2026-12-01T00:00:00Z" }] })];
  const f = mockFetch([rdap, ...routes]);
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

  it("checks a platform and credits CoinGecko", async () => {
    const res = await app().app.request("/v1/platform?url=binance-support.net");
    const body = await res.json();
    expect(res.status).toBe(200);
    expect(body.verdict).toBe("impersonation");
    expect(body.domainAgeDays).toBe(9);
    expect(body.attribution.text).toBe("Data by CoinGecko");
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

  it("checks a token", async () => {
    const body = await (await app().app.request(`/v1/token?q=${BONK}`)).json();
    expect(body.verdict).toBe("listed");
  });

  it.each([
    ["/v1/platform", 400],
    ["/v1/token", 400],
    ["/v1/wallet/value?owner=nope", 400],
    ["/nothing", 404],
  ])("answers %s with %i", async (path, code) => {
    expect((await app().app.request(path)).status).toBe(code);
  });

  it("turns CoinGecko rate limits into a retryable 503 without leaking details", async () => {
    const res = await app([[/\/search\?/, status(429)], ...coingeckoRoutes]).app.request("/v1/token?q=bonk");
    expect(res.status).toBe(503);
    expect(JSON.stringify(await res.json())).not.toMatch(/key|pro-api/i);
  });

  it("sends the key only to CoinGecko, as a header", async () => {
    const seen: RequestInit[] = [];
    const { app: a } = app(
      [[/pro-api\.coingecko\.com\/api\/v3\/search/, (_u, init) => (seen.push(init!), { coins: [] })], ...coingeckoRoutes],
      { apiKey: "test-key" },
    );
    await a.request("/v1/token?q=nothingcoin");
    expect((seen[0].headers as Record<string, string>)["x-cg-pro-api-key"]).toBe("test-key");
  });

  it("rate-limits each client", async () => {
    const { app: a } = app(coingeckoRoutes, { rateLimit: 2 });
    const hit = () => a.request("/v1/token?q=QTMX", { headers: { "cf-connecting-ip": "1.2.3.4" } });
    expect((await hit()).status).toBe(200);
    expect((await hit()).status).toBe(200);
    expect((await hit()).status).toBe(429);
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
