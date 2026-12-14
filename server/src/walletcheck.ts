import type { CoinGecko, FetchLike } from "./coingecko.js";
import { rpc } from "./wallet.js";

/**
 * A Solana wallet address someone handed you: "send your deposit here", or "copy my wallet, I'm
 * up 400% this month". Read from Solana (how old the wallet is, how busy) and CoinGecko's wallet
 * data (who sent it tokens in the last 30 days, whether that money left again within the hour,
 * and its all-time trading profit). Deterministic rules, so every answer can say why.
 */
export interface WalletCheck {
  mint: string;
  kind: "wallet";
  verdict: "wallet_risky" | "wallet_caution" | "wallet";
  headline: string;
  name: null;
  symbol: null;
  signals: { level: "danger" | "caution" | "good" | "info"; text: string }[];
  /** Days since its first transaction; null when it has more history than one look reaches. */
  ageDays: number | null;
  /** Transactions seen, up to [MAX_SIGS]. */
  transactions: number;
  /** Different wallets that sent it tokens in the last 30 days. */
  senders: number;
  /** Of the tokens sent to it in the last 30 days, how many it moved on within an hour. */
  incoming: number;
  movedOn: number;
  /** All-time trading profit. boughtUsd covers the tokens CoinGecko returned in one page; when
   *  the wallet traded more than that, `allTokens` is false and the percentage is left out. */
  pnl: { realizedUsd: number; unrealizedUsd: number; boughtUsd: number; allTokens: boolean; returnPct: number | null } | null;
}

const MAX_SIGS = 1000;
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

export async function checkWalletAddress(cg: CoinGecko, fetchImpl: FetchLike, rpcUrl: string, address: string, now = Date.now()): Promise<WalletCheck> {
  const window = { from: Math.floor((now - 30 * DAY) / 1000), to: Math.floor(now / 1000), per_page: 300 };
  const [sigs, transfers, pnl] = await Promise.all([
    rpc<{ blockTime: number | null }[]>(fetchImpl, rpcUrl, "getSignaturesForAddress", [address, { limit: MAX_SIGS }]),
    cg.get<{ data: Transfer[] }>(`/onchain/networks/solana/wallets/${address}/transfers`, window, 300).then((r) => r.data ?? []).catch(() => null),
    cg.get<Pnl>(`/onchain/wallets/${address}/pnl`, { networks: "solana", per_page: 300 }, 900).catch(() => null),
  ]);

  const oldest = sigs.length > 0 && sigs.length < MAX_SIGS ? sigs[sigs.length - 1]!.blockTime : null;
  const ageDays = oldest != null ? Math.max(0, (now - oldest * 1000) / DAY) : null;
  const ins = (transfers ?? []).filter((t) => t.attributes.direction === "in");
  const senders = new Set(ins.map((t) => t.attributes.from_address)).size;
  const { incoming, movedOn } = movedOnCount(transfers ?? []);

  let pnlOut: WalletCheck["pnl"] = null;
  if (pnl) {
    const a = pnl.data.attributes;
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
    mint: address, kind: "wallet", verdict: "wallet", headline: "", name: null, symbol: null, signals: [],
    ageDays, transactions: sigs.length, senders, incoming, movedOn, pnl: pnlOut,
  };
  const s = out.signals;
  const advice = "A real exchange or app shows its deposit address inside the app. Nobody honest sends one in a chat and rushes you to pay.";

  if (sigs.length === 0) {
    out.verdict = "wallet_caution";
    out.headline = "This wallet has never been used.";
    s.push({ level: "caution", text: "Solana has no transaction for it: nothing has ever gone in or out." });
    s.push({ level: "caution", text: advice });
    return out;
  }

  const young = ageDays != null && ageDays <= YOUNG_DAYS;
  const collecting = young && senders >= MANY_SENDERS;
  // A trader buys and sells the same coin within the hour too, so only a wallet that CoinGecko
  // shows no trading from counts as one that just passes money on.
  const trades = pnlOut != null && pnlOut.boughtUsd >= 100;
  const passesOn = !trades && movedOn >= 3 && movedOn >= incoming * 0.6;

  if (ageDays != null) {
    s.push({ level: young ? "caution" : "info", text: `Its first transaction was ${days(ageDays)} ago, and it has ${sigs.length.toLocaleString("en-US")} in all.` });
  } else {
    s.push({ level: "info", text: `It has more than ${MAX_SIGS.toLocaleString("en-US")} transactions on Solana.` });
  }
  if (transfers != null) {
    if (senders > 0) {
      s.push({
        level: collecting ? "danger" : "info",
        text: `${senders} different wallet${senders === 1 ? "" : "s"} sent it tokens in the last 30 days.`,
      });
    }
    if (passesOn) s.push({ level: "caution", text: `It moves money straight on: ${movedOn} of the ${incoming} token payments it got in the last 30 days left again within an hour.` });
  }
  if (pnlOut) {
    if (pnlOut.boughtUsd < 100) {
      s.push({ level: "info", text: "CoinGecko shows no real trading from it, whatever profits it's said to make." });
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
      : "A wallet, not a token. Nothing in its history stands out.";
  }
  return out;
}
