import type { CoinGecko } from "./coingecko.js";

/**
 * One thing a screenshot claims, already extracted on the phone (the screenshot itself never
 * leaves the device). Example: "SOL $312.40 on 2026-12-02" or "BTC +38% this week".
 */
export interface Claim {
  asset: string;
  /** Price shown on the screen. */
  price?: number;
  /** Currency of `price`, lower case ISO code. Default usd. */
  currency?: string;
  /** Day the price was shown for, YYYY-MM-DD. Defaults to "recently" (last 7 days). */
  date?: string;
  /** Price move the screen implies, in percent (already divided by any leverage). */
  gainPct?: number;
  /** Leverage shown next to the gain ("20x"), so the answer can quote the screen as it was. */
  leverage?: number;
  /** "long" or "short" when the screen says which. Unknown: both are allowed for. */
  side?: "long" | "short";
  /** Start of the period the gain is for, YYYY-MM-DD. Default 30 days before the end. With a
   * price and no date: the price may be from any day since then. With a gain and a date, the
   * gain is read as ending on that date. */
  since?: string;
}

export interface SearchCoin {
  id: string;
  name: string;
  symbol: string;
  market_cap_rank: number | null;
  thumb?: string;
}

export interface ClaimResult {
  claim: Claim;
  verdict: "consistent" | "fake_price" | "inflated_gain" | "unknown_asset" | "no_data";
  headline: string;
  coin?: { id: string; name: string; symbol: string; thumb?: string };
  real?: { low: number; high: number; currency: string; from: string; to: string; changePct?: number };
}

const DAY = 86_400_000;
const PRICE_TOLERANCE = 0.03;
/** Windows that start this recently use market_chart, which gives hourly prices up to 90 days. */
const RECENT_DAYS = 85;

export async function resolveAsset(cg: CoinGecko, asset: string): Promise<SearchCoin | null> {
  const q = asset.trim().replace(/^\$/, "");
  if (!q) return null;
  const res = await cg.get<{ coins: SearchCoin[] }>("/search", { query: q }, 3600);
  const coins = res.coins ?? [];
  const rank = (c: SearchCoin) => c.market_cap_rank ?? Number.MAX_SAFE_INTEGER;
  const lower = q.toLowerCase();
  // "solana" must find Solana, not an obscure coin whose ticker happens to be SOLANA.
  const exact = coins
    .filter((c) => c.symbol.toLowerCase() === lower || c.name.toLowerCase() === lower || c.id === lower)
    .sort((a, b) => rank(a) - rank(b));
  return exact[0] ?? null;
}

function isoDay(t: number): string {
  return new Date(t).toISOString().slice(0, 10);
}

function fmt(n: number, currency: string): string {
  const digits = n >= 10 ? 2 : n >= 1 ? 4 : 8;
  // Dollars read as "$182.40", like the screenshots they're checked against; other currencies keep their code.
  if (currency.toLowerCase() === "usd") return `$${n.toLocaleString("en-US", { minimumFractionDigits: n >= 1 ? 2 : 0, maximumFractionDigits: digits })}`;
  return `${n.toLocaleString("en-US", { maximumFractionDigits: digits })} ${currency.toUpperCase()}`;
}

function shown(claim: Claim): string {
  const lev = claim.leverage && claim.leverage > 1 ? claim.leverage : null;
  const sym = claim.asset.toUpperCase();
  const side = claim.side === "short" ? " short" : claim.side === "long" ? " long" : "";
  if (!lev) return `The screen shows +${claim.gainPct!.toFixed(0)}%${side ? ` on a${side}` : ""}`;
  const move = claim.side === "short" ? "fall" : "rise";
  return `The screen shows +${(claim.gainPct! * lev).toFixed(0)}% at ${lev}x${side}, which needs ${sym} to ${move} ${claim.gainPct!.toFixed(1)}%`;
}

/**
 * The most a trade could have made in the window, before leverage: buying at a low and selling
 * at a later high (long), or selling at a high and buying back at a later low (short). Comparing
 * with this rather than the window's start-to-end move means a lucky but real trade is never
 * called made up.
 */
export function bestMoves(prices: number[]): { long: number; short: number } {
  let low = Infinity, high = -Infinity, long = 0, short = 0;
  for (const p of prices) {
    low = Math.min(low, p);
    high = Math.max(high, p);
    long = Math.max(long, (p / low - 1) * 100);
    short = Math.max(short, (1 - p / high) * 100);
  }
  return { long, short };
}

export async function checkClaim(cg: CoinGecko, claim: Claim, now = Date.now()): Promise<ClaimResult> {
  const currency = (claim.currency ?? "usd").toLowerCase();
  const coin = await resolveAsset(cg, claim.asset);
  if (!coin) {
    return {
      claim,
      verdict: "unknown_asset",
      headline: `CoinGecko has no coin called "${claim.asset}". Scam platforms often invent their own coins.`,
    };
  }
  const coinInfo = { id: coin.id, name: coin.name, symbol: coin.symbol, thumb: coin.thumb };

  // Window to look at.
  let from: number;
  let to: number;
  if (claim.gainPct != null) {
    // A gain on a dated screen ends on that date, not today.
    to = claim.date ? Math.min(now, Date.parse(claim.date) + DAY) : now;
    from = claim.since ? Date.parse(claim.since) : to - 30 * DAY;
  } else if (claim.date) {
    from = Date.parse(claim.date);
    to = from + DAY;
  } else if (claim.since) {
    // An entry price with no date: it could have traded any time since then.
    from = Date.parse(claim.since);
    to = now;
  } else {
    from = now - 7 * DAY;
    to = now;
  }
  const dated = claim.date ? Date.parse(claim.date) : NaN;
  if (!Number.isNaN(dated) && dated > now + DAY) {
    // OCR can misread a year, so this asks for a second look rather than calling it fake.
    return {
      claim, coin: coinInfo, verdict: "no_data",
      headline: `The screen is dated ${new Date(dated).toISOString().slice(0, 10)}, which hasn't happened yet. A real trade record can't come from the future, so check the date on the screen.`,
    };
  }
  if (Number.isNaN(from) || Number.isNaN(to) || from > now || from >= to) {
    return { claim, coin: coinInfo, verdict: "no_data", headline: "The date on the screen couldn't be read." };
  }
  let chart: { prices?: [number, number][] };
  if (now - from <= RECENT_DAYS * DAY) {
    const days = Math.max(1, Math.ceil((now - from) / DAY) + 1);
    chart = await cg.get(`/coins/${encodeURIComponent(coin.id)}/market_chart`, { vs_currency: currency, days }, days <= 2 ? 120 : 900);
  } else {
    // Older windows: ask for that window alone. market_chart counts back from today, stops at
    // 365 days, and past 90 days gives one price a day, which can miss the day's real high.
    // The range endpoint gives hourly prices for any window up to 90 days long.
    chart = await cg.get(
      `/coins/${encodeURIComponent(coin.id)}/market_chart/range`,
      { vs_currency: currency, from: Math.floor((from - DAY) / 1000), to: Math.ceil(Math.min(now, to + DAY) / 1000) },
      24 * 3600,
    );
  }
  const points = (chart.prices ?? []).filter(([t]) => t >= from - DAY / 24 && t <= to + DAY / 24);
  if (points.length === 0) {
    return { claim, coin: coinInfo, verdict: "no_data", headline: "CoinGecko has no prices for that period." };
  }
  const values = points.map(([, p]) => p);
  const low = Math.min(...values);
  const high = Math.max(...values);
  const first = points[0][1];
  const last = points[points.length - 1][1];
  const changePct = ((last - first) / first) * 100;
  // The points start up to an hour early for tolerance; report the period that was asked about.
  const real = { low, high, currency, from: isoDay(Math.max(points[0][0], from)), to: isoDay(Math.min(points[points.length - 1][0], to - 1)), changePct };

  if (claim.price != null) {
    if (claim.price > high * (1 + PRICE_TOLERANCE) || claim.price < low * (1 - PRICE_TOLERANCE)) {
      // Above the range, "3 times the real price" reads faster than "201% over". Below it,
      // "times below" means nothing, so give the percentage under the lowest real price.
      const ratio = claim.price / high;
      const times = ratio < 10 ? ratio.toFixed(1).replace(/\.0$/, "") : ratio.toFixed(0);
      const under = Math.max(1, Math.round((1 - claim.price / low) * 100));
      const gap = claim.price > high ? `${times} times the real price` : `${under}% under the lowest real price`;
      return {
        claim,
        coin: coinInfo,
        real,
        verdict: "fake_price",
        headline: !claim.date && claim.since
          ? `${coin.symbol.toUpperCase()} hasn't traded at ${fmt(claim.price, currency)} since ${real.from}: the range was ${fmt(low, currency)} to ${fmt(high, currency)}, so the screen shows ${gap}. If it shows an older date, check it with that date.`
          : `${coin.symbol.toUpperCase()} never traded at ${fmt(claim.price, currency)} in that period. The real range was ${fmt(low, currency)} to ${fmt(high, currency)}, so the screen shows ${gap}.`,
      };
    }
  }

  if (claim.gainPct != null) {
    const moves = bestMoves(points.map(([, p]) => p));
    const best = claim.side === "long" ? moves.long : claim.side === "short" ? moves.short : Math.max(moves.long, moves.short);
    if (claim.gainPct - best > 15 && claim.gainPct > best * 1.5) {
      const sym = coin.symbol.toUpperCase();
      const when = to < now - DAY ? `from ${real.from} to ${real.to}` : `since ${real.from}`;
      const how = claim.side === "short" ? "even shorting at the top and closing at the bottom"
        : claim.side === "long" ? "even buying at the bottom and selling at the top"
        : "even trading at the best moments, up or down";
      return {
        claim,
        coin: coinInfo,
        real,
        verdict: "inflated_gain",
        headline: `${shown(claim)}, but ${how}, ${sym} moved at most ${best.toFixed(1)}% ${when}.`,
      };
    }
  }

  return {
    claim,
    coin: coinInfo,
    real,
    verdict: "consistent",
    headline: `This matches CoinGecko's ${coin.symbol.toUpperCase()} prices. That doesn't make the platform real: check the website too.`,
  };
}
