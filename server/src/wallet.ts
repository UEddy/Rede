import type { CoinGecko, FetchLike } from "./coingecko.js";

const BASE58_ADDRESS = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;

export function isSolanaAddress(s: string): boolean {
  return BASE58_ADDRESS.test(s.trim());
}

export const SOL_MINT = "So11111111111111111111111111111111111111112";
const TOKEN_PROGRAMS = [
  "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA",
  "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
];
/** CoinGecko's onchain token_price endpoint takes up to 30 addresses per call (Analyst plan). */
const PRICE_BATCH = 30;

interface ParsedTokenAccount {
  account: {
    data: {
      parsed: {
        info: { mint: string; tokenAmount: { uiAmount: number | null; uiAmountString?: string } };
      };
    };
  };
}

export class RpcError extends Error {}

export async function rpc<T>(fetchImpl: FetchLike, url: string, method: string, params: unknown[]): Promise<T> {
  const res = await fetchImpl(url, {
    method: "POST",
    headers: { "content-type": "application/json", "user-agent": "reved-api/1.0" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
  });
  if (!res.ok) throw new RpcError(`Solana RPC ${res.status} on ${method}`);
  const body = (await res.json()) as { result?: T; error?: { message: string } };
  if (body.error || body.result === undefined) throw new RpcError(`Solana RPC error on ${method}`);
  return body.result;
}

export interface Holding {
  mint: string;
  amount: number;
  priceUsd: number | null;
  valueUsd: number | null;
}

export interface WalletValue {
  owner: string;
  currency: string;
  total: number;
  totalUsd: number;
  sol: number;
  /** Largest holdings first; tokens CoinGecko can't price are listed with null value. */
  holdings: Holding[];
  unpriced: number;
  pricedAt: string;
}

/**
 * What a wallet is worth, priced by CoinGecko. Shown on the warning screen so the user sees,
 * in their own currency, what a scammer is asking them to risk.
 */
export async function walletValue(
  cg: CoinGecko,
  fetchImpl: FetchLike,
  rpcUrl: string,
  owner: string,
  currency = "usd",
): Promise<WalletValue> {
  if (!isSolanaAddress(owner)) throw new RangeError("Not a Solana address");
  const vs = currency.toLowerCase();
  if (cg.mode === "pro") {
    // CoinGecko's own wallet balances (Analyst plan): balances and prices in one call, no RPC node.
    const fromCg = await walletFromCoinGecko(cg, owner).catch(() => null);
    if (fromCg) return finish(cg, owner, vs, fromCg.holdings, fromCg.sol);
  }
  return walletFromRpc(cg, fetchImpl, rpcUrl, owner, vs);
}

interface CgBalance {
  address: string;
  token_type: string;
  symbol: string;
  decimals: number;
  balance_raw: string;
  balance: string | null;
  price_usd: string | null;
  value_usd: string | null;
}

async function walletFromCoinGecko(cg: CoinGecko, owner: string): Promise<{ holdings: Holding[]; sol: number }> {
  const res = await cg.get<{ data: { attributes: { balances: CgBalance[] } } }>(
    `/onchain/wallets/${owner}/balances`,
    { networks: "solana", per_page: 100 },
    60,
  );
  let sol = 0;
  const holdings: Holding[] = [];
  for (const b of res.data.attributes.balances ?? []) {
    const amount = b.balance != null ? Number(b.balance) : Number(b.balance_raw) / 10 ** b.decimals;
    if (!Number.isFinite(amount) || amount === 0) continue;
    const mint = b.token_type === "native" ? SOL_MINT : b.address;
    if (b.token_type === "native") sol += amount;
    const priceUsd = b.price_usd == null ? null : Number(b.price_usd);
    const valueUsd = b.value_usd == null ? null : Number(b.value_usd);
    holdings.push({ mint, amount, priceUsd, valueUsd });
  }
  return { holdings, sol };
}

/** Converts USD to the user's currency through SOL's price in both, then sums up. */
async function finish(cg: CoinGecko, owner: string, vs: string, holdings: Holding[], sol: number): Promise<WalletValue> {
  let fx = 1;
  if (vs !== "usd") {
    const sp = await cg.get<Record<string, Record<string, number>>>(
      "/simple/price",
      { ids: "solana", vs_currencies: `usd,${vs}` },
      60,
    );
    const usd = sp.solana?.usd;
    const local = sp.solana?.[vs];
    if (!usd || !local) throw new RangeError(`CoinGecko has no ${vs.toUpperCase()} rate`);
    fx = local / usd;
  }
  holdings.sort((a, b) => (b.valueUsd ?? -1) - (a.valueUsd ?? -1));
  const totalUsd = holdings.reduce((s, h) => s + (h.valueUsd ?? 0), 0);
  return {
    owner,
    currency: vs,
    total: totalUsd * fx,
    totalUsd,
    sol,
    holdings: holdings.slice(0, 20),
    unpriced: holdings.filter((h) => h.valueUsd == null).length,
    pricedAt: new Date().toISOString(),
  };
}

/** Fallback without a Pro key: balances from a Solana RPC node, prices from CoinGecko onchain. */
async function walletFromRpc(cg: CoinGecko, fetchImpl: FetchLike, rpcUrl: string, owner: string, vs: string): Promise<WalletValue> {

  const [lamports, ...accountLists] = await Promise.all([
    rpc<{ value: number }>(fetchImpl, rpcUrl, "getBalance", [owner, { commitment: "confirmed" }]),
    ...TOKEN_PROGRAMS.map((programId) =>
      rpc<{ value: ParsedTokenAccount[] }>(fetchImpl, rpcUrl, "getTokenAccountsByOwner", [
        owner,
        { programId },
        { encoding: "jsonParsed", commitment: "confirmed" },
      ]),
    ),
  ]);

  const amounts = new Map<string, number>();
  amounts.set(SOL_MINT, lamports.value / 1e9);
  for (const list of accountLists) {
    for (const acc of list.value) {
      const info = acc.account.data.parsed.info;
      const ui = info.tokenAmount.uiAmount ?? Number(info.tokenAmount.uiAmountString ?? 0);
      if (!ui) continue;
      amounts.set(info.mint, (amounts.get(info.mint) ?? 0) + ui);
    }
  }

  const mints = [...amounts.keys()];
  const prices = new Map<string, number>();
  for (let i = 0; i < mints.length; i += PRICE_BATCH) {
    const batch = mints.slice(i, i + PRICE_BATCH);
    const res = await cg
      .get<{ data?: { attributes?: { token_prices?: Record<string, string | null> } } }>(
        `/onchain/simple/networks/solana/token_price/${batch.join(",")}`,
        {},
        60,
      )
      .catch(() => null);
    for (const [mint, p] of Object.entries(res?.data?.attributes?.token_prices ?? {})) {
      const n = p == null ? NaN : Number(p);
      if (Number.isFinite(n)) prices.set(mint, n);
    }
  }

  if (!prices.has(SOL_MINT)) {
    const sp = await cg.get<Record<string, Record<string, number>>>("/simple/price", { ids: "solana", vs_currencies: "usd" }, 60);
    if (sp.solana?.usd) prices.set(SOL_MINT, sp.solana.usd);
  }
  const holdings: Holding[] = mints.map((mint) => {
    const amount = amounts.get(mint)!;
    const priceUsd = prices.get(mint) ?? null;
    return { mint, amount, priceUsd, valueUsd: priceUsd == null ? null : amount * priceUsd };
  });
  return finish(cg, owner, vs, holdings, amounts.get(SOL_MINT) ?? 0);
}
