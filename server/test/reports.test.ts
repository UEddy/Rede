import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { issueSession } from "../src/auth.js";
import { CoinGecko } from "../src/coingecko.js";
import { coingeckoRoutes, mockFetch, status, type Route } from "./mock.js";

const HOLDER = "Holder11111111111111111111111111111111111111";
const GENESIS_OWNER = "Genesis1111111111111111111111111111111111111";
const NOBODY = "Nobody11111111111111111111111111111111111111";
const SCAM_WALLET = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";

const routes: Route[] = [
  ...coingeckoRoutes,
  [/rdap/, status(404)],
  [/\/tokens\/\w+\/(info|pools)/, () => new Response(JSON.stringify({ errors: [{ status: "404" }] }), { status: 404 })],
  // A wallet Solana has never seen, and no CoinGecko wallet data.
  [/rpc\.test/, (_u, init) => {
    const { method } = JSON.parse(String(init!.body));
    return { jsonrpc: "2.0", id: 1, result: method === "getAccountInfo" ? { value: null } : [] };
  }],
  [/\/wallets\//, () => ({ data: [] })],
];

function setup() {
  const f = mockFetch(routes);
  const app = createApp({
    cg: new CoinGecko({ allowPublicFallback: true, fetch: f }),
    fetch: f,
    rpcMainnet: "https://rpc.test",
    rpcDevnet: "x",
    sessionSecret: "test-secret",
    siwsDomains: [],
    genesisOf: async (owner) => (owner === GENESIS_OWNER ? ({ mint: "SgtMint", number: 7 } as any) : null),
    skrOf: async (owner) => (owner === HOLDER ? 2_500 : 10),
  });
  const report = async (who: string, target: string) =>
    app.request("/v1/report", {
      method: "POST",
      headers: { authorization: `Bearer ${(await issueSession(who, "test-secret")).token}`, "content-type": "application/json" },
      body: JSON.stringify({ target }),
    });
  return { app, report };
}

describe("Seeker owners' reports", () => {
  it("lets a Genesis Token or 1,000 SKR report a site, and shows the count in other people's checks", async () => {
    const { app, report } = setup();
    expect((await (await app.request("/v1/platform?url=binance-support.net")).json()).reports).toBe(0);

    const first = await report(HOLDER, "https://binance-support.net/verify");
    expect(first.status).toBe(200);
    expect(await first.json()).toMatchObject({ target: "binance-support.net", kind: "site", reports: 1, by: "skr" });
    expect((await (await report(GENESIS_OWNER, "binance-support.net")).json()).reports).toBe(2);
    // The same holder twice still counts once.
    expect((await (await report(HOLDER, "binance-support.net")).json()).reports).toBe(2);

    const r = await (await app.request("/v1/platform?url=binance-support.net")).json();
    expect(r.verdict).toBe("impersonation");
    expect(r.reports).toBe(2);
    expect(r.reasons.at(-1)).toBe("Reported as a scam by 2 Seeker owners (a Seeker Genesis Token or 1,000 SKR each). Reports are what people saw, not proof.");
  });

  it("turns away wallets without a Genesis Token or 1,000 SKR, and anyone not signed in", async () => {
    const { app, report } = setup();
    const r = await report(NOBODY, "binance-support.net");
    expect(r.status).toBe(403);
    expect((await r.json()).error).toBe("Reports come from Seeker owners: a wallet with a Seeker Genesis Token or 1,000 SKR.");
    expect((await app.request("/v1/report", { method: "POST", body: JSON.stringify({ target: "binance-support.net" }) })).status).toBe(401);
  });

  it("won't take reports against real exchanges, so nobody can smear one", async () => {
    const { app, report } = setup();
    expect((await report(HOLDER, "binance.com")).status).toBe(400);
    expect((await (await app.request("/v1/platform?url=binance.com")).json()).reasons.join(" ")).not.toMatch(/Reported/);
  });

  it("counts reports on a wallet address and adds them to its check", async () => {
    const { app, report } = setup();
    expect((await (await report(HOLDER, SCAM_WALLET)).json())).toMatchObject({ kind: "address", reports: 1 });
    const r = await (await app.request(`/v1/token?mint=${SCAM_WALLET}`)).json();
    expect(r.kind).toBe("wallet");
    expect(r.reports).toBe(1);
    expect(r.signals.at(-1)).toEqual({ level: "danger", text: "Reported as a scam by 1 Seeker owner (a Seeker Genesis Token or 1,000 SKR each). Reports are what people saw, not proof." });
  });
});
