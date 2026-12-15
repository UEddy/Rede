/**
 * Breach alerts picked up from CoinGecko's news feed, so a hack reaches phones the same hour it's
 * reported instead of waiting for a hand-written alert. CoinGecko keeps only the latest 200
 * stories (a few hours), so the server reads the feed on a schedule (wrangler.toml crons) and
 * keeps what it finds in the ledger for three weeks (the 20 most recent incidents).
 *
 * Only headlines about a hack, breach, exploit or security flaw at a named crypto company or
 * project count. Market news, yearly loss tallies, arrests, rug pulls, and breaches outside crypto
 * are left out. Several outlets reporting one incident become one alert with several sources.
 *
 * These alerts are headlines, not checked by hand: each says so and links the stories. The steps
 * are the ones that hold after any breach, since the scams that follow are the same.
 */
import type { CoinGecko } from "./coingecko.js";
import type { Ledger } from "./ledger.js";
import type { SafetyAlert } from "./alerts.js";

export interface NewsItem {
  title: string;
  url: string;
  posted_at: string;
  source_name?: string;
  related_coin_ids?: string[];
}

/** One story about an incident, as kept in the ledger. */
interface Story {
  who: string;
  kind: string;
  title: string;
  url: string;
  source: string;
  at: string;
  solana: boolean;
  packages: string[];
  lossUsd?: number | null;
}

const DAY_MS = 86_400_000;
/** Stories this close together about the same company are one incident; further apart, two. */
const SAME_INCIDENT_MS = 3 * DAY_MS;
const KEEP_MS = 21 * DAY_MS;
const INDEX = "news:v2:incidents";

/** What happened, from the headline's words. The first that matches names the alert. */
const KINDS: [RegExp, string][] = [
  [/\bexploit(s|ed|er)?\b|\bflash[- ]loan attack/i, "exploited"],
  [/\bhack(s|ed|er|ers)?\b/i, "hacked"],
  [/\bdrain(s|ed|er|ing)?\b|\bstolen\b|\bsteal(s|ing)?\b|\btheft\b/i, "funds stolen"],
  [/\bdata breach\b|\bbreach(es|ed)?\b|\bunauthori[sz]ed access\b|\bleak(s|ed)?\b/i, "data breach"],
  [/\bcompromised?\b/i, "compromised"],
  [/\bvulnerabilit(y|ies)\b|\bflaw\b|\bbug\b/i, "security flaw"],
  [/\battack(s|ed)?\b/i, "attacked"],
];

/**
 * Tallies, explainers, arrests, rug pulls and follow-ups to an older theft: news, but nothing to
 * act on today (a rug pull is a token's makers walking off, not a breach of an app people use). Size words aren't here: "Bybit hacked for $1.5 billion in largest heist ever" is an
 * incident. A tally is the losses or thefts of a period ("hack losses hit $9 billion in 2026").
 */
const NOT_AN_INCIDENT =
  /\b(theft|thefts|losses|hacks|exploits) (hit|hits|top|tops|reach|reaches|total|totals|totaled|surge|surges|soar|soars|fell|fall|falls|drop|drops|rise|rises|rose|climb|climbs)\b|\bin 20\d\d\b|\bthis year\b|\bso far\b|\bquarter|\bmonthly\b|\bweekly\b|\bannual\b|\breports? (shows?|finds?)\b|\btop \d+|\bguide\b|\bhow to\b|\bexplained\b|\bwhat is\b|\blessons\b|\bquantum\b|\bprosecutor|\barrest|\bcharged\b|\bsentenced?\b|\bextradit|\bindict|\bcourt\b|\bDOJ\b|\bransomware\b|\brug[- ]?pull|\bbounty\b|\brefund|\breimburs|\bcompensat|\brecover/i;

/**
 * What the thief did next with money stolen earlier: "Binance hacker sells $38M in ETH",
 * "11,900 ETH of Binance stolen funds moved".
 */
const FOLLOW_UP = /\b(hackers?|attackers?|exploiters?|thie(f|ves)|stolen (funds|assets|crypto|coins|tokens))\b.*\b(sells?|sold|selling|launder\w*|bridges?|bridged|swaps?|swapped|moves?|moved|transfers?|transferred|returns?|returned)\b/i;

/** Crypto at all: breaches at bookshops and payroll vendors are left out. */
const CRYPTO =
  /crypto|bitcoin|ethereum|solana|wallet|defi|\btokens?\b|exchange|protocol|stablecoin|\bnft|blockchain|\bdex\b|on-?chain|\bbridge\b|multisig|seed phrase|private key|etherscan|\bvault\b|\$[A-Z]{2,6}\b/i;

const SOLANA =
  /\bsolana\b|\bSOL\b|\bSPL\b|\bseeker\b|phantom|solflare|backpack|jupiter|raydium|meteora|pump\.fun|kamino|marginfi|\bjito\b|\bhylo\b/i;

/** Apps people hold crypto in, as installed on Android, to tell them it's on their phone. */
const APPS: [RegExp, string, string[]][] = [
  [/\bphantom\b/i, "Phantom", ["app.phantom"]],
  [/\bsolflare\b/i, "Solflare", ["com.solflare.mobile"]],
  [/\bbackpack\b/i, "Backpack", ["app.backpack.mobile"]],
  [/\btrust wallet\b/i, "Trust Wallet", ["com.wallet.crypto.trustapp"]],
  [/\bmetamask\b/i, "MetaMask", ["io.metamask"]],
  [/\bcoinbase\b/i, "Coinbase", ["com.coinbase.android", "org.toshi"]],
  [/\bexodus\b/i, "Exodus", ["exodusmovement.exodus"]],
  [/\bbinance\b(?! smart chain)/i, "Binance", ["com.binance.dev"]],
  [/\bokx\b/i, "OKX", ["com.okinc.okex.gp"]],
  [/\bbybit\b/i, "Bybit", ["com.bybit.app"]],
  [/\bkraken\b/i, "Kraken", ["com.kraken.invest.app", "com.kraken.trade"]],
  [/\bcrypto\.com\b/i, "Crypto.com", ["co.mona.android"]],
  [/\bkucoin\b/i, "KuCoin", ["com.kubi.kucoin"]],
  [/\bbitget\b/i, "Bitget", ["com.bitget.exchange", "com.bitkeep.wallet"]],
  [/(?<!XRP )\bledger\b(?! labs)/i, "Ledger", ["com.ledger.live"]],
  [/\bsafepal\b/i, "SafePal", ["io.safepal.wallet"]],
  [/\brobinhood\b(?! chain)/i, "Robinhood", ["com.robinhood.android"]],
];

/**
 * Capitalised words that aren't who was hit: who did it, who found it, which chain, and
 * headline filler. Security firms are here because "SlowMist warns Ledger flaw" is about Ledger.
 */
const NOT_A_NAME = new Set(
  (
    "a an the this that these hacker hackers attacker attackers exploiter thief thieves scammer scammers user users " +
    "whale researchers researcher security alert breaking exclusive update report crypto defi web3 dex cex nft " +
    "solana ethereum bitcoin btc eth sol bnb chain base arbitrum polygon avalanche tron sui aptos ton xrp " +
    "protocol exchange wallet wallets bridge platform project hack hacked exploit exploited breach flaw ecosystem " +
    "suspected major popular leading decentralized lending stablecoin staking liquid perpetual perp mobile app " +
    "record largest biggest massive huge another second third latest " +
    "north south korea korean lazarus us u.s. uk eu fbi sec doj over after how why what who when new " +
    "slowmist peckshield certik cyvers zachxbt blockaid scamsniffer scam sniffer hacken halborn lookonchain trm labs " +
    "chainalysis elliptic immunefi beosin cointelegraph coindesk decrypt bleepingcomputer"
  ).split(" "),
);

/** Outlet prefixes some feeds put in front of a headline: "THE BLOCK: ...". */
const PREFIX = /^[A-Z][A-Z0-9 .&'-]{1,30}:\s+/;

const slug = (s: string) => s.toLowerCase().replace(/[^a-z0-9]+/g, "-").replace(/^-|-$/g, "");

/** Who the headline is about, or null when it names nobody (then there's nothing to dedupe on). */
export function subjectOf(title: string): { who: string; packages: string[]; app?: boolean } | null {
  for (const [re, who, packages] of APPS) if (re.test(title)) return { who, packages, app: true };
  for (const raw of title.split(/\s+/)) {
    const w = raw.replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}.]+$/gu, "").replace(/'s$/i, "").replace(/\.$/, "");
    if (w.length < 3 || !/^\p{Lu}/u.test(w) || /^\p{Lu}+$/u.test(w) && w.length > 5) continue;
    if (NOT_A_NAME.has(w.toLowerCase())) continue;
    if (/\d/.test(w) && !/\p{L}{3}/u.test(w)) continue;
    return { who: w, packages: [] };
  }
  return null;
}

/** The story, if it's a crypto security incident worth an alert. */
export function storyOf(item: NewsItem): Story | null {
  const title = item.title.replace(PREFIX, "").trim();
  // The feed mixes in other languages; alerts are written in English.
  if (/[^\x00-ɏ -⁯€]/.test(title)) return null;
  const kind = KINDS.find(([re]) => re.test(title))?.[1];
  if (!kind || NOT_AN_INCIDENT.test(title) || FOLLOW_UP.test(title)) return null;
  const coins = item.related_coin_ids ?? [];
  const subject = subjectOf(title);
  if (!subject) return null;
  // An exploit or drained funds is a crypto story in this feed, and so is anything at a crypto
  // app; a breach or a flaw elsewhere may not be.
  if (coins.length === 0 && kind !== "exploited" && kind !== "funds stolen" && !subject.app && !CRYPTO.test(title)) return null;
  return {
    who: subject.who,
    kind,
    title,
    url: item.url,
    source: (item.source_name ?? "").replace(/\s*\((EN)\)$/, "") || new URL(item.url).hostname,
    at: item.posted_at,
    solana: coins.includes("solana") || SOLANA.test(title),
    packages: subject.packages,
    lossUsd: lossOf(title),
  };
}

/** The largest dollar amount in a headline ("$5.2 million", "$155K", "$1.5B"), or null. */
export function lossOf(title: string): number | null {
  let best: number | null = null;
  for (const m of title.matchAll(/\$\s?(\d{1,3}(?:,\d{3})+|\d+(?:\.\d+)?)\s?(billion|bn|b|million|mn|m|thousand|k)?\b/gi)) {
    const n = Number(m[1].replace(/,/g, ""));
    const unit = (m[2] ?? "").toLowerCase();
    const v = n * (unit.startsWith("b") ? 1e9 : unit.startsWith("m") ? 1e6 : unit === "k" || unit === "thousand" ? 1e3 : 1);
    if (Number.isFinite(v) && (best == null || v > best)) best = v;
  }
  return best;
}

/**
 * Reads the newest stories and keeps the incidents. The first read after a deploy goes back as
 * far as the feed does (20 pages); after that, a few pages cover the time since the last read.
 */
export async function pollNews(cg: CoinGecko, ledger: Ledger, pages?: number): Promise<number> {
  const n = pages ?? ((await ledger.once("news:v2:backfill", 365 * DAY_MS)) ? 20 : 4);
  let kept = 0;
  for (let page = 1; page <= n; page++) {
    let items: NewsItem[];
    try {
      items = await cg.get<NewsItem[]>("/news", { page }, 60);
    } catch {
      break;
    }
    if (!Array.isArray(items) || items.length === 0) break;
    for (const item of items) {
      const s = item && typeof item.title === "string" && typeof item.url === "string" ? storyOf(item) : null;
      if (!s) continue;
      const key = await incidentKey(ledger, s);
      await ledger.add(INDEX, key, KEEP_MS);
      await ledger.add(`news:v2:incident:${key}`, JSON.stringify(s), KEEP_MS);
      kept++;
    }
  }
  return kept;
}

const day = (iso: string) => iso.slice(0, 10);

/**
 * Where a story is kept: with the incident it belongs to (same company, within three days of
 * that incident's stories), or as a new incident named by company and day.
 */
async function incidentKey(ledger: Ledger, s: Story): Promise<string> {
  const who = slug(s.who);
  const at = Date.parse(s.at);
  for (const key of await ledger.members(INDEX)) {
    if (!key.startsWith(`${who}:`)) continue;
    const near = (await ledger.members(`news:v2:incident:${key}`)).some((v) => {
      try { return Math.abs(Date.parse((JSON.parse(v) as Story).at) - at) <= SAME_INCIDENT_MS; } catch { return false; }
    });
    if (near) return key;
  }
  return `${who}:${day(s.at)}`;
}

/** The incidents kept in the ledger, as alerts. Hand-written alerts about the same incident win. */
export async function newsAlerts(ledger: Ledger, curated: SafetyAlert[]): Promise<SafetyAlert[]> {
  const out: SafetyAlert[] = [];
  for (const key of await ledger.members(INDEX)) {
    const stories = (await ledger.members(`news:v2:incident:${key}`))
      .map((v) => { try { return JSON.parse(v) as Story; } catch { return null; } })
      .filter((s): s is Story => s != null)
      .sort((a, b) => a.at.localeCompare(b.at));
    if (stories.length === 0) continue;
    const first = stories[0];
    const date = day(first.at);
    const sameAsCurated = curated.some(
      (a) => a.who.toLowerCase() === first.who.toLowerCase() && Math.abs(Date.parse(a.date) - Date.parse(date)) <= 7 * DAY_MS,
    );
    if (sameAsCurated) continue;
    const sources = [...new Map(stories.map((s) => [s.url, { name: s.source, url: s.url }])).values()].slice(0, 4);
    out.push({
      id: `news-${key.replace(":", "-")}`,
      date,
      who: first.who,
      title: first.title,
      short: `${first.who}: ${first.kind}`,
      what:
        `Reported by ${sources.map((s) => s.name).join(", ")}. Rede picked this up from the news as it broke and ` +
        `hasn't checked the details by hand, so open a story below for what's confirmed so far.`,
      steps: [
        `If you use ${first.who}, get updates only from its official site or account, typed in yourself.`,
        "Don't move funds or sign anything because a message tells you to, even one that names this incident.",
        "No refund or compensation needs your recovery phrase, a fee, or a transaction you didn't expect.",
      ],
      expect: [
        `"${first.who} refund" or "compensation" claim pages`,
        `Messages from fake ${first.who} support telling you to move funds to a "safe" wallet`,
      ],
      packages: [...new Set(stories.flatMap((s) => s.packages))],
      solana: stories.some((s) => s.solana),
      lossUsd: Math.max(0, ...stories.map((s) => s.lossUsd ?? 0)) || undefined,
      fromNews: true,
      sources,
    });
  }
  return out;
}
