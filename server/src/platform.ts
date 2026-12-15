import type { CoinGecko, FetchLike } from "./coingecko.js";
import { EXCHANGE_ALIASES, KNOWN_APPS, type KnownApp } from "./apps.js";
import { anyBait, brandPlusBait, foldHomoglyphs, hasStrongBait, imitates, ORDINARY_NAMES, parseSite, tickerPlusBait, type LookalikeMatch } from "./domain.js";

/** Tickers scam sites put next to "airdrop" or "claim", and whose name they borrow. */
const TICKER_BRANDS: Record<string, string> = {
  sol: "Solana", skr: "Solana Mobile", jup: "Jupiter", usdc: "Circle", usdt: "Tether", bonk: "Bonk", wif: "dogwifhat",
};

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

/** "io" for gate.io, "co.uk" for coinbase.co.uk. */
function tldOf(domain: string): string {
  return domain.slice(domain.indexOf(".") + 1);
}

/** A name worth checking imitations against: a well-known exchange, wallet or Solana app. */
export interface Brand {
  name: string;
  domain: string;
  label: string;
  /** The year the exchange opened, from CoinGecko: a domain registered before it can't be copying it. */
  founded?: number;
  /** The endings of its real addresses ("app" for phantom.app): phantom-app copies one. */
  tlds: string[];
}

export interface ExchangeRegistry {
  byDomain: Map<string, KnownExchange>;
  apps: Map<string, KnownApp>;
  brands: Brand[];
  count: number;
}

/** True when an exchange's name starts with the site's label: "Jup Lend AMM" for jup.ag. */
const namesSite = (k: KnownExchange) => foldHomoglyphs(k.name.toLowerCase().replace(/[^a-z0-9]/g, "")).startsWith(foldHomoglyphs(k.label));

export function buildRegistry(exchanges: CgExchange[]): ExchangeRegistry {
  const byDomain = new Map<string, KnownExchange>();
  for (const e of exchanges) {
    if (!e.url) continue;
    const site = parseSite(e.url);
    if (!site) continue;
    const known: KnownExchange = {
      id: e.id,
      name: e.name.replace(/\s+/g, " ").trim(),
      domain: site.domain,
      label: site.label,
      yearEstablished: e.year_established,
      country: e.country,
      trustScore: e.trust_score,
      trustRank: e.trust_score_rank,
      image: e.image,
    };
    // Several pools can share one app's domain (Humidifi and Meteora pools under jup.ag).
    // Prefer the one named after the site, then the best ranked.
    const prev = byDomain.get(site.domain);
    const better =
      !prev ||
      (namesSite(known) && !namesSite(prev)) ||
      (namesSite(known) === namesSite(prev) && (known.trustRank ?? 1e9) < (prev.trustRank ?? 1e9));
    if (better) byDomain.set(site.domain, known);
  }
  const byId = new Map([...byDomain.values()].map((k) => [k.id, k]));
  for (const [domain, id] of Object.entries(EXCHANGE_ALIASES)) {
    const k = byId.get(id);
    if (k && !byDomain.has(domain)) byDomain.set(domain, k);
  }
  const apps = new Map<string, KnownApp>();
  for (const a of KNOWN_APPS) for (const d of a.domains) apps.set(d, a);
  const exchangeBrands: Brand[] = [...byDomain.values()]
    .filter((k) => (k.trustScore ?? 0) >= 6 && k.label.length >= 3 && !apps.has(k.domain))
    .sort((a, b) => (a.trustRank ?? 1e9) - (b.trustRank ?? 1e9))
    // "Coinbase Exchange" is CoinGecko's name for it; people say Coinbase.
    .map((k) => ({ name: k.name.replace(/ Exchange$/, ""), domain: k.domain, label: k.label, tlds: [tldOf(k.domain)], ...(k.yearEstablished ? { founded: k.yearEstablished } : {}) }));
  const appBrands: Brand[] = KNOWN_APPS.flatMap((a) =>
    a.labels.map((label) => ({ name: a.name, domain: a.domains[0]!, label, tlds: a.domains.map(tldOf) })),
  );
  return { byDomain, apps, brands: [...exchangeBrands, ...appBrands], count: exchanges.length };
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
  verdict: "known_exchange" | "known_app" | "user_content" | "impersonation" | "lookalike" | "not_tracked" | "invalid";
  headline: string;
  exchange?: Omit<KnownExchange, "label">;
  app?: { name: string; kind: KnownApp["kind"]; domain: string };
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

/** A look-alike domain this old is more likely the brand's own than a scam's. */
export const OWN_DOMAIN_DAYS = 5 * 365;

/** Words a brand's real products and copies of them both use: kraken-pro, solana-labs, okxweb3. */
const PRODUCT_WORDS = new Set([
  "pro", "web3", "app", "apps", "wallet", "phone", "labs", "lab", "protocol", "finance", "fi", "dex", "swap",
  "trade", "exchange", "official", "global", "hq", "network", "markets", "futures", "earn", "stake", "bridge",
  "mobile", "token", "coin", "nft", "dao", "defi", "chain", "pay", "card", "prime", "plus", "max",
]);

/** The brand spelled out at one end of the name, the rest a product word: kraken-pro, okxweb3. */
function productName(label: string, brand: string): boolean {
  if (brand.length < 3 || label === brand) return false;
  const rest = label.startsWith(brand) ? label.slice(brand.length) : label.endsWith(brand) ? label.slice(0, -brand.length) : null;
  if (rest == null) return false;
  const words = rest.split("-").filter(Boolean);
  if (words.length === 0 || !words.every((w) => PRODUCT_WORDS.has(w))) return false;
  return true;
}

/** "Kraken's", but "Ondo Stocks'". */
function possessive(name: string): string {
  return /s$/i.test(name) ? `${name}'` : `${name}'s`;
}

/** Whether an exchange's name shows in its site's name: Bitstamp by Robinhood on bitstamp.net, yes; Digital X on miraeasset.com, no. */
function nameShowsIn(name: string, label: string): boolean {
  const n = name.toLowerCase().replace(/[^a-z0-9]/g, "");
  const first = name.toLowerCase().split(/[^a-z0-9]+/).find((w) => w.length >= 2) ?? n;
  return n.includes(label) || label.includes(n) || label.includes(first);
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

  // binance.com@evil.io opens evil.io: the browser treats the part before @ as a login name.
  if (site.userinfo) {
    const hidden = parseSite(site.userinfo.split(":")[0]!);
    const named = hidden && (registry.apps.get(hidden.domain) ?? registry.byDomain.get(hidden.domain));
    const brand = named ? { name: named.name, domain: hidden!.domain } : null;
    const age = await ageLookup(site.domain);
    const reasons = [
      `The link starts with "${site.userinfo.split(":")[0]}", but everything before the @ is ignored. It really opens ${site.domain}.`,
      "Real sites don't use links like this. It's a trick to make the address look familiar.",
    ];
    if (age != null && age < 180) reasons.push(`The domain was registered ${age} days ago.`);
    return {
      input: raw,
      domain: site.domain,
      verdict: "impersonation",
      headline: brand ? `Fake: this pretends to be ${brand.name}.` : `This link hides where it goes. It opens ${site.domain}.`,
      ...(brand ? { imitates: { ...brand, reason: "hidden-before-at" as const } } : {}),
      domainAgeDays: age,
      reasons,
      exchangesTracked: registry.count,
    };
  }

  const app = registry.apps.get(site.host) ?? registry.apps.get(site.domain);
  const nearest = site.subdomain.split(".").pop() ?? "";
  if (app && (app.userContent || app.userSubdomains?.includes(nearest))) {
    // A brand in the page's own name on a free host (phantom-claim.vercel.app) is a copy.
    if (app.userContent && site.subdomain) {
      for (const part of site.subdomain.split(".")) {
        const tokens = part.split("-").map(foldHomoglyphs);
        const named = (b: Brand) => tokens.includes(foldHomoglyphs(b.label)) || foldHomoglyphs(part) === foldHomoglyphs(b.label);
        // An everyday word (drift-boats.vercel.app) needs a scammer's word as well.
        const brand = registry.brands.find((b) => brandPlusBait(part, b.label) || (named(b) && (!ORDINARY_NAMES.has(b.label) || anyBait(foldHomoglyphs(part)))));
        // A scammer's word in the page's name (binance-support.github.io) makes it a copy. Without
        // one, a brand's name on a free host is often the brand's own docs or tools
        // (binance-docs.github.io), so say whose name it uses and where, and leave it there.
        // The bare brand as the page's name counts too where anyone can claim it
        // (binance.netlify.app), but not on GitHub Pages, where it's the brand's own GitHub account.
        const bare = brand != null && foldHomoglyphs(part) === foldHomoglyphs(brand.label) && app.name !== "GitHub Pages";
        if (brand && (app.tenant || (!hasStrongBait(part) && !bare))) {
          return {
            input: raw,
            domain: site.domain,
            verdict: "not_tracked",
            headline: `Uses ${possessive(brand.name)} name on ${app.name}, but isn't ${brand.domain}.`,
            imitates: { name: brand.name, domain: brand.domain, reason: "brand-in-subdomain" },
            reasons: [
              app.tenant
                ? `${app.name} is ${app.what} that gives each company its own page. ${brand.name} may use this one, but anyone who signs up can name a page after it.`
                : `${app.name} is ${app.what} where anyone can make a page in a minute. ${brand.name} may run this one, but nothing in the address shows it.`,
              `Trust it only if ${brand.domain} links to it. A real exchange won't ask for a deposit or your recovery phrase here.`,
            ],
            exchangesTracked: registry.count,
          };
        }
        if (brand) {
          return {
            input: raw,
            domain: site.domain,
            verdict: "impersonation",
            headline: `Fake: this imitates ${brand.name}.`,
            imitates: { name: brand.name, domain: brand.domain, reason: "brand-in-subdomain" },
            reasons: [
              `It uses ${possessive(brand.name)} name on ${app.name}, ${app.what} where anyone can make a page in a minute, next to a word scammers use.`,
              `${possessive(brand.name)} own site is ${brand.domain}.`,
            ],
            exchangesTracked: registry.count,
          };
        }
      }
    }
    // A t.me or x.com link opens a page anyone can make: "Binance Support" on Telegram is
    // still Telegram's address. Neither real nor fake, so say what it is and nothing more.
    return {
      input: raw,
      domain: site.domain,
      verdict: "user_content",
      headline: app.shortener
        ? "A short link hides where it goes. Rede can't check it until it's opened."
        : `A link on ${app.name}. Anyone can make one, so it says nothing about who's behind it.`,
      app: { name: app.name, kind: app.kind, domain: app.domains[0]! },
      reasons: [
        app.shortener
          ? `${site.domain} is ${app.what}: whoever made the link chose where it leads.`
          : `${site.host} is ${possessive(app.name)} own address, but the page or chat it opens belongs to whoever made it.`,
        "Real exchanges and wallets don't send support or payment links in chats.",
      ],
      exchangesTracked: registry.count,
    };
  }
  if (app) {
    const asks = app.kind === "wallet" ? "for your recovery phrase" : "you to send crypto";
    return {
      input: raw,
      domain: site.domain,
      verdict: "known_app",
      headline: `This is the real ${app.name} website.`,
      app: { name: app.name, kind: app.kind, domain: app.domains[0]! },
      reasons: [
        `${app.name} is ${app.what}, and ${site.domain} is its own address.`,
        `${app.name} will never message you first or ask ${asks}.`,
      ],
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
      // Some exchanges list a site under another name (miraeasset.com as "Digital X"): say whose
      // site CoinGecko has on file rather than calling it the real thing under a name it doesn't show.
      headline: nameShowsIn(known.name, site.label) ? `This is the real ${known.name} website.` : `CoinGecko lists this as ${possessive(known.name)} website.`,
      exchange,
      reasons,
      exchangesTracked: registry.count,
    };
  }

  let match: { brand: Brand; m: LookalikeMatch } | null = null;
  const folded = foldHomoglyphs(site.label);
  const ordinary = (b: Brand) => ORDINARY_NAMES.has(b.label);
  // Same name on another domain (kraken.app), or in look-alike letters (l3dger.com).
  const sameName = registry.brands.find((b) => b.label === site.label || foldHomoglyphs(b.label) === folded);
  if (sameName) {
    const reason = sameName.label === site.label ? "other-domain" : "homoglyph";
    // The same name on a country's domain (bitflyer.jp), or an everyday name, is often
    // the brand's own or someone else's real site: it takes a new domain to call it fake.
    const tld = site.domain.slice(site.label.length + 1);
    const weak = reason === "other-domain" && (ordinary(sameName) || (/(^|\.)[a-z]{2}$/.test(tld) && tld !== "io"));
    match = { brand: sameName, m: { brand: sameName.label, reason, distance: 0, weak } };
  }
  // A big site's name spelled in look-alike letters from another alphabet (аpple.com with a
  // Cyrillic "а"). Those sites aren't matched on their names alone, since apple and google are
  // everyday words, but nobody writes a foreign letter into one except to pass as it.
  if (!match && site.punycode && folded.length >= 4) {
    const app = KNOWN_APPS.find((a) => a.domains.some((d) => foldHomoglyphs(d.split(".")[0]!) === folded));
    if (app) {
      const brand: Brand = { name: app.name, domain: app.domains[0]!, label: app.domains[0]!.split(".")[0]!, tlds: app.domains.map(tldOf) };
      match = { brand, m: { brand: brand.label, reason: "homoglyph", distance: 0 } };
    }
  }
  // Brand put in front of someone else's domain: binance.account-verify.com. An everyday word
  // there (gemini.example.com) needs a scammer's word too.
  if (!match && site.subdomain) {
    const parts = site.subdomain.split(/[.-]/).map(foldHomoglyphs);
    const baited = anyBait(foldHomoglyphs(`${site.subdomain}${site.label}`));
    const inSub = registry.brands.find((b) => parts.includes(foldHomoglyphs(b.label)) && (!ordinary(b) || baited));
    if (inSub) match = { brand: inSub, m: { brand: inSub.label, reason: "brand-in-subdomain", distance: 0 } };
  }
  // A brand's own address at the front of someone else's: circle.com-claim.xyz, phantom.app-verify.net.
  if (!match && site.subdomain) {
    const own = `${site.subdomain.split(".").pop()}.${site.label.split("-")[0]}`;
    const known = site.label.includes("-") ? registry.apps.get(own) ?? registry.byDomain.get(own) : undefined;
    if (known) {
      const brand: Brand = { name: known.name, domain: own, label: own.split(".")[0]!, tlds: [tldOf(own)] };
      match = { brand, m: { brand: brand.label, reason: "brand-in-subdomain", distance: 0 } };
    }
  }
  // A coin's ticker with scam words: sol-airdrop.com, claim-sol.org, skrdrop.app.
  if (!match) {
    const ticker = tickerPlusBait(site.label, Object.keys(TICKER_BRANDS));
    const brand = ticker ? registry.brands.find((b) => b.name === TICKER_BRANDS[ticker]) : undefined;
    if (brand) match = { brand, m: { brand: brand.label, reason: "brand-plus-words", distance: 1 } };
  }
  // Typo shapes and the brand with words added, closest first; ties go to the bigger brand.
  if (!match) {
    for (const brand of registry.brands) {
      const m = imitates(site.label, brand.label, ordinary(brand), brand.tlds);
      if (m && (!match || m.distance < match.m.distance)) match = { brand, m };
    }
  }

  const age = await ageLookup(site.domain);
  // A brand with a product word on a domain that isn't old: kraken-pro.net, solana-labs.net,
  // okxweb3.com, seekerphone.xyz. Real businesses use names like these too, so it takes a
  // domain under a year old to call one fake; with no age to go on it only says whose name it uses.
  if (!match && !(age != null && age >= 365)) {
    const loose = registry.brands.find((b) => productName(site.label, b.label));
    if (loose) match = { brand: loose, m: { brand: loose.label, reason: "brand-plus-words", distance: 1, weak: true } };
  }
  const reasons: string[] = [];
  if (site.punycode) reasons.push("The address uses look-alike characters from another alphabet.");
  if (age != null && age < 180) reasons.push(`The domain was registered ${age} days ago.`);

  // When the name alone can't settle it, say what's known instead of "Fake":
  // - a brand's name on a domain registered years ago is often the brand's own spare address
  //   (kraken.app, coinbase.co.uk), or an unrelated business (kraken-rum.com, crypto-news.com),
  //   unless a scammer's word is in it (support, airdrop): scam sites are weeks or months old;
  // - an everyday word as the whole name (drift.com, orca.net) may be anyone's, unless the
  //   domain is under a year old.
  // A domain registered years ago, or before the exchange it looks like even opened, is very
  // rarely a scam's: they are weeks or months old. Unless it holds a scammer's word or uses
  // another alphabet's letters, say what's known instead of "Fake" (ledgerwallet.com, tobit.com).
  const predates = match?.brand.founded != null && age != null &&
    age > (Date.now() - Date.UTC(match.brand.founded, 0, 1)) / 86_400_000 + 365;
  const old = age != null && (age >= OWN_DOMAIN_DAYS || predates);
  const young = age != null && age < 365;
  // RDAP has no ages for some endings (.io): unknown isn't young, so the brand's name on another
  // ending (biconomy.io) is only flagged as using it.
  const unknownOther = age == null && match?.m.reason === "other-domain" && !hasStrongBait(`${site.subdomain}${site.label}`);
  const unsure = match && (
    (old && !site.punycode && !hasStrongBait(`${site.subdomain}${site.label}`)) ||
    (match.m.weak && !young) || unknownOther
  );
  if (match && unsure) {
    reasons.unshift(
      `It uses ${possessive(match.brand.name)} name but isn't ${match.brand.domain}.`,
      old
        ? predates && age! < OWN_DOMAIN_DAYS
          ? `It was registered before ${match.brand.name} opened, so it isn't a copy of it. Use it for ${match.brand.name} only if ${match.brand.domain} links to it.`
          : `It was registered ${Math.floor(age! / 365)} years ago, so it may belong to ${match.brand.name} itself, or to someone unrelated. Use it for ${match.brand.name} only if ${match.brand.domain} links to it.`
        : `${age == null ? "When it was registered couldn't be looked up. " : ""}It may be an unrelated site that happens to share the name. Use it for ${match.brand.name} only if ${match.brand.domain} links to it.`,
    );
    return {
      input: raw,
      domain: site.domain,
      // Registered years ago: likely the brand's own or someone else's real site. Otherwise
      // (a newer domain, or one whose age the registry won't give) it's a look-alike to be careful with.
      verdict: old ? "not_tracked" : "lookalike",
      headline: match.m.reason === "typo" || match.m.reason === "homoglyph"
        ? `Looks like ${match.brand.name}, but isn't ${match.brand.domain}.`
        : `Uses ${possessive(match.brand.name)} name, but isn't ${match.brand.domain}.`,
      imitates: { name: match.brand.name, domain: match.brand.domain, reason: match.m.reason },
      domainAgeDays: age,
      reasons,
      exchangesTracked: registry.count,
    };
  }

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
    `${site.domain} is not one of the ${registry.count.toLocaleString("en-US")} exchanges CoinGecko tracks, or a wallet or Solana app on Rede's list.`,
  );
  reasons.push(
    "Most sites aren't exchanges, so that alone isn't a warning. Be careful if it asks you to deposit or trade: scam trading sites look real but aren't listed anywhere.",
  );
  return {
    input: raw,
    domain: site.domain,
    verdict: "not_tracked",
    headline: "Not a known exchange or app.",
    domainAgeDays: age,
    reasons,
    exchangesTracked: registry.count,
  };
}
