import { CoinGeckoError, type CoinGecko } from "./coingecko.js";

const BASE58_ADDRESS = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;

export function isSolanaAddress(s: string): boolean {
  return BASE58_ADDRESS.test(s.trim());
}

/** `GET /onchain/networks/solana/tokens/{address}/info` → data.attributes (fields we use). */
interface GtTokenInfo {
  address: string;
  name: string;
  symbol: string;
  decimals: number;
  image_url?: string | null;
  coingecko_coin_id: string | null;
  gt_score: number | null;
  gt_score_details?: Record<string, number> | null;
  gt_verified?: boolean;
  holders?: {
    count: number | null;
    distribution_percentage: Record<string, string> | null;
  } | null;
  mint_authority?: string | null;
  freeze_authority?: string | null;
  is_honeypot?: string | null;
  developer_holding_percentage?: string | null;
}

/** `GET /onchain/networks/solana/tokens/{address}/pools` → data[].attributes (fields we use). */
interface GtPool {
  attributes: {
    address: string;
    name: string;
    pool_created_at: string | null;
    reserve_in_usd: string | null;
    volume_usd?: { h24?: string | null } | null;
    base_token_price_usd?: string | null;
  };
  relationships?: {
    base_token?: { data?: { id: string } };
    dex?: { data?: { id: string } };
  };
}

/** `GET /onchain/networks/solana/tokens/{address}/top_holders` (Pro plans). */
interface GtTopHolders {
  data?: { attributes?: { holders?: { address: string; label?: string | null; percentage: string }[] } };
}

interface SearchCoin {
  id: string;
  name: string;
  symbol: string;
  market_cap_rank: number | null;
  thumb?: string;
}

export type Severity = "danger" | "warning" | "ok";

export interface Signal {
  id: string;
  severity: Severity;
  text: string;
}

export interface TokenResult {
  query: string;
  verdict: "listed" | "impostor" | "high_risk" | "caution" | "not_found";
  headline: string;
  token?: {
    address: string;
    name: string;
    symbol: string;
    image?: string | null;
    coingeckoId: string | null;
    gtScore: number | null;
    holders: number | null;
    top10Pct: number | null;
    liquidityUsd: number | null;
    volume24hUsd: number | null;
    priceUsd: number | null;
    oldestPoolDays: number | null;
  };
  /** The real token when the one checked borrows a listed coin's name or symbol. */
  real?: { id: string; name: string; symbol: string; address: string; thumb?: string };
  /** Other listed tokens that matched a name search. */
  matches?: { id: string; name: string; symbol: string; address: string | null; rank: number | null }[];
  signals: Signal[];
}

const DAY = 86_400_000;

function num(s: string | number | null | undefined): number | null {
  if (s == null || s === "") return null;
  const n = typeof s === "number" ? s : Number(s);
  return Number.isFinite(n) ? n : null;
}

/** The Solana mint CoinGecko lists for a coin id, or null if the coin is not on Solana. */
export async function solanaMintFor(cg: CoinGecko, coinId: string): Promise<string | null> {
  const coin = await cg.get<{ platforms?: Record<string, string | null> }>(
    `/coins/${encodeURIComponent(coinId)}`,
    {
      localization: "false",
      tickers: "false",
      market_data: "false",
      community_data: "false",
      developer_data: "false",
      sparkline: "false",
    },
    24 * 3600,
  );
  const mint = coin.platforms?.solana;
  return mint && isSolanaAddress(mint) ? mint : null;
}

async function search(cg: CoinGecko, q: string): Promise<SearchCoin[]> {
  const res = await cg.get<{ coins?: SearchCoin[] }>("/search", { query: q }, 3600);
  return res.coins ?? [];
}

/** Listed coins (by market cap) whose symbol or name equals `q`, best ranked first. */
function exactMatches(coins: SearchCoin[], q: string): SearchCoin[] {
  const lower = q.toLowerCase();
  const rank = (c: SearchCoin) => c.market_cap_rank ?? Number.MAX_SAFE_INTEGER;
  return coins
    .filter((c) => c.symbol.toLowerCase() === lower || c.name.toLowerCase() === lower)
    .sort((a, b) => rank(a) - rank(b));
}

/**
 * Checks a token someone is pushing. Accepts a Solana mint address or a name/symbol.
 * A name is resolved through CoinGecko to the real mint first, so the user sees the real token.
 */
export async function checkToken(cg: CoinGecko, rawQuery: string, now = Date.now()): Promise<TokenResult> {
  const query = rawQuery.trim().replace(/^\$/, "");
  if (!query) {
    return { query: rawQuery, verdict: "not_found", headline: "Type a token name or paste its address.", signals: [] };
  }

  let address: string | null = isSolanaAddress(query) ? query : null;
  let matches: TokenResult["matches"];

  if (!address) {
    const found = exactMatches(await search(cg, query), query).slice(0, 3);
    if (found.length === 0) {
      return {
        query,
        verdict: "not_found",
        headline: `CoinGecko doesn't list a coin called "${query}". If someone is pushing it, ask for the address and check again.`,
        signals: [],
      };
    }
    matches = [];
    for (const c of found) {
      const mint = await solanaMintFor(cg, c.id).catch(() => null);
      matches.push({ id: c.id, name: c.name, symbol: c.symbol, address: mint, rank: c.market_cap_rank });
    }
    address = matches.find((m) => m.address)?.address ?? null;
    if (!address) {
      const top = matches[0];
      return {
        query,
        verdict: "listed",
        headline: `${top.name} (${top.symbol.toUpperCase()}) is listed on CoinGecko, but not as a Solana token. A "Solana version" offered to you is not the real one.`,
        matches,
        signals: [],
      };
    }
  }

  let info: GtTokenInfo;
  try {
    const res = await cg.get<{ data: { attributes: GtTokenInfo } }>(
      `/onchain/networks/solana/tokens/${address}/info`,
      {},
      600,
    );
    info = res.data.attributes;
  } catch (e) {
    if (e instanceof CoinGeckoError && e.status === 404) {
      return {
        query,
        verdict: "not_found",
        headline: "No trading activity found for this address. You couldn't sell this token even if you bought it.",
        signals: [{ id: "no_market", severity: "danger", text: "Not traded on any Solana exchange CoinGecko tracks." }],
      };
    }
    throw e;
  }

  const pools = await cg
    .get<{ data: GtPool[] }>(`/onchain/networks/solana/tokens/${address}/pools`, { page: 1 }, 300)
    .then((r) => r.data ?? [])
    .catch(() => [] as GtPool[]);

  // Liquidity and volume summed over the pools returned (top pools by liquidity).
  let liquidityUsd: number | null = null;
  let volume24hUsd: number | null = null;
  let oldest: number | null = null;
  let priceUsd: number | null = null;
  for (const p of pools) {
    const a = p.attributes;
    const r = num(a.reserve_in_usd);
    if (r != null) liquidityUsd = (liquidityUsd ?? 0) + r;
    const v = num(a.volume_usd?.h24);
    if (v != null) volume24hUsd = (volume24hUsd ?? 0) + v;
    const created = a.pool_created_at ? Date.parse(a.pool_created_at) : NaN;
    if (!Number.isNaN(created)) oldest = oldest == null ? created : Math.min(oldest, created);
    const baseIsToken = p.relationships?.base_token?.data?.id === `solana_${address}`;
    if (priceUsd == null && baseIsToken) priceUsd = num(a.base_token_price_usd);
  }
  const oldestPoolDays = oldest == null ? null : Math.floor((now - oldest) / DAY);
  const top10Pct = num(info.holders?.distribution_percentage?.top_10);

  let topHolders: { address: string; label?: string | null; percentage: string }[] | null = null;
  if (cg.mode === "pro") {
    topHolders = await cg
      .get<GtTopHolders>(`/onchain/networks/solana/tokens/${address}/top_holders`, {}, 600)
      .then((r) => r.data?.attributes?.holders ?? null)
      .catch(() => null);
  }

  const signals: Signal[] = [];
  const yes = (s?: string | null) => s?.toLowerCase() === "yes";

  if (yes(info.is_honeypot)) {
    signals.push({ id: "honeypot", severity: "danger", text: "Flagged as a honeypot: you can buy but not sell." });
  }
  if (yes(info.mint_authority)) {
    signals.push({ id: "mint_authority", severity: "danger", text: "The creator can still print more of this token." });
  }
  if (yes(info.freeze_authority)) {
    signals.push({ id: "freeze_authority", severity: "danger", text: "The creator can freeze your tokens so you can't sell." });
  }
  if (liquidityUsd != null && liquidityUsd < 10_000) {
    signals.push({
      id: "low_liquidity",
      severity: "danger",
      text: `Only $${Math.round(liquidityUsd).toLocaleString("en-US")} of liquidity. Selling even a little would crash the price.`,
    });
  } else if (pools.length === 0) {
    signals.push({ id: "no_pools", severity: "danger", text: "No trading pools found. You may not be able to sell." });
  }
  if (oldestPoolDays != null && oldestPoolDays < 7) {
    signals.push({
      id: "new_token",
      severity: "warning",
      text: oldestPoolDays === 0 ? "Started trading today." : `Started trading ${oldestPoolDays} days ago.`,
    });
  }
  if (top10Pct != null && top10Pct > 50) {
    signals.push({ id: "concentrated", severity: "warning", text: `The top 10 wallets hold ${top10Pct.toFixed(0)}% of the supply.` });
  } else if (topHolders && topHolders.length) {
    const sum = topHolders.slice(0, 10).reduce((s, h) => s + (num(h.percentage) ?? 0), 0);
    if (sum > 50) {
      signals.push({ id: "concentrated", severity: "warning", text: `The top 10 wallets hold ${sum.toFixed(0)}% of the supply.` });
    }
  }
  const dev = num(info.developer_holding_percentage);
  if (dev != null && dev > 10) {
    signals.push({ id: "dev_holding", severity: "warning", text: `The creator still holds ${dev.toFixed(0)}% of the supply.` });
  }
  if (info.gt_score != null && info.gt_score < 30) {
    signals.push({
      id: "low_score",
      severity: "warning",
      text: `GeckoTerminal trust score ${info.gt_score.toFixed(0)}/100.`,
    });
  }

  // Impostor: an unlisted token wearing a listed coin's symbol or name.
  let real: TokenResult["real"];
  if (!info.coingecko_coin_id) {
    const sameSymbol = exactMatches(await search(cg, info.symbol).catch(() => []), info.symbol).filter(
      (c) => c.market_cap_rank != null && c.market_cap_rank <= 1000,
    );
    for (const c of sameSymbol.slice(0, 2)) {
      const mint = await solanaMintFor(cg, c.id).catch(() => null);
      if (mint && mint !== address) {
        real = { id: c.id, name: c.name, symbol: c.symbol, address: mint, thumb: c.thumb };
        break;
      }
    }
    signals.push({ id: "unlisted", severity: "warning", text: "Not listed on CoinGecko." });
  } else {
    signals.push({ id: "listed", severity: "ok", text: "Listed on CoinGecko." });
  }
  if (info.gt_score != null && info.gt_score >= 50) {
    signals.push({ id: "score_ok", severity: "ok", text: `GeckoTerminal trust score ${info.gt_score.toFixed(0)}/100.` });
  }
  if (info.mint_authority?.toLowerCase() === "no" && info.freeze_authority?.toLowerCase() === "no") {
    signals.push({ id: "authorities_ok", severity: "ok", text: "Nobody can print more or freeze your tokens." });
  }

  const token: TokenResult["token"] = {
    address,
    name: info.name,
    symbol: info.symbol,
    image: info.image_url,
    coingeckoId: info.coingecko_coin_id,
    gtScore: info.gt_score,
    holders: info.holders?.count ?? null,
    top10Pct,
    liquidityUsd,
    volume24hUsd,
    priceUsd,
    oldestPoolDays,
  };

  const dangers = signals.filter((s) => s.severity === "danger").length;
  const warnings = signals.filter((s) => s.severity === "warning").length;

  if (real) {
    return {
      query,
      verdict: "impostor",
      headline: `Fake ${real.symbol.toUpperCase()}. This token copies the name of ${real.name}, but the real one has a different address.`,
      token,
      real,
      matches,
      signals: [
        { id: "impostor", severity: "danger", text: `The real ${real.name} address is ${real.address}.` },
        ...signals,
      ],
    };
  }
  if (dangers > 0 || (!info.coingecko_coin_id && warnings >= 3)) {
    return {
      query,
      verdict: "high_risk",
      headline: `High risk. ${dangers + warnings} warning signs on ${info.symbol}.`,
      token,
      matches,
      signals,
    };
  }
  if (!info.coingecko_coin_id || warnings > 0) {
    return {
      query,
      verdict: "caution",
      headline: `Be careful with ${info.symbol}. Check the signs below before you buy.`,
      token,
      matches,
      signals,
    };
  }
  return {
    query,
    verdict: "listed",
    headline: `${info.name} is a real, listed token. That still doesn't mean a stranger's tip is good advice.`,
    token,
    matches,
    signals,
  };
}
