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
const BONK = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";

interface Chain {
  /** How many transactions it has, the oldest `ageDays` ago. */
  count: number;
  ageDays: number;
  /** getAccountInfo's value; a plain wallet when left out. */
  account?: unknown;
  /** Wallets that each sent it 0.5 SOL in its latest transactions. */
  solPayers?: string[];
  /** Answer batches with an error, as some nodes do; "none" refuses single getTransaction calls too. */
  noBatch?: boolean | "none";
}

/** A Solana node for one address, answering the calls the wallet check makes. */
const solana = (c: Chain, address = NEW_WALLET): Route => [
  /rpc\.test/,
  (_url, init) => {
    const body = JSON.parse(String(init!.body));
    const sig = (i: number) => ({ signature: `sig${i}`, blockTime: Math.floor((NOW - (c.ageDays * DAY * (i + 1)) / c.count) / 1000) });
    if (Array.isArray(body)) {
      if (c.noBatch) return new Response("{}", { status: 400 });
      return body.map((call: { id: number; params: [string] }) => {
        const i = Number(call.params[0].slice(3));
        const payer = c.solPayers?.[i];
        return {
          jsonrpc: "2.0", id: call.id,
          result: payer
            ? { blockTime: sig(i).blockTime, meta: { preBalances: [5e9, 0], postBalances: [4.5e9, 5e8] }, transaction: { message: { accountKeys: [payer, address] } } }
            : { blockTime: sig(i).blockTime, meta: { preBalances: [1e9], postBalances: [1e9] }, transaction: { message: { accountKeys: [address] } } },
        };
      });
    }
    if (body.method === "getTransaction") {
      if (c.noBatch === "none") return new Response("{}", { status: 429 });
      const i = Number(body.params[0].slice(3));
      const payer = c.solPayers?.[i];
      return {
        jsonrpc: "2.0", id: 1,
        result: payer
          ? { blockTime: sig(i).blockTime, meta: { preBalances: [5e9, 0], postBalances: [4.5e9, 5e8] }, transaction: { message: { accountKeys: [payer, address] } } }
          : { blockTime: sig(i).blockTime, meta: { preBalances: [1e9], postBalances: [1e9] }, transaction: { message: { accountKeys: [address] } } },
      };
    }
    if (body.method === "getAccountInfo") return { jsonrpc: "2.0", id: 1, result: { value: c.account === undefined ? (c.count ? { executable: false, owner: "11111111111111111111111111111111", data: ["", "base64"] } : null) : c.account } };
    const before = body.params[1]?.before as string | undefined;
    const from = before ? Number(before.slice(3)) + 1 : 0;
    const page = Array.from({ length: Math.max(0, Math.min(1000, c.count - from)) }, (_, k) => sig(from + k));
    return { jsonrpc: "2.0", id: 1, result: page };
  },
];

/** CoinGecko prices USDC at $1 and knows nothing of SPAM. */
const prices: Route = [/\/token_price\//, () => ({ data: { attributes: { token_prices: { [USDC]: "1.0", SPAM: null } } } })];

const transfer = (direction: "in" | "out", from: string, amount: number, minutesAgo: number, token = USDC) => ({
  attributes: {
    direction,
    token_address: token,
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
    const { cg, f } = setup([solana({ count: 0, ageDays: 0 }), [/\/wallets\/\w+\/transfers/, () => ({ data: [] })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_caution");
    expect(r.headline).toBe("This wallet has never been used.");
    expect(r.signals.at(-1)!.text).toMatch(/^A real exchange or app shows its deposit address inside the app\./);
  });

  it("calls a new wallet that many strangers pay risky", async () => {
    const payers = Array.from({ length: 8 }, (_, i) => transfer("in", `Payer${i}`, 50 + i, 60 * 24 * (i + 1)));
    const { cg, f } = setup([solana({ count: 12, ageDays: 10 }), prices, [/\/wallets\/\w+\/transfers/, () => ({ data: payers })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_risky");
    expect(r.headline).toBe("Risky: This wallet is 10 days old and 8 different wallets have sent it money.");
    expect(r.signals[0]).toEqual({ level: "danger", text: "A new wallet that many strangers pay is what a scam's collection wallet looks like." });
    expect(r.signals.map((s) => s.text)).toContain("CoinGecko shows no trading from it, so it isn't a trader's wallet, whatever profits it's said to make.");
  });

  it("counts plain SOL payments, which CoinGecko's transfers leave out", async () => {
    const solPayers = ["SolPayer1", "SolPayer2", "SolPayer3", "SolPayer4", "SolPayer5", "SolPayer6"];
    const { cg, f } = setup([solana({ count: 12, ageDays: 10, solPayers }), [/\/wallets\/\w+\/transfers/, () => ({ data: [] })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.solChecked).toBe(true);
    expect(r.senders).toBe(6);
    expect(r.verdict).toBe("wallet_risky");
  });

  it("asks for transactions one by one when the node takes no batches", async () => {
    const { cg, f } = setup([solana({ count: 12, ageDays: 10, solPayers: ["A1", "A2", "A3", "A4", "A5"], noBatch: true }), [/\/wallets\/\w+\/transfers/, () => ({ data: [] })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.solChecked).toBe(true);
    expect(r.senders).toBe(5);
    expect(r.verdict).toBe("wallet_risky");
  });

  it("doesn't count spam airdrops of worthless tokens as people paying it", async () => {
    const spam = Array.from({ length: 8 }, (_, i) => transfer("in", `Airdropper${i}`, 1_000_000, 60 * (i + 1), "SPAM"));
    const { cg, f } = setup([solana({ count: 30, ageDays: 20 }), prices, [/\/wallets\/\w+\/transfers/, () => ({ data: spam })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.senders).toBe(0);
    expect(r.verdict).toBe("wallet");
  });

  it("flags a young wallet that moves what it gets straight on", async () => {
    // Each payment leaves again within 10 minutes; one is kept.
    const data = [0, 1, 2, 3].flatMap((i) => [transfer("in", `Payer${i % 2}`, 100, 600 * (i + 1)), transfer("out", NEW_WALLET, 99, 600 * (i + 1) - 10)]);
    data.push(transfer("in", "Payer9", 40, 5000));
    const { cg, f } = setup([solana({ count: 400, ageDays: 60 }), prices, [/\/wallets\/\w+\/transfers/, () => ({ data })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_caution");
    expect(r.headline).toBe("This wallet passes the money it gets straight on.");
    expect(r.signals.map((s) => s.text)).toContain(
      "It moves money straight on: 4 of the 5 token payments it got in the last 30 days left again within an hour.",
    );
  });

  it("leaves a long-busy wallet that passes money on alone, as an exchange's hot wallet does", async () => {
    const data = [0, 1, 2, 3].flatMap((i) => [transfer("in", `Payer${i}`, 100, 600 * (i + 1)), transfer("out", NEW_WALLET, 99, 600 * (i + 1) - 10)]);
    const { cg, f } = setup([solana({ count: 5000, ageDays: 2 }), prices, [/\/wallets\/\w+\/transfers/, () => ({ data })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.ageDays).toBeNull();
    expect(r.transactions).toBe(4000);
    expect(r.verdict).toBe("wallet");
    expect(r.signals[0].text).toBe("It has more than 4,000 transactions on Solana, too many to find its first.");
  });

  it("reads back past a padded first page to find a wallet's real age", async () => {
    const payers = Array.from({ length: 6 }, (_, i) => transfer("in", `Payer${i}`, 20, 100 * (i + 1)));
    const { cg, f } = setup([solana({ count: 2500, ageDays: 9 }), prices, [/\/wallets\/\w+\/transfers/, () => ({ data: payers })], [/\/wallets\/\w+\/pnl/, () => noTrading]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(Math.floor(r.ageDays!)).toBe(9);
    expect(r.verdict).toBe("wallet_risky");
  });

  it("shows a real trader's all-time profit from CoinGecko", async () => {
    const { cg, f } = setup([
      solana({ count: 5000, ageDays: 2 }, TRADER),
      [/\/token_price\//, () => ({ data: { attributes: { token_prices: {} } } })],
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

  it("says when an address is a program, not anyone's wallet", async () => {
    const { cg, f } = setup([
      solana({ count: 50, ageDays: 900, account: { executable: true, owner: "BPFLoaderUpgradeab1e11111111111111111111111", data: ["", "base64"] } }),
      prices, [/\/wallets\/\w+\/transfers/, () => ({ data: [] })], [/\/wallets\/\w+\/pnl/, () => noTrading],
    ]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.account).toBe("program");
    expect(r.headline).toBe("This is a Solana program, not a wallet. Money sent to it is likely lost.");
  });

  it("calls a program a program even when Solana won't page through its history", async () => {
    const program: Route = [/rpc\.test/, (_u, init) => {
      const body = JSON.parse(String(init!.body));
      if (body.method === "getAccountInfo") return { jsonrpc: "2.0", id: 1, result: { value: { executable: true, owner: "BPFLoaderUpgradeab1e11111111111111111111111", data: ["", "base64"] } } };
      return new Response("{}", { status: 504 });
    }];
    const { cg, f } = setup([program, prices, [/\/wallets\//, status(500)]]);
    expect((await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW)).account).toBe("program");
    // Well-known programs (the System Program, Jupiter) are answered without asking Solana at all.
    const offline = setup([[/rpc\.test/, status(500)]]);
    for (const p of ["11111111111111111111111111111111", "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4"]) {
      expect((await checkWalletAddress(offline.cg, offline.f, RPC, p, NOW)).account, p).toBe("program");
    }
  });

  it("still answers from Solana when CoinGecko's wallet data is out, and says when SOL wasn't read", async () => {
    const { cg, f } = setup([solana({ count: 3, ageDays: 2, noBatch: "none" }), [/\/wallets\//, status(500)]]);
    const r = await checkWalletAddress(cg, f, RPC, NEW_WALLET, NOW);
    expect(r.verdict).toBe("wallet_caution");
    expect(r.headline).toBe("This wallet is only 2 days old.");
    expect(r.pnl).toBeNull();
    expect(r.solChecked).toBe(false);
    expect(r.signals.at(-1)!.text).toBe("Solana didn't return its latest transactions, so plain SOL payments to it aren't counted.");
  });

  it("counts a payment as moved on only for the same token, nearly all of it, within the hour", () => {
    const late = [transfer("in", "A", 100, 120), transfer("out", NEW_WALLET, 100, 30)];
    const part = [transfer("in", "A", 100, 20), transfer("out", NEW_WALLET, 50, 10)];
    const other = [transfer("in", "A", 100, 20), transfer("out", NEW_WALLET, 100, 10, "Other")];
    expect(movedOnCount(late as any).movedOn).toBe(0);
    expect(movedOnCount(part as any).movedOn).toBe(0);
    expect(movedOnCount(other as any).movedOn).toBe(0);
  });
});

describe("wallet addresses through the API", () => {
  const routes: Route[] = [
    solana({ count: 12, ageDays: 10 }),
    prices,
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

  it("serves /v1/address, gives a token's address the token check, and refuses what isn't an address", async () => {
    const a = app(routes);
    expect((await (await a.request(`/v1/address?address=${NEW_WALLET}`)).json()).verdict).toBe("wallet_risky");
    expect((await a.request("/v1/address?address=hello")).status).toBe(400);
    const bonk = app([
      [new RegExp(`/tokens/${BONK}/info`), () => fixture("token/bonk_info.json")],
      [new RegExp(`/tokens/${BONK}/pools`), () => fixture("token/bonk_pools.json")],
      ...routes,
    ]);
    expect((await (await bonk.request(`/v1/address?address=${BONK}`)).json()).verdict).toBe("established");
  });
});
