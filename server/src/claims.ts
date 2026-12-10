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
  /** Start of the period the gain is for, YYYY-MM-DD. Default 30 days ago. With a price and no
   * date: the price may be from any day since then. */
  since?: string;
}

interface SearchCoin {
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
  return `${n.toLocaleString("en-US", { maximumFractionDigits: digits })} ${currency.toUpperCase()}`;
}

function shown(claim: Claim): string {
  const lev = claim.leverage && claim.leverage > 1 ? claim.leverage : null;
  const sym = claim.asset.toUpperCase();
  if (!lev) return `The screen shows +${claim.gainPct!.toFixed(0)}%`;
  return `The screen shows +${(claim.gainPct! * lev).toFixed(0)}% at ${lev}x, which needs ${sym} to rise ${claim.gainPct!.toFixed(1)}%`;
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
    from = claim.since ? Date.parse(claim.since) : now - 30 * DAY;
    to = now;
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
  if (Number.isNaN(from) || Number.isNaN(to) || from > now) {
    return { claim, coin: coinInfo, verdict: "no_data", headline: "The date on the screen couldn't be read." };
  }
  const days = Math.min(365, Math.max(1, Math.ceil((now - from) / DAY) + 1));
  const chart = await cg.get<{ prices: [number, number][] }>(
    `/coins/${encodeURIComponent(coin.id)}/market_chart`,
    { vs_currency: currency, days },
    days <= 2 ? 120 : 900,
  );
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
  const real = { low, high, currency, from: isoDay(Math.max(points[0][0], from)), to: isoDay(points[points.length - 1][0]), changePct };

  if (claim.price != null) {
    if (claim.price > high * (1 + PRICE_TOLERANCE) || claim.price < low * (1 - PRICE_TOLERANCE)) {
      const off = claim.price > high ? (claim.price / high - 1) * 100 : (1 - claim.price / low) * 100;
      return {
        claim,
        coin: coinInfo,
        real,
        verdict: "fake_price",
        headline: `${coin.symbol.toUpperCase()} never traded at ${fmt(claim.price, currency)} in that period. The real range was ${fmt(low, currency)} to ${fmt(high, currency)} (${off.toFixed(0)}% off).`,
      };
    }
  }

  if (claim.gainPct != null) {
    const gap = claim.gainPct - changePct;
    if (gap > 15 && claim.gainPct > Math.max(changePct, 0) * 1.5) {
      return {
        claim,
        coin: coinInfo,
        real,
        verdict: "inflated_gain",
        headline: `${shown(claim)}, but ${coin.symbol.toUpperCase()} actually moved ${changePct >= 0 ? "+" : ""}${changePct.toFixed(1)}% since ${real.from}.`,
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
