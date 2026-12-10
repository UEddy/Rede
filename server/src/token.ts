import { CoinGeckoError, type CoinGecko } from "./coingecko.js";
import { isSolanaAddress } from "./wallet.js";

/**
 * F7: is this token safe to buy? For a Solana token someone is pushing in a chat ("CA: …",
 * a pump.fun link), reads CoinGecko's onchain data and says in plain words what a scammer
 * would rather you didn't see: how new its pools are, how little can be sold back, who holds
 * it, and whether its creator can still mint or freeze it.
 */

interface InfoAttributes {
  name: string | null;
  symbol: string | null;
  coingecko_coin_id: string | null;
  gt_score: number | null;
  gt_verified?: boolean;
  holders?: { count: number | null; distribution_percentage?: { top_10?: string | null } | null } | null;
  mint_authority?: string | null;
  freeze_authority?: string | null;
  is_honeypot?: string | boolean | null;
  developer_holding_percentage?: string | null;
}

interface PoolAttributes {
  name: string;
  pool_created_at: string | null;
  reserve_in_usd: string | null;
  base_token_price_usd: string | null;
}

export type Signal = { level: "danger" | "caution" | "good"; text: string };

export interface TokenCheck {
  mint: string;
  verdict: "risky" | "caution" | "established" | "no_pools" | "not_a_token";
  headline: string;
  name: string | null;
  symbol: string | null;
  coingeckoId: string | null;
  priceUsd: number | null;
  /** In the asked-for currency, when CoinGecko has an exchange rate for it. */
  liquidity: { amount: number; currency: string } | null;
  poolAgeHours: number | null;
  holders: number | null;
  top10Pct: number | null;
  mintAuthority: boolean | null;
  freezeAuthority: boolean | null;
  signals: Signal[];
}

const yes = (v: string | boolean | null | undefined) => (v == null || v === "unknown" ? null : v === true || v === "yes");
const num = (v: string | number | null | undefined) => (v == null || v === "" ? null : Number(v));

function money(n: number, currency: string): string {
  const c = currency.toUpperCase();
  const digits = n >= 100 ? 0 : 2;
  return `${n.toLocaleString("en-US", { maximumFractionDigits: digits })} ${c}`;
}

function age(hours: number): string {
  if (hours < 1) return `${Math.max(1, Math.round(hours * 60))} minutes`;
  if (hours < 48) return `${Math.round(hours)} hours`;
  return `${Math.round(hours / 24)} days`;
}

export async function checkToken(cg: CoinGecko, mint: string, currency = "usd", now = Date.now()): Promise<TokenCheck> {
  const vs = currency.toLowerCase();
  const empty: TokenCheck = {
    mint, verdict: "not_a_token", headline: "", name: null, symbol: null, coingeckoId: null, priceUsd: null,
    liquidity: null, poolAgeHours: null, holders: null, top10Pct: null, mintAuthority: null, freezeAuthority: null, signals: [],
  };
  if (!isSolanaAddress(mint)) return { ...empty, headline: "That isn't a Solana address." };

  const base = `/onchain/networks/solana/tokens/${mint}`;
  const [info, pools, rate] = await Promise.all([
    cg.get<{ data: { attributes: InfoAttributes } }>(`${base}/info`, {}, 900).catch((e) => {
      if (e instanceof CoinGeckoError && e.status === 404) return null;
      throw e;
    }),
    cg.get<{ data: { attributes: PoolAttributes }[] }>(`${base}/pools`, { page: 1 }, 120).catch((e) => {
      if (e instanceof CoinGeckoError && e.status === 404) return { data: [] };
      throw e;
    }),
    // Liquidity in your currency: CoinGecko's USDC rate is the dollar rate.
    vs === "usd"
      ? Promise.resolve(1)
      : cg
          .get<Record<string, Record<string, number>>>("/simple/price", { ids: "usd-coin", vs_currencies: vs }, 600)
          .then((r) => r["usd-coin"]?.[vs] ?? null)
          .catch(() => null),
  ]);

  if (!info) {
    return { ...empty, headline: "CoinGecko has no token at this address. It may be a wallet address." };
  }
  const a = info.data.attributes;
  const out: TokenCheck = {
    ...empty,
    name: a.name,
    symbol: a.symbol,
    coingeckoId: a.coingecko_coin_id,
    holders: num(a.holders?.count),
    top10Pct: num(a.holders?.distribution_percentage?.top_10),
    mintAuthority: yes(a.mint_authority),
    freezeAuthority: yes(a.freeze_authority),
  };
  const label = a.symbol ? `$${a.symbol.replace(/^\$/, "")}` : "This token";

  const ps = pools.data.map((p) => p.attributes);
  if (ps.length === 0) {
    return {
      ...out,
      verdict: "no_pools",
      headline: `${label} has no trading pools CoinGecko can see, so you may not be able to sell it.`,
      signals: [{ level: "danger", text: "No trading pools: there may be no way to sell it once you buy." }],
    };
  }
  const liquidityUsd = ps.reduce((s, p) => s + (num(p.reserve_in_usd) ?? 0), 0);
  const created = ps.map((p) => (p.pool_created_at ? Date.parse(p.pool_created_at) : NaN)).filter((t) => !Number.isNaN(t));
  const oldest = created.length ? Math.min(...created) : null;
  out.poolAgeHours = oldest == null ? null : Math.max(0, (now - oldest) / 3_600_000);
  out.priceUsd = num(ps[0]!.base_token_price_usd);
  out.liquidity = rate == null ? { amount: liquidityUsd, currency: "usd" } : { amount: liquidityUsd * rate, currency: vs };

  const s: Signal[] = [];
  const liq = out.liquidity;
  if (yes(a.is_honeypot)) s.push({ level: "danger", text: "CoinGecko flags it as a honeypot: you can buy it but not sell it." });
  if (out.mintAuthority) s.push({ level: "danger", text: "Its creator can still make more of it, which can push your share toward nothing." });
  if (out.freezeAuthority) s.push({ level: "danger", text: "Its creator can freeze your tokens, so you might not be able to sell." });
  if (out.poolAgeHours != null) {
    if (out.poolAgeHours < 24) s.push({ level: "danger", text: `It started trading ${age(out.poolAgeHours)} ago.` });
    else if (out.poolAgeHours < 24 * 7) s.push({ level: "caution", text: `It started trading ${age(out.poolAgeHours)} ago.` });
    else s.push({ level: "good", text: `Its oldest pool here opened ${age(out.poolAgeHours)} ago.` });
  }
  if (liquidityUsd < 10_000) s.push({ level: "danger", text: `Only ${money(liq.amount, liq.currency)} sits in its pools. A few sellers would crash the price.` });
  else if (liquidityUsd < 100_000) s.push({ level: "caution", text: `${money(liq.amount, liq.currency)} sits in its pools, which is thin.` });
  else s.push({ level: "good", text: `${money(liq.amount, liq.currency)} sits in its pools.` });
  // For coins CoinGecko lists, the largest wallets are mostly exchanges and pools, so a high
  // share is a caution there, not a danger.
  if (out.top10Pct != null && a.coingecko_coin_id) {
    if (out.top10Pct >= 50) s.push({ level: "caution", text: `The 10 largest wallets hold ${out.top10Pct.toFixed(0)}% of it, many of them exchanges.` });
  } else if (out.top10Pct != null) {
    if (out.top10Pct >= 50) s.push({ level: "danger", text: `The 10 largest wallets hold ${out.top10Pct.toFixed(0)}% of it, and can sell on you.` });
    else if (out.top10Pct >= 30) s.push({ level: "caution", text: `The 10 largest wallets hold ${out.top10Pct.toFixed(0)}% of it.` });
  }
  const dev = num(a.developer_holding_percentage);
  if (dev != null && dev >= 10) s.push({ level: dev >= 25 ? "danger" : "caution", text: `Its creator still holds ${dev.toFixed(0)}%.` });
  if (out.holders != null && out.holders < 500) s.push({ level: "caution", text: `Only ${out.holders.toLocaleString("en-US")} wallets hold it.` });
  if (a.coingecko_coin_id) s.push({ level: "good", text: "CoinGecko lists it as a coin, beyond its trading pools." });
  out.signals = s.sort((x, y) => ["danger", "caution", "good"].indexOf(x.level) - ["danger", "caution", "good"].indexOf(y.level));

  const dangers = s.filter((x) => x.level === "danger");
  const cautions = s.filter((x) => x.level === "caution");
  if (dangers.length) {
    out.verdict = "risky";
    const bits: string[] = [];
    if (out.poolAgeHours != null && out.poolAgeHours < 24) bits.push(`${age(out.poolAgeHours)} old`);
    if (liquidityUsd < 10_000) bits.push(`${money(liq.amount, liq.currency)} in its pools`);
    if (out.top10Pct != null && out.top10Pct >= 50 && !a.coingecko_coin_id) bits.push(`top 10 wallets hold ${out.top10Pct.toFixed(0)}%`);
    if (out.mintAuthority) bits.push("more can be minted");
    if (out.freezeAuthority) bits.push("it can be frozen");
    out.headline = `Risky: ${label} is ${bits.slice(0, 3).join(", ") || dangers.length + " warning signs"}.`.replace(" is more", " has more").replace("is it can", "can");
  } else if (cautions.length) {
    out.verdict = "caution";
    out.headline = `${label} is young or thinly traded. Don't buy it because someone is rushing you.`;
  } else {
    out.verdict = "established";
    out.headline = `${label} has traded for a while with real liquidity. That still doesn't make a tip honest.`;
  }
  return out;
}
