import type { CoinGecko, FetchLike } from "./coingecko.js";
import { foldHomoglyphs, imitates, parseSite, type LookalikeMatch } from "./domain.js";

/** Shape of one item from CoinGecko `GET /exchanges`. */
export interface CgExchange {
  id: string;
  name: string;
  year_established: number | null;
  country: string | null;
  url: string | null;
  trust_score: number | null;
  trust_score_rank: number | null;
  trade_volume_24h_btc: number | null;
  image?: string;
}

export interface KnownExchange {
  id: string;
  name: string;
  domain: string;
  label: string;
  yearEstablished: number | null;
  country: string | null;
  trustScore: number | null;
  trustRank: number | null;
  image?: string;
}

export interface ExchangeRegistry {
  byDomain: Map<string, KnownExchange>;
  /** Brand labels worth checking imitations against (well-known exchanges only). */
  brands: KnownExchange[];
  count: number;
}

export function buildRegistry(exchanges: CgExchange[]): ExchangeRegistry {
  const byDomain = new Map<string, KnownExchange>();
  for (const e of exchanges) {
    if (!e.url) continue;
    const site = parseSite(e.url);
    if (!site) continue;
    const known: KnownExchange = {
      id: e.id,
      name: e.name,
      domain: site.domain,
      label: site.label,
      yearEstablished: e.year_established,
      country: e.country,
      trustScore: e.trust_score,
      trustRank: e.trust_score_rank,
      image: e.image,
    };
    // Keep the best-ranked exchange when several share a domain.
    const prev = byDomain.get(site.domain);
    if (!prev || (known.trustRank ?? 1e9) < (prev.trustRank ?? 1e9)) byDomain.set(site.domain, known);
  }
  const brands = [...byDomain.values()]
    .filter((k) => (k.trustScore ?? 0) >= 6 && k.label.length >= 4)
    .sort((a, b) => (a.trustRank ?? 1e9) - (b.trustRank ?? 1e9));
  return { byDomain, brands, count: exchanges.length };
}

/** Loads every exchange CoinGecko tracks (paged, 250 per page), cached for a day. */
export async function loadRegistry(cg: CoinGecko): Promise<ExchangeRegistry> {
  const all: CgExchange[] = [];
  for (let page = 1; page <= 10; page++) {
    const batch = await cg.get<CgExchange[]>("/exchanges", { per_page: 250, page }, 24 * 3600);
    all.push(...batch);
    if (batch.length < 250) break;
  }
  return buildRegistry(all);
}

export interface PlatformResult {
  input: string;
  domain: string | null;
  verdict: "known_exchange" | "impersonation" | "not_tracked" | "invalid";
  headline: string;
  exchange?: Omit<KnownExchange, "label">;
  imitates?: { name: string; domain: string; reason: LookalikeMatch["reason"] };
  domainAgeDays?: number | null;
  reasons: string[];
  exchangesTracked: number;
}

/** Days since the domain was registered, from RDAP. Null when the registry does not answer. */
/** RDAP server per top-level domain, from IANA's bootstrap registry (fetched once per worker). */
let rdapServers: Promise<Map<string, string>> | null = null;

async function rdapServer(tld: string, fetchImpl: FetchLike): Promise<string | null> {
  rdapServers ??= fetchImpl("https://data.iana.org/rdap/dns.json")
    .then(async (r) => {
      if (!r.ok) throw new Error(`IANA ${r.status}`);
      const body = (await r.json()) as { services: [string[], string[]][] };
      const map = new Map<string, string>();
      for (const [tlds, urls] of body.services) {
        const url = urls.find((u) => u.startsWith("https://")) ?? urls[0];
        if (url) for (const t of tlds) map.set(t.toLowerCase(), url.endsWith("/") ? url : `${url}/`);
      }
      return map;
    })
    .catch((e) => {
      rdapServers = null; // try again on the next lookup
      throw e;
    });
  try {
    return (await rdapServers).get(tld) ?? null;
  } catch {
    return null;
  }
}

/** For tests: forget the cached IANA registry. */
export function resetRdapCache() {
  rdapServers = null;
}

/**
 * Days since the domain was registered, from the registry's RDAP record. Asks the registry
 * directly (rdap.org's redirect isn't followed from Workers), falling back to rdap.org.
 */
export async function domainAgeDays(domain: string, fetchImpl: FetchLike, now = Date.now()): Promise<number | null> {
  try {
    const tld = domain.split(".").pop()!.toLowerCase();
    const base = await rdapServer(tld, fetchImpl);
    let url = base ? `${base}domain/${encodeURIComponent(domain)}` : `https://rdap.org/domain/${encodeURIComponent(domain)}`;
    let res = await fetchImpl(url, { headers: { accept: "application/rdap+json" }, redirect: "manual" });
    for (let hops = 0; hops < 3 && res.status >= 300 && res.status < 400; hops++) {
      const next = res.headers.get("location");
      if (!next) break;
      url = new URL(next, url).toString();
      res = await fetchImpl(url, { headers: { accept: "application/rdap+json" }, redirect: "manual" });
    }
    if (!res.ok) return null;
    const body = (await res.json()) as { events?: { eventAction: string; eventDate: string }[] };
    const reg = body.events?.find((e) => e.eventAction === "registration");
    if (!reg) return null;
    const t = Date.parse(reg.eventDate);
    if (Number.isNaN(t)) return null;
    return Math.floor((now - t) / 86_400_000);
  } catch {
    return null;
  }
}

export async function checkPlatform(
  raw: string,
  registry: ExchangeRegistry,
  ageLookup: (domain: string) => Promise<number | null>,
): Promise<PlatformResult> {
  const site = parseSite(raw);
  if (!site) {
    return {
      input: raw,
      domain: null,
      verdict: "invalid",
      headline: "That doesn't look like a web address.",
      reasons: [],
      exchangesTracked: registry.count,
    };
  }

  const known = registry.byDomain.get(site.domain);
  if (known) {
    const { label: _label, ...exchange } = known;
    const reasons = [
      `${known.name} is one of ${registry.count.toLocaleString("en-US")} exchanges CoinGecko tracks.`,
    ];
    if (known.trustScore != null) reasons.push(`CoinGecko trust score: ${known.trustScore}/10.`);
    if (known.yearEstablished) reasons.push(`Established in ${known.yearEstablished}.`);
    reasons.push("A real exchange will never call or message you first to ask you to send money.");
    return {
      input: raw,
      domain: site.domain,
      verdict: "known_exchange",
      headline: `This is the real ${known.name} website.`,
      exchange,
      reasons,
      exchangesTracked: registry.count,
    };
  }

  let match: { brand: KnownExchange; m: LookalikeMatch } | null = null;
  // Same name on another domain, e.g. kraken.co-trade.io → label "co-trade"; kraken.app → label "kraken".
  const sameName = registry.brands.find((b) => b.label === site.label);
  if (sameName) match = { brand: sameName, m: { brand: sameName.label, reason: "other-domain", distance: 0 } };
  // Brand put in front of someone else's domain, e.g. binance.account-verify.com.
  if (!match && site.subdomain) {
    const parts = site.subdomain.split(/[.-]/).map(foldHomoglyphs);
    const inSub = registry.brands.find((b) => parts.includes(foldHomoglyphs(b.label)));
    if (inSub) match = { brand: inSub, m: { brand: inSub.label, reason: "brand-in-subdomain", distance: 0 } };
  }
  for (const brand of match ? [] : registry.brands) {
    const m = imitates(site.label, brand.label);
    if (m && (!match || m.distance < match.m.distance)) match = { brand, m };
    if (match?.m.distance === 0) break;
  }

  const age = await ageLookup(site.domain);
  const reasons: string[] = [];
  if (site.punycode) reasons.push("The address uses look-alike characters from another alphabet.");
  if (age != null && age < 180) reasons.push(`The domain was registered ${age} days ago.`);

  if (match) {
    reasons.unshift(
      `It looks like ${match.brand.name} (${match.brand.domain}) but it is a different website.`,
    );
    return {
      input: raw,
      domain: site.domain,
      verdict: "impersonation",
      headline: `Fake: this imitates ${match.brand.name}.`,
      imitates: { name: match.brand.name, domain: match.brand.domain, reason: match.m.reason },
      domainAgeDays: age,
      reasons,
      exchangesTracked: registry.count,
    };
  }

  reasons.unshift(
    `${site.domain} is not one of the ${registry.count.toLocaleString("en-US")} exchanges CoinGecko tracks.`,
  );
  reasons.push("Investment scams use trading sites that look real but aren't listed anywhere.");
  return {
    input: raw,
    domain: site.domain,
    verdict: "not_tracked",
    headline: "Not a known exchange.",
    domainAgeDays: age,
    reasons,
    exchangesTracked: registry.count,
  };
}
