import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { CoinGecko } from "../src/coingecko.js";
import { checkWalletAddress, movedOnCount } from "../src/walletcheck.js";
import { fixture, mockFetch, status, type Route } from "./mock.js";

const RPC = "https://rpc.test";
const NOW = Date.parse("2026-12-14T20:00:00Z");
const DAY = 86_400_000;
/** A busy Solana trader; its transfers and profit were recorded from CoinGecko on 2026-12-14. */
const TRADER = "ARu4n5mFdZogZAravu7CcizaojWnS6oqka37gdLT5SZn";
const NEW_WALLET = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
const USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";

/** Solana answers with `count` transactions, the oldest `ageDays` ago. */
const sigs = (count: number, ageDays: number): Route => [
  new RegExp(RPC.replace(/\./g, "\\.")),
  () => ({
    jsonrpc: "2.0",
    id: 1,
    result: Array.from({ length: count }, (_, i) => ({ blockTime: Math.floor((NOW - (ageDays * DAY * (i + 1)) / count) / 1000) })),
  }),
];

const transfer = (direction: "in" | "out", from: string, amount: number, minutesAgo: number) => ({
  attributes: {
    direction,
    token_address: USDC,
    amount: String(amount),
    block_timestamp: new Date(NOW - minutesAgo * 60_000).toISOString(),
    from_address: from,
    to_address: direction === "in" ? NEW_WALLET : "Dest1111111111111111111111111111111111111111",
  },
});

const noTrading = { data: { attributes: { total_realized_pnl_usd: "0", total_unrealized_pnl_usd: "0", total_tokens: 0, token_stats: [] } } };

function setup(routes: Route[]) {
  const f = mockFetch(routes);
  return { cg: new CoinGecko({ allowPublicFallback: true, fetch: f }), f };
}

describe("checkWalletAddress", () => {
  it("says when a wallet has never been used", async () => {
    const { cg, f } = setup([
      [/rpc\.test/, () => ({ jsonrpc: "2.0", id: 1, result: [] })],
      [/\/wallets\/\w+\/transfers/, () => ({ data: [] })],
      [/\/wallets\/\w+\/pnl/, () => noTrading],
    ]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_caution");
    expect(r.headline).toBe("This wallet has never been used.");
    expect(r.signals.at(-1)!.text).toMatch(/^A real exchange or app shows its deposit address inside the app\./);
  });

  it("calls a new wallet that many strangers pay risky", async () => {
    const payers = Array.from({ length: 8 }, (_, i) => transfer("in", `Payer${i}`, 50 + i, 60 * 24 * (i + 1)));
    const { cg, f } = setup([
      sigs(12, 10),
      [/\/wallets\/\w+\/transfers/, () => ({ data: payers })],
      [/\/wallets\/\w+\/pnl/, () => noTrading],
    ]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_risky");
    expect(r.headline).toBe("Risky: This wallet is 10 days old and 8 different wallets have sent it money.");
    expect(r.signals[0]).toEqual({ level: "danger", text: "A new wallet that many strangers pay is what a scam's collection wallet looks like." });
    expect(r.signals.map((s) => s.text)).toContain("CoinGecko shows no real trading from it, whatever profits it's said to make.");
  });

  it("flags a wallet that moves what it gets straight on", async () => {
    // Each payment leaves again within 10 minutes; one is kept.
    const data = [0, 1, 2, 3].flatMap((i) => [transfer("in", `Payer${i % 2}`, 100, 600 * (i + 1)), transfer("out", NEW_WALLET, 99, 600 * (i + 1) - 10)]);
    data.push(transfer("in", "Payer9", 40, 5000));
    const { cg, f } = setup([sigs(400, 300), [/\/wallets\/\w+\/transfers/, () => ({ data })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_caution");
    expect(r.headline).toBe("This wallet passes the money it gets straight on.");
    expect(r.signals.map((s) => s.text)).toContain(
      "It moves money straight on: 4 of the 5 token payments it got in the last 30 days left again within an hour.",
    );
  });

  it("shows a real trader's all-time profit from CoinGecko", async () => {
    const { cg, f } = setup([
      sigs(1000, 2),
      [/\/wallets\/\w+\/transfers/, () => fixture("wallet_transfers.json")],
      [/\/wallets\/\w+\/pnl/, () => fixture("wallet_pnl.json")],
    ]);
    const r = await checkWalletAddress(cg, f, RPC, TRADER, NOW);
    expect(r.verdict).toBe("wallet");
    expect(r.ageDays).toBeNull();
    expect(r.headline).toBe("A wallet, not a token. CoinGecko puts its all-time trading at +$397,308.");
    // It traded 474 tokens and one page holds 100, so no percentage is made up from part of them.
    expect(r.pnl!.allTokens).toBe(false);
    expect(r.signals.find((s) => s.text.startsWith("CoinGecko puts"))!.text).toMatch(/^CoinGecko puts its all-time trading at \+\$397,308 \(on more than \$[\d.,M]+ bought\)\.$/);
    expect(f.calls.some((u) => u.includes(`/networks/solana/wallets/${TRADER}/transfers?`))).toBe(true);
    expect(f.calls.some((u) => u.includes(`/wallets/${TRADER}/pnl?`) && u.includes("networks=solana"))).toBe(true);
  });

  it("still answers from Solana when CoinGecko's wallet data is out", async () => {
    const { cg, f } = setup([sigs(3, 2), [/\/wallets\//, status(500)]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_caution");
    expect(r.headline).toBe("This wallet is only 2 days old.");
    expect(r.pnl).toBeNull();
  });

  it("counts a payment as moved on only for the same token, nearly all of it, within the hour", () => {
    const late = [transfer("in", "A", 100, 120), transfer("out", NEW_WALLET, 100, 30)];
    const part = [transfer("in", "A", 100, 20), transfer("out", NEW_WALLET, 50, 10)];
    const other = [transfer("in", "A", 100, 20), { attributes: { ...transfer("out", NEW_WALLET, 100, 10).attributes, token_address: "Other" } }];
    expect(movedOnCount(late as any).movedOn).toBe(0);
    expect(movedOnCount(part as any).movedOn).toBe(0);
    expect(movedOnCount(other as any).movedOn).toBe(0);
  });
});

describe("wallet addresses through the API", () => {
  const routes: Route[] = [
    sigs(12, 10),
    [/\/wallets\/\w+\/transfers/, () => ({ data: Array.from({ length: 6 }, (_, i) => transfer("in", `Payer${i}`, 20, 100 * (i + 1))) })],
    [/\/wallets\/\w+\/pnl/, () => noTrading],
    [/\/tokens\/\w+\/(info|pools)/, () => new Response(JSON.stringify({ errors: [{ status: "404" }] }), { status: 404 })],
  ];
  const app = (r: Route[]) => {
    const f = mockFetch(r);
    return createApp({ cg: new CoinGecko({ allowPublicFallback: true, fetch: f }), fetch: f, rpcMainnet: RPC, rpcDevnet: "x", sessionSecret: "s", siwsDomains: [], now: () => NOW });
  };

  it("checks a pasted address that isn't a token as a wallet at /v1/token", async () => {
    const r = await (await app(routes).request(`/v1/token?mint=${NEW_WALLET}`)).json();
    expect(r.kind).toBe("wallet");
    expect(r.verdict).toBe("wallet_risky");
    expect(r.attribution.text).toBe("Data provided by CoinGecko");
  });

  it("falls back to 'not a token' when Solana doesn't answer", async () => {
    const r = await (await app([[/rpc\.test/, status(503)], ...routes.slice(1)]).request(`/v1/token?mint=${NEW_WALLET}`)).json();
    expect(r.verdict).toBe("not_a_token");
  });

  it("serves /v1/address and refuses what isn't an address", async () => {
    const a = app(routes);
    expect((await (await a.request(`/v1/address?address=${NEW_WALLET}`)).json()).verdict).toBe("wallet_risky");
    expect((await a.request("/v1/address?address=hello")).status).toBe(400);
  });
});
