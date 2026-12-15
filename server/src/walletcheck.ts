import type { CoinGecko, FetchLike } from "./coingecko.js";
import { rpc } from "./wallet.js";

/**
 * A Solana wallet address someone handed you: "send your deposit here", or "copy my wallet, I'm
 * up 400% this month". Read from Solana (whether it's a wallet at all, how old it is, who paid
 * it SOL lately) and CoinGecko's wallet data (who sent it tokens worth $1 or more in the last 30
 * days, whether that money left again within the hour, and its all-time trading profit).
 * Deterministic rules, so every answer can say why.
 */
export interface WalletCheck {
  mint: string;
  kind: "wallet";
  /** What the address is on Solana: a wallet, a program, or a token's mint. */
  account: "wallet" | "program" | "mint" | "token_account";
  verdict: "wallet_risky" | "wallet_caution" | "wallet";
  headline: string;
  name: null;
  symbol: null;
  signals: { level: "danger" | "caution" | "good" | "info"; text: string }[];
  /** Days since its first transaction; null when it has more history than one look reaches. */
  ageDays: number | null;
  /** Transactions seen, up to [MAX_SIGS] * [PAGES]. */
  transactions: number;
  /** Different wallets that sent it $1 or more, in tokens over the last 30 days or in SOL in its
   *  latest transactions. Spam airdrops of worthless tokens don't count. */
  senders: number;
  /** Whether plain SOL payments were read (from its latest transactions). */
  solChecked: boolean;
  /** Of the tokens sent to it in the last 30 days, how many it moved on within an hour. */
  incoming: number;
  movedOn: number;
  /** All-time trading profit. boughtUsd covers the tokens CoinGecko returned in one page; when
   *  the wallet traded more than that, `allTokens` is false and the percentage is left out. */
  pnl: { realizedUsd: number; unrealizedUsd: number; boughtUsd: number; allTokens: boolean; returnPct: number | null } | null;
}

const MAX_SIGS = 1000;
/** Pages of history read back for a wallet's age, so a few dust transactions can't hide it. */
const PAGES = 4;
/** Latest transactions read for plain SOL payments, which CoinGecko's transfers leave out. */
const SOL_TXS = 25;
const SOL_TXS_SINGLY = 10;
const MIN_USD = 1;
const MIN_SOL_LAMPORTS = 10_000_000;
const DAY = 86_400_000;
/** A wallet this young that many strangers pay is what a scam's collection wallet looks like. */
const YOUNG_DAYS = 30;
const MANY_SENDERS = 5;

interface Transfer {
  attributes: {
    direction: "in" | "out";
    token_address: string;
    amount: string | null;
    block_timestamp: string;
    from_address: string;
    to_address: string;
  };
}

interface Pnl {
  data: {
    attributes: {
      total_realized_pnl_usd: string | number | null;
      total_unrealized_pnl_usd: string | number | null;
      total_tokens?: number;
      token_stats: { total_buy_usd: string | number | null }[];
    };
  };
}

const num = (v: unknown) => {
  const n = typeof v === "number" ? v : typeof v === "string" ? Number(v) : NaN;
  return Number.isFinite(n) ? n : 0;
};

const money = (n: number) => {
  const a = Math.abs(n);
  const s = a >= 1_000_000 ? `$${(a / 1_000_000).toFixed(1)}M` : `$${Math.round(a).toLocaleString("en-US")}`;
  return (n < 0 ? "-" : "") + s;
};

const days = (d: number) => (d < 1 ? "less than a day" : d < 2 ? "1 day" : `${Math.floor(d)} days`);

/** Of the tokens that came in, how many went out again (90% or more of it) within the hour. */
export function movedOnCount(transfers: Transfer[]): { incoming: number; movedOn: number } {
  const ins = transfers.filter((t) => t.attributes.direction === "in");
  const outs = transfers.filter((t) => t.attributes.direction === "out");
  let movedOn = 0;
  for (const i of ins) {
    const at = Date.parse(i.attributes.block_timestamp);
    const amount = num(i.attributes.amount);
    const left = outs.some((o) => {
      const t = Date.parse(o.attributes.block_timestamp);
      return o.attributes.token_address === i.attributes.token_address && t >= at && t - at <= 3_600_000 && num(o.attributes.amount) >= amount * 0.9;
    });
    if (left) movedOn++;
  }
  return { incoming: ins.length, movedOn };
}

type Sig = { signature: string; blockTime: number | null };

/** Several RPC calls in one request; null if the node refuses batches. */
async function rpcBatch<T>(fetchImpl: FetchLike, url: string, calls: [string, unknown[]][]): Promise<(T | null)[] | null> {
  if (calls.length === 0) return [];
  const res = await fetchImpl(url, {
    method: "POST",
    headers: { "content-type": "application/json", "user-agent": "reved-api/1.0" },
    body: JSON.stringify(calls.map(([method, params], id) => ({ jsonrpc: "2.0", id, method, params }))),
  }).catch(() => null);
  if (!res?.ok) return null;
  const body = (await res.json().catch(() => null)) as { id: number; result?: T }[] | null;
  if (!Array.isArray(body)) return null;
  const out: (T | null)[] = calls.map(() => null);
  for (const r of body) if (typeof r.id === "number" && r.id < out.length) out[r.id] = r.result ?? null;
  return out;
}

interface Tx {
  blockTime: number | null;
  meta: { preBalances: number[]; postBalances: number[]; loadedAddresses?: { writable: string[]; readonly: string[] } } | null;
  transaction: { message: { accountKeys: string[] } };
}

/** Wallets that sent [address] at least 0.01 SOL, read from its latest transactions. */
export function solSenders(address: string, txs: (Tx | null)[], since: number): Set<string> {
  const out = new Set<string>();
  for (const tx of txs) {
    if (!tx?.meta || (tx.blockTime ?? 0) * 1000 < since) continue;
    const keys = [...tx.transaction.message.accountKeys, ...(tx.meta.loadedAddresses?.writable ?? []), ...(tx.meta.loadedAddresses?.readonly ?? [])];
    const i = keys.indexOf(address);
    const payer = keys[0];
    if (i <= 0 || !payer || payer === address) continue;
    if ((tx.meta.postBalances[i] ?? 0) - (tx.meta.preBalances[i] ?? 0) >= MIN_SOL_LAMPORTS) out.add(payer);
  }
  return out;
}

/** Its history, newest first, read back up to [PAGES] pages; `complete` once the first transaction is reached. */
async function history(fetchImpl: FetchLike, rpcUrl: string, address: string): Promise<{ sigs: Sig[]; complete: boolean }> {
  const sigs: Sig[] = [];
  for (let page = 0; page < PAGES; page++) {
    const before = sigs.at(-1)?.signature;
    const got = await rpc<Sig[]>(fetchImpl, rpcUrl, "getSignaturesForAddress", [address, before ? { limit: MAX_SIGS, before } : { limit: MAX_SIGS }]);
    sigs.push(...got);
    if (got.length < MAX_SIGS) return { sigs, complete: true };
  }
  return { sigs, complete: false };
}

const TOKEN_PROGRAMS = new Set(["TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"]);

/** Programs people are told to "pay": answered without asking Solana, which may be slow on them. */
const KNOWN_PROGRAMS = new Set([
  "11111111111111111111111111111111", // System Program
  "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", // Token Program
  "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb", // Token-2022
  "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL", // Associated Token Account Program
  "JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4", // Jupiter v6
  "ComputeBudget111111111111111111111111111111", // Compute Budget
  "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr", // Memo
  "SQDS4ep65T869zMMBKyuUq6aD6EgTu8psMjkvj52pCf", // Squads v4
]);

const ADVICE = "A real exchange or app shows its deposit address inside the app. Nobody honest sends one in a chat and rushes you to pay.";

/** Solana marks the address as a program: code, not a wallet anyone can pay. */
function programAnswer(address: string): WalletCheck {
  return {
    mint: address, kind: "wallet", account: "program", verdict: "wallet_caution",
    headline: "This is a Solana program, not a wallet. Money sent to it is likely lost.",
    name: null, symbol: null,
    signals: [
      { level: "caution", text: "Solana marks this address as a program: code, not anyone's wallet or deposit address." },
      { level: "caution", text: ADVICE },
    ],
    ageDays: null, transactions: 0, senders: 0, solChecked: false, incoming: 0, movedOn: 0, pnl: null,
  };
}

export async function checkWalletAddress(cg: CoinGecko, fetchImpl: FetchLike, rpcUrl: string, address: string, now = Date.now()): Promise<WalletCheck> {
  if (KNOWN_PROGRAMS.has(address)) return programAnswer(address);
  const since = now - 30 * DAY;
  const window = { from: Math.floor(since / 1000), to: Math.floor(now / 1000), per_page: 300 };
  const [info, histOrNull, transfers, pnl] = await Promise.all([
    rpc<{ value: { executable: boolean; owner: string; data: unknown } | null }>(fetchImpl, rpcUrl, "getAccountInfo", [address, { encoding: "jsonParsed" }]),
    // A busy program's history can be too long for the node to page through: that alone mustn't
    // hide that it's a program, so a failed history only counts once the account is known.
    history(fetchImpl, rpcUrl, address).catch(() => null),
    cg.get<{ data: Transfer[] }>(`/onchain/networks/solana/wallets/${address}/transfers`, window, 300).then((r) => r.data ?? []).catch(() => null),
    cg.get<Pnl>(`/onchain/wallets/${address}/pnl`, { networks: "solana", per_page: 300 }, 900).catch(() => null),
  ]);
  if (info.value?.executable) return programAnswer(address);
  if (histOrNull == null) throw new Error("Solana didn't return this address's history.");
  const { sigs, complete } = histOrNull;
  const parsedType = (info.value?.data as { parsed?: { type?: string } } | undefined)?.parsed?.type;
  const account: WalletCheck["account"] = info.value?.executable
    ? "program"
    : info.value && TOKEN_PROGRAMS.has(info.value.owner) && parsedType === "mint"
      ? "mint"
      : info.value && TOKEN_PROGRAMS.has(info.value.owner) && parsedType === "account"
        ? "token_account"
        : "wallet";

  const oldest = complete && sigs.length > 0 ? sigs[sigs.length - 1]!.blockTime : null;
  const ageDays = oldest != null ? Math.max(0, (now - oldest * 1000) / DAY) : null;

  // Only payments worth a dollar count as someone paying it: spam airdrops of worthless tokens
  // reach any active wallet. If CoinGecko can't price them just now, every payment counts.
  const ins = (transfers ?? []).filter((t) => t.attributes.direction === "in");
  const mints = [...new Set(ins.map((t) => t.attributes.token_address))].slice(0, 30);
  const prices = mints.length
    ? await cg
        .get<{ data?: { attributes?: { token_prices?: Record<string, string | null> } } }>(`/onchain/simple/networks/solana/token_price/${mints.join(",")}`, {}, 60)
        .then((r) => r?.data?.attributes?.token_prices ?? null)
        .catch(() => null)
    : {};
  const worth = (t: Transfer) => {
    if (prices == null) return true;
    const p = Number(prices[t.attributes.token_address] ?? NaN);
    return Number.isFinite(p) && num(t.attributes.amount) * p >= MIN_USD;
  };
  const payers = new Set(ins.filter(worth).map((t) => t.attributes.from_address));

  // Plain SOL, which CoinGecko's transfers leave out: read from its latest transactions.
  const recent = sigs.filter((x) => (x.blockTime ?? 0) * 1000 >= since).slice(0, SOL_TXS);
  const txParams = (sig: string) => [sig, { encoding: "json", maxSupportedTransactionVersion: 0 }];
  let txs = await rpcBatch<Tx>(fetchImpl, rpcUrl, recent.map((x) => ["getTransaction", txParams(x.signature)]));
  if (txs == null) {
    // Some nodes take no batches: ask for the latest few one by one instead.
    txs = await Promise.all(recent.slice(0, SOL_TXS_SINGLY).map((x) => rpc<Tx>(fetchImpl, rpcUrl, "getTransaction", txParams(x.signature)).catch(() => null)));
  }
  const solChecked = recent.length === 0 || txs.some((t) => t != null);
  for (const p of solSenders(address, txs ?? [], since)) payers.add(p);
  payers.delete(address);
  const senders = payers.size;
  const { incoming, movedOn } = movedOnCount(transfers ?? []);

  let pnlOut: WalletCheck["pnl"] = null;
  const a = pnl?.data?.attributes;
  if (a) {
    const realizedUsd = num(a.total_realized_pnl_usd);
    const unrealizedUsd = num(a.total_unrealized_pnl_usd);
    const stats = a.token_stats ?? [];
    const boughtUsd = stats.reduce((s, t) => s + num(t.total_buy_usd), 0);
    const allTokens = a.total_tokens == null || a.total_tokens <= stats.length;
    pnlOut = {
      realizedUsd, unrealizedUsd, boughtUsd, allTokens,
      returnPct: boughtUsd >= 100 && allTokens ? ((realizedUsd + unrealizedUsd) / boughtUsd) * 100 : null,
    };
  }

  const out: WalletCheck = {
    mint: address, kind: "wallet", account, verdict: "wallet", headline: "", name: null, symbol: null, signals: [],
    ageDays, transactions: sigs.length, senders, solChecked, incoming, movedOn, pnl: pnlOut,
  };
  const s = out.signals;
  const advice = ADVICE;

  if (account === "mint") {
    out.verdict = "wallet_caution";
    out.headline = "This is a token's own address, and CoinGecko has no trading for it. It isn't a wallet to pay.";
    s.push({ level: "caution", text: "Solana shows a token here, but no pool on CoinGecko trades it, so its price is whatever the seller says." });
    s.push({ level: "caution", text: advice });
    return out;
  }
  if (sigs.length === 0) {
    out.verdict = "wallet_caution";
    out.headline = "This wallet has never been used.";
    s.push({ level: "caution", text: "Solana has no transaction for it: nothing has ever gone in or out." });
    s.push({ level: "caution", text: advice });
    return out;
  }

  const young = ageDays != null && ageDays <= YOUNG_DAYS;
  const collecting = young && senders >= MANY_SENDERS;
  // A trader buys and sells the same coin within the hour too, and an exchange's hot wallet passes
  // money on all day, so only a wallet under 90 days old that CoinGecko shows no trading from
  // counts as one that just passes money on.
  const trades = pnlOut != null && pnlOut.boughtUsd >= 100;
  const passesOn = !trades && ageDays != null && ageDays <= 90 && movedOn >= 3 && movedOn >= incoming * 0.6;

  if (account === "token_account") {
    s.push({ level: "info", text: "This is a token account, which holds one token for a wallet. Solana sends a payment to the wallet that owns it." });
  }
  if (ageDays != null) {
    s.push({ level: young ? "caution" : "info", text: `Its first transaction was ${days(ageDays)} ago, and it has ${sigs.length.toLocaleString("en-US")} in all.` });
  } else {
    s.push({ level: "info", text: `It has more than ${sigs.length.toLocaleString("en-US")} transactions on Solana, too many to find its first.` });
  }
  if (transfers != null || solChecked) {
    if (senders > 0) {
      s.push({
        level: collecting ? "danger" : "info",
        text: senders === 1 ? "1 wallet sent it $1 or more in the last 30 days." : `${senders} different wallets sent it $1 or more in the last 30 days.`,
      });
    }
    if (passesOn) s.push({ level: "caution", text: `It moves money straight on: ${movedOn} of the ${incoming} token payments it got in the last 30 days left again within an hour.` });
  }
  if (pnlOut) {
    if (pnlOut.boughtUsd < 100) {
      s.push({ level: "info", text: "CoinGecko shows no trading from it, so it isn't a trader's wallet, whatever profits it's said to make." });
    } else {
      const total = pnlOut.realizedUsd + pnlOut.unrealizedUsd;
      const pct = pnlOut.returnPct;
      const on = pct != null
        ? `${pct >= 0 ? "+" : ""}${pct.toFixed(1)}% on ${money(pnlOut.boughtUsd)} bought`
        : `on more than ${money(pnlOut.boughtUsd)} bought`;
      s.push({
        level: total < 0 ? "caution" : "info",
        text: `CoinGecko puts its all-time trading at ${total >= 0 ? "+" : ""}${money(total)} (${on}).`,
      });
    }
  }

  if (collecting) {
    out.verdict = "wallet_risky";
    out.headline = `Risky: This wallet is ${days(ageDays!)} old and ${senders} different wallets have sent it money.`;
    s.unshift({ level: "danger", text: "A new wallet that many strangers pay is what a scam's collection wallet looks like." });
    s.push({ level: "caution", text: advice });
  } else if ((young && ageDays! <= 7) || passesOn) {
    out.verdict = "wallet_caution";
    out.headline = young && ageDays! <= 7
      ? `This wallet is only ${days(ageDays!)} old.`
      : "This wallet passes the money it gets straight on.";
    s.push({ level: "caution", text: advice });
  } else {
    out.headline = pnlOut && pnlOut.boughtUsd >= 100
      ? `A wallet, not a token. CoinGecko puts its all-time trading at ${pnlOut.realizedUsd + pnlOut.unrealizedUsd >= 0 ? "+" : ""}${money(pnlOut.realizedUsd + pnlOut.unrealizedUsd)}.`
      : "A wallet, not a token. Nothing Rede checked stands out, but that doesn't make it safe to pay.";
  }
  if (!solChecked && out.verdict !== "wallet_risky") {
    s.push({ level: "info", text: "Solana didn't return its latest transactions, so plain SOL payments to it aren't counted." });
  }
  return out;
}
