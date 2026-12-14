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

interface Pool {
  attributes: PoolAttributes;
  relationships?: { base_token?: { data?: { id?: string } }; quote_token?: { data?: { id?: string } } };
}

interface PoolAttributes {
  name: string;
  pool_created_at: string | null;
  reserve_in_usd: string | null;
  base_token_price_usd: string | null;
  quote_token_price_usd?: string | null;
  transactions?: { h24?: { buys?: number | null; sells?: number | null; buyers?: number | null; sellers?: number | null; unique_traders?: number | null } | null } | null;
  price_change_percentage?: { h24?: string | null } | null;
  volume_usd?: { h24?: string | null } | null;
}

/**
 * A pool's reserve counts unless it is far too big for its trading. Spam pools pair a big coin
 * with a token priced at whatever its maker likes, and report billions in "reserves" on a few
 * hundred dollars of trades: USDC's busiest pools once added up to $48 billion that way.
 */
export const RESERVE_PER_VOLUME = 100;
const SPAM_RESERVE_FLOOR = 1_000_000;

export function countedLiquidity(ps: { attributes: PoolAttributes }[]): number {
  const reserve = (p: { attributes: PoolAttributes }) => num(p.attributes.reserve_in_usd) ?? 0;
  const volume = (p: { attributes: PoolAttributes }) => num(p.attributes.volume_usd?.h24) ?? 0;
  const real = ps.filter((p) => !(reserve(p) > SPAM_RESERVE_FLOOR && reserve(p) > RESERVE_PER_VOLUME * volume(p)));
  // If every pool looks inflated, the smallest one is the most a seller could count on.
  if (real.length === 0) return ps.length ? Math.min(...ps.map(reserve)) : 0;
  return real.reduce((sum, p) => sum + reserve(p), 0);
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
  /** When it borrows a listed coin's ticker: that coin, and its real Solana address if it has one. */
  copies?: { id: string; name: string; symbol: string; mint: string | null };
}

const yes = (v: string | boolean | null | undefined) => (v == null || v === "unknown" ? null : v === true || v === "yes");
const num = (v: string | number | null | undefined) => (v == null || v === "" ? null : Number(v));

function money(n: number, currency: string): string {
  const c = currency.toUpperCase();
  const digits = n >= 100 ? 0 : 2;
  if (c === "USD") return `$${n.toLocaleString("en-US", { maximumFractionDigits: digits })}`;
  return `${n.toLocaleString("en-US", { maximumFractionDigits: digits })} ${c}`;
}

function age(hours: number): string {
  if (hours < 1) { const m = Math.max(1, Math.round(hours * 60)); return m === 1 ? "1 minute" : `${m} minutes`; }
  if (hours < 48) { const h = Math.round(hours); return h === 1 ? "an hour" : `${h} hours`; }
  const days = hours / 24;
  if (days < 365) return `${Math.round(days)} days`;
  const years = Math.floor(days / 365);
  return years === 1 ? "a year" : `${years} years`;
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
    cg.get<{ data: Pool[] }>(`${base}/pools`, { page: 1 }, 120).catch((e) => {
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

  const ps = pools.data;
  if (!info && ps.length === 0) {
    return { ...empty, headline: "CoinGecko has no token at this address. It may be a wallet address." };
  }
  // With no info record, the pools still say what trades and how much sits in it.
  const a: InfoAttributes = info?.data.attributes ?? {
    name: null, symbol: ps[0] ? poolSymbol(ps[0], mint) : null, coingecko_coin_id: null, gt_score: null,
  };
  // A coin CoinGecko lists goes by its ticker in capitals ($BONK, not $Bonk); an unlisted one
  // keeps the spelling it gave itself, which can be part of the trick.
  const symbol = a.symbol && a.coingecko_coin_id ? a.symbol.toUpperCase() : a.symbol;
  const out: TokenCheck = {
    ...empty,
    name: a.name,
    symbol,
    coingeckoId: a.coingecko_coin_id,
    holders: num(a.holders?.count),
    top10Pct: num(a.holders?.distribution_percentage?.top_10),
    mintAuthority: yes(a.mint_authority),
    freezeAuthority: yes(a.freeze_authority),
  };
  const label = symbol ? `$${symbol.replace(/^\$/, "")}` : "This token";

  if (ps.length === 0) {
    return {
      ...out,
      verdict: "no_pools",
      headline: `${label} has no trading pools CoinGecko can see, so you may not be able to sell it.`,
      signals: [{ level: "danger", text: "No trading pools: there may be no way to sell it once you buy." }],
    };
  }
  const liquidityUsd = countedLiquidity(ps);
  const created = ps.map((p) => (p.attributes.pool_created_at ? Date.parse(p.attributes.pool_created_at) : NaN)).filter((t) => !Number.isNaN(t));
  const oldest = created.length ? Math.min(...created) : null;
  out.poolAgeHours = oldest == null ? null : Math.max(0, (now - oldest) / 3_600_000);
  out.priceUsd = priceOf(ps, mint);
  out.liquidity = rate == null ? { amount: liquidityUsd, currency: "usd" } : { amount: liquidityUsd * rate, currency: vs };
  const liq = out.liquidity;
  // One page holds 20 pools. A big coin has more, so its total is then a floor, not the total.
  const inPools = ps.length >= 20 ? "in its 20 busiest pools" : "in its pools";
  const days = out.poolAgeHours == null ? null : out.poolAgeHours / 24;

  // A coin CoinGecko lists, with deep pools that have traded for a month or more (USDC, SOL, JUP,
  // SKR): its issuer keeping mint or freeze rights is how stablecoins and project tokens work,
  // not a sign of a rug. What matters with these is who is pushing you to buy.
  const established = a.coingecko_coin_id != null && liquidityUsd >= 250_000 && days != null && days >= 30 && !yes(a.is_honeypot);

  // A token CoinGecko doesn't list that wears a listed coin's ticker ($SKR, $JUP, $BONK) is
  // the oldest trick in a pump group: check which coin the ticker belongs to, and where it lives.
  const copies = a.coingecko_coin_id ? null : await copiedCoin(cg, a.symbol, mint);
  if (copies) out.copies = copies;

  const s: Signal[] = [];
  const dangers: string[] = [];
  const cautions: string[] = [];
  const danger = (text: string, why: string) => { s.push({ level: "danger", text }); dangers.push(why); };
  const caution = (text: string, why: string) => { s.push({ level: "caution", text }); cautions.push(why); };

  if (copies?.mint) {
    danger(
      `It isn't the real $${copies.symbol} (${copies.name}). CoinGecko lists $${copies.symbol} on Solana at ${short(copies.mint)}, a different address.`,
      `isn't the real $${copies.symbol}: that one is at ${short(copies.mint)}`,
    );
  } else if (copies) {
    caution(
      `It uses the ticker of ${copies.name} ($${copies.symbol}), which CoinGecko lists, but CoinGecko doesn't list this token as that coin.`,
      `borrows the ticker of ${copies.name}`,
    );
  }
  if (yes(a.is_honeypot)) danger("CoinGecko flags it as a honeypot: you can buy it but not sell it.", "is flagged as a honeypot");
  if (out.mintAuthority) {
    if (established) s.push({ level: "caution", text: "Its issuer can still mint more, as with most stablecoins and project tokens." });
    else danger("Its creator can still make more of it, which can push your share toward nothing.", "can still be minted by its creator");
  }
  if (out.freezeAuthority) {
    if (established) s.push({ level: "caution", text: /^(USDC|USDT)$/i.test(symbol ?? "") ? "Its issuer can freeze tokens, as most dollar coins' issuers can." : "Its issuer can freeze tokens, as USDC and USDT can." });
    else danger("Its creator can freeze your tokens, so you might not be able to sell.", "can be frozen by its creator");
  }
  if (out.poolAgeHours != null) {
    if (out.poolAgeHours < 24) danger(`It started trading ${age(out.poolAgeHours)} ago.`, `is ${age(out.poolAgeHours)} old`);
    else if (out.poolAgeHours < 24 * 7) caution(`It started trading ${age(out.poolAgeHours)} ago.`, `started trading only ${age(out.poolAgeHours)} ago`);
    // CoinGecko returns a token's 20 busiest pools. A big coin has older, quieter ones, so then
    // the age is a floor.
    else s.push({ level: "good", text: ps.length >= 20 ? `Its 20 busiest pools have traded for ${age(out.poolAgeHours)} or more.` : `Its oldest trading pool opened ${age(out.poolAgeHours)} ago.` });
  }
  if (liquidityUsd < 10_000) danger(`Only ${money(liq.amount, liq.currency)} sits ${inPools}. A few sellers would crash the price.`, `has ${money(liq.amount, liq.currency)} ${inPools}`);
  else if (liquidityUsd < 100_000) caution(`${money(liq.amount, liq.currency)} sits ${inPools}, which is thin.`, `has only ${money(liq.amount, liq.currency)} ${inPools}`);
  else s.push({ level: "good", text: `${money(liq.amount, liq.currency)} sits ${inPools}.` });
  // For coins CoinGecko lists, the largest wallets are mostly exchanges and pools.
  if (out.top10Pct != null && !a.coingecko_coin_id) {
    const pct = out.top10Pct.toFixed(0);
    if (out.top10Pct >= 50) danger(`The 10 largest wallets hold ${pct}% of it, and can sell on you.`, `has ${pct}% in 10 wallets`);
    else if (out.top10Pct >= 30) caution(`The 10 largest wallets hold ${pct}% of it.`, `has ${pct}% in 10 wallets`);
  }
  const dev = num(a.developer_holding_percentage);
  if (dev != null && dev >= 10) {
    if (dev >= 25) danger(`Its creator still holds ${dev.toFixed(0)}%.`, `is ${dev.toFixed(0)}% held by its creator`);
    else caution(`Its creator still holds ${dev.toFixed(0)}%.`, `is ${dev.toFixed(0)}% held by its creator`);
  }
  if (out.holders != null && out.holders < 500) caution(`Only ${out.holders.toLocaleString("en-US")} wallets hold it.`, `has only ${out.holders.toLocaleString("en-US")} holders`);
  // The last day of trading, from the same pools: fake volume, a rush for the exit, or a pump.
  const own = ps.filter((p) => [p.relationships?.base_token?.data?.id, p.relationships?.quote_token?.data?.id].includes(`solana_${mint}`));
  const day = (own.length ? own : ps).map((p) => p.attributes.transactions?.h24 ?? {});
  // A coin younger than a day has no "last day" to speak of: its trades are since it started.
  const newborn = out.poolAgeHours != null && out.poolAgeHours < 24;
  const span = newborn ? "since it started trading" : "in the last day";
  const buys = day.reduce((n, d) => n + (d.buys ?? 0), 0);
  const sells = day.reduce((n, d) => n + (d.sells ?? 0), 0);
  const traders = day.every((d) => d.unique_traders != null) ? day.reduce((n, d) => n + (d.unique_traders ?? 0), 0) : null;
  if (!established && traders != null && traders > 0 && traders < 50 && buys + sells >= 100 && buys + sells >= traders * 5) {
    caution(`Only ${traders} wallets made ${(buys + sells).toLocaleString("en-US")} trades ${span}. That looks like a few wallets trading with each other to fake interest.`,
      `has ${(buys + sells).toLocaleString("en-US")} trades ${newborn ? "since it started" : "today"} from only ${traders} wallets`);
  }
  // Counted in wallets, not trades: on a big coin, bots make most of the trades.
  const sellers = day.reduce((n, d) => n + (d.sellers ?? 0), 0);
  const buyers = day.reduce((n, d) => n + (d.buyers ?? 0), 0);
  if (!established && sellers >= 20 && sellers > buyers * 2) {
    caution(`${sellers.toLocaleString("en-US")} wallets sold it ${span} and ${buyers.toLocaleString("en-US")} bought: holders are getting out.`, `is being sold off (${sellers} sellers to ${buyers} buyers ${newborn ? "since it started" : "today"})`);
  }
  const move = num((own[0] ?? ps[0])?.attributes.price_change_percentage?.h24);
  if (move != null && move >= 200) {
    caution(`It's up ${move.toFixed(0)}% ${span}. Coins that get pushed often spike right before the people pushing them sell.`, `is up ${move.toFixed(0)}% ${newborn ? "since it started" : "in a day"}`);
  } else if (move != null && move <= -50) {
    caution(`It fell ${Math.abs(move).toFixed(0)}% ${span}.`, `fell ${Math.abs(move).toFixed(0)}% ${newborn ? "since it started" : "in a day"}`);
  }
  if (a.coingecko_coin_id) s.push({ level: "good", text: "CoinGecko lists it as a coin, beyond its trading pools." });
  out.signals = s.sort((x, y) => ["danger", "caution", "good"].indexOf(x.level) - ["danger", "caution", "good"].indexOf(y.level));

  if (dangers.length) {
    out.verdict = "risky";
    out.headline = `Risky: ${label} ${list(dangers.slice(0, 3))}.`;
  } else if (cautions.length) {
    out.verdict = "caution";
    out.headline = `Careful: ${label} ${list(cautions.slice(0, 2))}. Don't buy it because someone is rushing you.`;
  } else {
    out.verdict = "established";
    // A pool's age says little about a coin CoinGecko lists (USDC is older than any pool), so
    // it's only quoted for tokens CoinGecko doesn't list.
    const traded = out.poolAgeHours == null || a.coingecko_coin_id ? "" : `, its oldest pool opened ${age(out.poolAgeHours)} ago,`;
    out.headline = `${label} is ${a.coingecko_coin_id ? "a coin CoinGecko lists" : "an established token"}${traded} and has ${money(liq.amount, liq.currency)} ${inPools}. Real coins get pushed in scams too: nobody honest rushes you to buy.`;
  }
  return out;
}

/**
 * The listed coin whose ticker [symbol] borrows: an exact ticker match among CoinGecko's ranked
 * coins, with its Solana address when it has one. Null when the ticker is nobody's, or is this
 * very token's. Any lookup failure means no answer, never a false alarm.
 */
async function copiedCoin(cg: CoinGecko, symbol: string | null, mint: string) {
  const sym = symbol?.trim().replace(/^\$/, "");
  if (!sym || sym.length < 2 || sym.length > 12) return null;
  try {
    const res = await cg.get<{ coins?: { id: string; name: string; symbol: string; market_cap_rank: number | null }[] }>("/search", { query: sym }, 3600);
    const coin = (res.coins ?? [])
      .filter((c) => c.symbol.toLowerCase() === sym.toLowerCase() && c.market_cap_rank != null && c.market_cap_rank <= 1500)
      .sort((x, y) => x.market_cap_rank! - y.market_cap_rank!)[0];
    if (!coin) return null;
    const detail = await cg.get<{ platforms?: Record<string, string | null> }>(
      `/coins/${encodeURIComponent(coin.id)}`,
      { localization: "false", tickers: "false", market_data: "false", community_data: "false", developer_data: "false" },
      24 * 3600,
    );
    const real = detail.platforms?.solana || null;
    if (real === mint) return null;
    return { id: coin.id, name: coin.name, symbol: coin.symbol.toUpperCase(), mint: real };
  } catch {
    return null;
  }
}

function short(a: string) {
  return `${a.slice(0, 4)}…${a.slice(-4)}`;
}

/** "a, b and c" */
function list(xs: string[]): string {
  return xs.length <= 1 ? (xs[0] ?? "") : `${xs.slice(0, -1).join(", ")} and ${xs[xs.length - 1]}`;
}

/** The token's own price: in a SOL/USDC pool, USDC is the quote side. */
function priceOf(ps: Pool[], mint: string): number | null {
  for (const p of ps) {
    if (p.relationships?.base_token?.data?.id === `solana_${mint}`) return num(p.attributes.base_token_price_usd);
    if (p.relationships?.quote_token?.data?.id === `solana_${mint}`) return num(p.attributes.quote_token_price_usd);
  }
  return ps[0] ? num(ps[0].attributes.base_token_price_usd) : null;
}

/** "BONK / SOL" names the base token first. */
function poolSymbol(p: Pool, mint: string): string | null {
  const [base, quote] = p.attributes.name.split(" / ");
  if (p.relationships?.quote_token?.data?.id === `solana_${mint}`) return quote?.trim() || null;
  return base?.trim() || null;
}
