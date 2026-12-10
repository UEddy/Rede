import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { issueSession } from "../src/auth.js";
import { CoinGecko } from "../src/coingecko.js";
import { isGenesisMint, looksLikeSkr, seekerStatus, SKR_MINT } from "../src/seeker.js";
import { fixture, mockFetch, RECORDED_AT, type Route } from "./mock.js";

// A real Seeker owner and their Genesis Token, recorded from mainnet on 2026-12-10.
const OWNER = "14hM77QyYXM41e83C6cAxf4Lijg1P9PCzJDaYqNdsbmD";
const SGT = "FmGvLp8Z611FkUcYHos4bC6Ze8THaqbzBkL18pRMbvbG";
const FAKE_SKR = "ExQRYF7ha2C7dgJ9f1keMXwHpnJWub1A7jNJTQKDpump";
const RPC = "https://api.mainnet-beta.solana.com";

const account = (mint: string, amount: string, decimals: number, ui: number) => ({
  pubkey: "x",
  account: { data: { parsed: { info: { mint, tokenAmount: { amount, decimals, uiAmount: ui } } } } },
});

/** RPC answers for a wallet holding the Genesis Token, plus whatever SPL tokens a test adds. */
function rpcRoute(spl: unknown[], opts: { tamper?: (mint: any) => void } = {}): Route {
  return [
    /api\.mainnet-beta\.solana\.com/,
    (_u, init) => {
      const { method, params } = JSON.parse(String(init!.body));
      const wrap = (result: unknown) => ({ jsonrpc: "2.0", id: 1, result });
      if (method === "getTokenAccountsByOwner") {
        return params[1].programId.startsWith("Tokenz") ? wrap(fixture("sgt_owner_token2022.json")) : wrap({ value: spl });
      }
      if (method === "getMultipleAccounts") {
        const mints = fixture("sgt_mint_accounts.json");
        opts.tamper?.(mints.value[0]);
        return wrap(mints);
      }
      throw new Error(`unexpected ${method}`);
    },
  ];
}
const cgRoutes: Route[] = [
  [/\/simple\/token_price\/solana\?/, () => fixture("token_price_skr.json")],
  [/\/networks\/solana\/tokens\/multi\//, () => fixture("gt_tokens_multi_skr.json")],
];
const setup = (routes: Route[]) => {
  const f = mockFetch(routes);
  return { f, cg: new CoinGecko({ allowPublicFallback: true, fetch: f }) };
};

describe("Seeker status", () => {
  it("finds a real Seeker Genesis Token and prices SKR with CoinGecko", async () => {
    const { cg, f } = setup([rpcRoute([account(SKR_MINT, "2500000000", 6, 2500)]), ...cgRoutes]);
    const s = await seekerStatus(cg, f, RPC, OWNER);
    expect(s.genesis).toEqual({ mint: SGT, memberNumber: 122027 });
    expect(s.skr.amount).toBe(2500);
    expect(s.skr.price).toBeCloseTo(0.00843425);
    expect(s.skr.value).toBeCloseTo(21.09, 1);
    expect(s.lookalikes).toEqual([]);
  });

  it("flags a token pretending to be SKR", async () => {
    const { cg, f } = setup([rpcRoute([account(FAKE_SKR, "900000000000", 6, 900000)]), ...cgRoutes]);
    const s = await seekerStatus(cg, f, RPC, OWNER);
    expect(s.lookalikes).toEqual([{ mint: FAKE_SKR, name: "Seeker | Solana Mobile", symbol: "SKR", amount: 900000 }]);
    expect(s.skr.amount).toBe(0);
  });

  it("rejects a Token-2022 NFT that copies the metadata but not the group", async () => {
    const tamper = (m: any) => {
      m.data.parsed.info.extensions.find((e: any) => e.extension === "tokenGroupMember").state.group = "Fake1111111111111111111111111111111111111111";
    };
    const { cg, f } = setup([rpcRoute([], { tamper }), ...cgRoutes]);
    expect((await seekerStatus(cg, f, RPC, OWNER)).genesis).toBeNull();
  });

  it("checks all three Genesis Token properties", () => {
    const real = fixture("sgt_mint_accounts.json").value[0];
    expect(isGenesisMint(real)).toEqual({ memberNumber: 122027 });
    expect(isGenesisMint({ data: { parsed: { info: { ...real.data.parsed.info, mintAuthority: "Other" } } } })).toBeNull();
    expect(isGenesisMint(null)).toBeNull();
  });

  it("recognises SKR imitations by name or symbol", () => {
    expect(looksLikeSkr("Seeker | Solana Mobile", "SKR")).toBe(true);
    expect(looksLikeSkr("Seeker Rewards", "SEEK")).toBe(true);
    expect(looksLikeSkr("Bonk", "$SKR")).toBe(true);
    expect(looksLikeSkr("Bonk", "BONK")).toBe(false);
    expect(looksLikeSkr("Seekers Guild", "SKRG")).toBe(false);
  });

  it("only answers for the signed-in wallet", async () => {
    const f = mockFetch([rpcRoute([]), ...cgRoutes]);
    const a = createApp({
      cg: new CoinGecko({ allowPublicFallback: true, fetch: f }),
      fetch: f,
      rpcMainnet: RPC,
      rpcDevnet: "https://api.devnet.solana.com",
      sessionSecret: "test-secret",
      siwsDomains: ["reved.pages.dev"],
      now: () => RECORDED_AT,
    });
    const get = (token?: string) => a.request(`/v1/seeker?owner=${OWNER}`, token ? { headers: { authorization: `Bearer ${token}` } } : {});
    expect((await get()).status).toBe(401);
    expect((await get((await issueSession("Other1111111111111111111111111111111111111", "test-secret", RECORDED_AT)).token)).status).toBe(403);
    const ok = await get((await issueSession(OWNER, "test-secret", RECORDED_AT)).token);
    expect(ok.status).toBe(200);
    const body = await ok.json();
    expect(body.genesis.mint).toBe(SGT);
    expect(body.attribution.text).toMatch(/CoinGecko/);
  });
});
