import type { CoinGecko } from "./coingecko.js";
import { resolveAsset } from "./claims.js";

/**
 * A coin offered in a chat at a price of the seller's choosing: an "OTC deal", a "presale", a
 * "discount". Checked against the price CoinGecko sees right now. Anyone with real coins can sell
 * them on an exchange at that price, so an offer far below it is bait: the buyer sends SOL or USDT
 * and nothing comes back. A "presale" for a coin no market lists is the same trick.
 */
export interface OfferResult {
  verdict: "below_market" | "unlisted" | "market";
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
  headline: string;
}

/** An offer this far under the live price can't be a real seller. */
export const BELOW_MARKET = 0.7;

export function usd(p: number): string {
  if (p >= 1) return "$" + p.toLocaleString("en-US", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return "$" + Number(p.toPrecision(3)).toString();
}

export async function checkOffer(cg: CoinGecko, asset: string, quotedUsd: number, currency = "usd"): Promise<OfferResult> {
  const vs = currency.toLowerCase();
  const name = asset.replace(/^\$/, "").trim();
  const coin = await resolveAsset(cg, name);
  if (!coin) {
    return {
      verdict: "unlisted",
      asset: name,
      quotedUsd,
      currency: vs,
      headline: `Risky: CoinGecko lists no coin called ${name.toUpperCase()}. A presale or OTC deal for a coin no market lists is how these scams collect SOL.`,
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
  if (ratio > BELOW_MARKET) {
    return {
      verdict: "market", asset: name, coin: info, quotedUsd, liveUsd, live, currency: vs,
      headline: `$${info.symbol} trades at ${usd(liveUsd)} on CoinGecko, close to the ${usd(quotedUsd)} in the message.`,
    };
  }
  const belowPct = Math.round((1 - ratio) * 100);
  return {
    verdict: "below_market", asset: name, coin: info, quotedUsd, liveUsd, live, currency: vs, belowPct,
    headline:
      `Risky: This offer is ${belowPct}% under CoinGecko's price for $${info.symbol}: ${usd(quotedUsd)} against ${usd(liveUsd)}. ` +
      `Anyone holding real $${info.symbol} could sell it for more on an exchange, so a deal like this takes your SOL and sends nothing.`,
  };
}
