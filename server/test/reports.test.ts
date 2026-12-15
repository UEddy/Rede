import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { issueSession } from "../src/auth.js";
import { memoryLedger } from "../src/ledger.js";
import { CoinGecko } from "../src/coingecko.js";
import { coingeckoRoutes, mockFetch, status, type Route } from "./mock.js";

const HOLDER = "Holder11111111111111111111111111111111111111";
const GENESIS_OWNER = "Genesis1111111111111111111111111111111111111";
const NOBODY = "Nobody11111111111111111111111111111111111111";
const SCAM_WALLET = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
/** An ordinary wallet, used for over a year. */
const BUSY_WALLET = "Busy111111111111111111111111111111111111111";
const PROGRAM = "Prog111111111111111111111111111111111111111";
const DAY = 86_400_000;

const routes: Route[] = [
  ...coingeckoRoutes,
  [/rdap/, status(404)],
  [/\/tokens\/\w+\/(info|pools)/, () => new Response(JSON.stringify({ errors: [{ status: "404" }] }), { status: 404 })],
  // A wallet Solana has never seen, and no CoinGecko wallet data.
  [/rpc\.test/, (_u, init) => {
    const body = JSON.parse(String(init!.body));
    if (Array.isArray(body)) return body.map((b: { id: number }) => ({ jsonrpc: "2.0", id: b.id, result: null }));
    const [address] = body.params as [string];
    if (body.method === "getAccountInfo") {
      return { jsonrpc: "2.0", id: 1, result: { value: address === PROGRAM ? { executable: true, owner: "BPFLoaderUpgradeab1e11111111111111111111111", data: ["", "base64"] } : null } };
    }
    const sigs = address === BUSY_WALLET
      ? Array.from({ length: 5 }, (_, i) => ({ signature: `s${i}`, blockTime: Math.floor((Date.now() - (400 - i) * DAY) / 1000) }))
      : [];
    return { jsonrpc: "2.0", id: 1, result: sigs };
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
    expect(await first.json()).toMatchObject({ target: "binance-support.net", kind: "site", reports: 1, reportsSkr: 1, reportsGenesis: 0, by: "skr" });
    expect(await (await report(GENESIS_OWNER, "binance-support.net")).json()).toMatchObject({ reports: 2, reportsGenesis: 1, reportsSkr: 1, by: "genesis" });
    // The same holder twice still counts once.
    expect((await (await report(HOLDER, "binance-support.net")).json()).reports).toBe(2);

    const r = await (await app.request("/v1/platform?url=binance-support.net")).json();
    expect(r.verdict).toBe("impersonation");
    expect(r.reports).toBe(2);
    expect(r.reportable).toBe(true);
    // Genesis Token owners and SKR wallets are counted apart: one person can hold several SKR wallets.
    expect(r.reasons.at(-1)).toBe("Reported as a scam by 1 Seeker owner with a Genesis Token and 1 wallet holding 1,000 SKR. Reports are what people saw, not proof, and one person can hold several SKR wallets.");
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

  it("won't take reports against a site that only shares a brand's name, a busy wallet or a program", async () => {
    const { app, report } = setup();
    // binance.co.jp may be Binance's own Japanese site: Rede says to be careful, and nobody can pile reports on it.
    const jp = await (await app.request("/v1/platform?url=binance.co.jp")).json();
    expect(jp.verdict).toBe("lookalike");
    expect(jp.reportable).toBe(false);
    expect((await report(GENESIS_OWNER, "binance.co.jp")).status).toBe(400);
    expect((await report(GENESIS_OWNER, BUSY_WALLET)).status).toBe(400);
    expect((await report(GENESIS_OWNER, PROGRAM)).status).toBe(400);
    expect((await (await app.request(`/v1/token?mint=${BUSY_WALLET}`)).json()).reportable).toBe(false);
  });

  it("counts reports on a wallet address and adds them to its check", async () => {
    const { app, report } = setup();
    expect((await (await report(HOLDER, SCAM_WALLET)).json())).toMatchObject({ kind: "address", reports: 1 });
    const r = await (await app.request(`/v1/token?mint=${SCAM_WALLET}`)).json();
    expect(r.kind).toBe("wallet");
    expect(r.reports).toBe(1);
    // A report is an amber line, never the verdict.
    expect(r.signals.at(-1)).toEqual({ level: "caution", text: "Reported as a scam by 1 wallet holding 1,000 SKR. Reports are what people saw, not proof, and one person can hold several SKR wallets." });
  });
});

describe("report lists", () => {
  it("lets each report lapse on its own, so new reports don't keep old ones alive", async () => {
    let t = 0;
    const ledger = memoryLedger(() => t);
    await ledger.add("reports:x", "first", 90 * DAY);
    t = 60 * DAY;
    await ledger.add("reports:x", "second", 90 * DAY);
    expect(await ledger.members("reports:x")).toEqual(["first", "second"]);
    t = 91 * DAY;
    expect(await ledger.members("reports:x")).toEqual(["second"]);
    t = 151 * DAY;
    expect(await ledger.members("reports:x")).toEqual([]);
  });
});
