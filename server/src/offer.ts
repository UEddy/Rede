import type { CoinGecko } from "./coingecko.js";
import type { SearchCoin } from "./claims.js";

/**
 * A coin offered in a chat at a price of the seller's choosing: an "OTC deal", a "presale", a
 * "discount". Checked against the price CoinGecko sees right now. Anyone with real coins can sell
 * them on an exchange at that price, so an offer far below it is bait: the buyer sends SOL or USDT
 * and nothing comes back. A "presale" for a coin no market lists is the same trick.
 */
export interface OfferResult {
  /**
   * below_market, above_market, unlisted: bait. off_market: noticeably off the price, worth a
   * second look. unverified: several small coins share the ticker, so there's no one price to
   * compare with. market: close to CoinGecko's price.
   */
  verdict: "below_market" | "above_market" | "unlisted" | "unverified" | "off_market" | "market";
  asset: string;
  coin?: { id: string; name: string; symbol: string };
  /** The price the message asks, in USD. */
  quotedUsd: number;
  liveUsd?: number;
  /** The live price in [currency]. */
  live?: number;
  currency: string;
  /** How far below the live price the offer is, 0 to 100. */
  belowPct?: number;
  /** The asked price over the live price, when it's above. */
  times?: number;
  headline: string;
}

/** An offer this far under the live price can't be a real seller. */
export const BELOW_MARKET = 0.8;
/** Paying this much over the live price only makes sense if the "presale" isn't real. */
export const ABOVE_MARKET = 1.25;
/** Within this of the live price, an offer reads as the market price. */
export const NEAR_MARKET = 0.1;
/** Dollar coins hold within a cent or two; one sold 5% under is not a bargain, it's bait. */
export const STABLE_BELOW = 0.05;
const STABLECOINS = new Set(["usdt", "usdc", "pyusd", "dai", "usds", "usde", "fdusd", "tusd", "usdp", "usdg"]);
/** A ticker shared by several coins is only trusted when the top one ranks at least this high. */
const KNOWN_RANK = 500;

/** A dollar price as people write it: $1,446.20, $0.90, $0.0083, $0.0000001. Never "1e-7". */
export function usd(p: number): string {
  if (p >= 1) return "$" + p.toLocaleString("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  if (!(p > 0)) return "$0.00";
  // Three significant figures below a dollar, written out in full.
  const places = Math.min(20, Math.max(2, Math.ceil(-Math.log10(p)) + 2));
  const fixed = p.toFixed(places).replace(/0+$/, "");
  const [whole, frac = ""] = fixed.split(".");
  return "$" + whole + "." + frac.padEnd(2, "0");
}

export async function checkOffer(cg: CoinGecko, asset: string, quotedUsd: number, currency = "usd"): Promise<OfferResult> {
  const vs = currency.toLowerCase();
  const name = asset.replace(/^\$/, "").trim();
  const res = await cg.get<{ coins: SearchCoin[] }>("/search", { query: name }, 3600);
  const lower = name.toLowerCase();
  const rank = (c: SearchCoin) => c.market_cap_rank ?? Number.MAX_SAFE_INTEGER;
  // "solana" must find Solana, not an obscure coin whose ticker happens to be SOLANA.
  const exact = (res.coins ?? [])
    .filter((c) => c.symbol.toLowerCase() === lower || c.name.toLowerCase() === lower || c.id === lower)
    .sort((x, y) => rank(x) - rank(y));
  const coin = exact[0];
  if (!coin) {
    return {
      verdict: "unlisted",
      asset: name,
      quotedUsd,
      currency: vs,
      headline: `Risky: CoinGecko lists no coin called ${name.toUpperCase()}. A presale or OTC deal for a coin no market lists is how these scams take people's money.`,
    };
  }
  const sameTicker = exact.filter((c) => c.symbol.toLowerCase() === lower).length;
  if (sameTicker > 1 && rank(coin) > KNOWN_RANK) {
    return {
      verdict: "unverified",
      asset: name,
      quotedUsd,
      currency: vs,
      headline: `${sameTicker} coins on CoinGecko are called $${name.toUpperCase()}, so there's no one price to check this against. Ask for the coin's contract address and check that before you buy.`,
    };
  }
  const info = { id: coin.id, name: coin.name, symbol: coin.symbol.toUpperCase() };
  const sp = await cg.get<Record<string, Record<string, number>>>(
    "/simple/price",
    { ids: coin.id, vs_currencies: vs === "usd" ? "usd" : `usd,${vs}` },
    60,
  );
  const liveUsd = sp[coin.id]?.usd;
  if (!liveUsd || !(liveUsd > 0)) {
    return { verdict: "market", asset: name, coin: info, quotedUsd, currency: vs, headline: `CoinGecko has no live price for $${info.symbol} right now.` };
  }
  const live = sp[coin.id]?.[vs] ?? (vs === "usd" ? liveUsd : undefined);
  const ratio = quotedUsd / liveUsd;
  const base = { asset: name, coin: info, quotedUsd, liveUsd, live, currency: vs };
  const belowPct = Math.round((1 - ratio) * 100);
  const stable = STABLECOINS.has(coin.symbol.toLowerCase());
  // Compare the rounded figure the user reads, so "20% under" is never shown as merely off the price.
  if (belowPct >= Math.round((1 - BELOW_MARKET) * 100) || (stable && 1 - ratio > STABLE_BELOW)) {
    return {
      ...base, verdict: "below_market", belowPct,
      headline:
        `Risky: This offer is ${belowPct}% under CoinGecko's price for $${info.symbol}: ${usd(quotedUsd)} against ${usd(liveUsd)}. ` +
        (stable
          ? `$${info.symbol} is a dollar coin: anyone holding it can swap it for a dollar on any exchange, so a discount like this takes your payment and sends nothing.`
          : `Anyone holding real $${info.symbol} could sell it for more on an exchange, so a deal like this takes your payment and sends nothing.`),
    };
  }
  if (ratio > ABOVE_MARKET) {
    const times = Math.round(ratio * 10) / 10;
    return {
      ...base, verdict: "above_market", times,
      headline:
        `Risky: This asks ${times}× CoinGecko's price for $${info.symbol}: ${usd(quotedUsd)} against ${usd(liveUsd)}. ` +
        `Real $${info.symbol} sells for less on any exchange. A "presale" or "private round" at a markup is how these scams take people's money.`,
    };
  }
  if (Math.abs(ratio - 1) <= NEAR_MARKET) {
    return { ...base, verdict: "market", headline: `$${info.symbol} trades at ${usd(liveUsd)} on CoinGecko, close to the ${usd(quotedUsd)} in the message.` };
  }
  const pct = Math.round(Math.abs(ratio - 1) * 100);
  return {
    ...base, verdict: "off_market",
    headline: `$${info.symbol} trades at ${usd(liveUsd)} on CoinGecko. The message asks ${usd(quotedUsd)}, ${pct}% ${ratio < 1 ? "under" : "over"} that. Buy on an exchange instead of from a person.`,
  };
}
