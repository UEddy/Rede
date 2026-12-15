import { parse } from "tldts";

export interface ParsedSite {
  input: string;
  host: string;
  /** Registrable domain, e.g. `binance.com` for `www.binance.com`. */
  domain: string;
  /** Domain without its public suffix, e.g. `binance` for `binance.com`. */
  label: string;
  /** Everything before the domain, e.g. `binance.secure` for `binance.secure.verify-now.com`. */
  subdomain: string;
  punycode: boolean;
  /** Text before an `@` in the address (`binance.com` in `binance.com@evil.io`). Browsers skip it. */
  userinfo: string;
}

/** Accepts `binance.com`, `https://www.binance.com/en/login` or text with a URL inside. */
export function parseSite(raw: string): ParsedSite | null {
  const input = raw.trim();
  let host: string | null = null;
  let userinfo = "";
  // Whole input is an address: let URL turn Unicode look-alikes into punycode (xn--).
  if (!/\s/.test(input)) {
    try {
      const url = new URL(/^[a-z][a-z0-9+.-]*:\/\//i.test(input) ? input : `https://${input}`);
      host = url.hostname;
      userinfo = decodeURIComponent([url.username, url.password].filter(Boolean).join(":")).toLowerCase();
    } catch {
      host = null;
    }
  }
  if (!host || !host.includes(".")) {
    const match = input.match(/(?:https?:\/\/)?((?:[a-z0-9-]+\.)+[a-z]{2,63})(?:[/:?#\s]|$)/i);
    if (!match) return null;
    host = match[1];
  }
  host = host.toLowerCase().replace(/\.$/, "");
  const info = parse(host);
  if (!info.domain || !info.publicSuffix || !info.isIcann) return null;
  const label = info.domainWithoutSuffix ?? info.domain.split(".")[0];
  return { input, host, domain: info.domain, label, subdomain: info.subdomain ?? "", punycode: host.includes("xn--"), userinfo };
}

/** Decodes one punycode label (RFC 3492), e.g. `xn--bnance-pvf` → `bіnance`. Returns input on error. */
export function decodePunycodeLabel(label: string): string {
  if (!label.startsWith("xn--")) return label;
  const input = label.slice(4);
  const base = 36, tMin = 1, tMax = 26, skew = 38, damp = 700;
  const adapt = (delta: number, points: number, first: boolean) => {
    delta = first ? Math.floor(delta / damp) : delta >> 1;
    delta += Math.floor(delta / points);
    let k = 0;
    while (delta > ((base - tMin) * tMax) >> 1) {
      delta = Math.floor(delta / (base - tMin));
      k += base;
    }
    return k + Math.floor(((base - tMin + 1) * delta) / (delta + skew));
  };
  const digit = (c: number) => (c - 48 < 10 ? c - 22 : c - 65 < 26 ? c - 65 : c - 97 < 26 ? c - 97 : base);
  const sep = input.lastIndexOf("-");
  const out = sep > 0 ? [...input.slice(0, sep)].map((c) => c.codePointAt(0)!) : [];
  let n = 128, i = 0, bias = 72;
  for (let idx = sep > 0 ? sep + 1 : 0; idx < input.length; ) {
    const oldi = i;
    for (let w = 1, k = base; ; k += base) {
      if (idx >= input.length) return label;
      const d = digit(input.charCodeAt(idx++));
      if (d >= base) return label;
      i += d * w;
      const t = k <= bias ? tMin : k >= bias + tMax ? tMax : k - bias;
      if (d < t) break;
      w *= base - t;
    }
    bias = adapt(i - oldi, out.length + 1, oldi === 0);
    n += Math.floor(i / (out.length + 1));
    i %= out.length + 1;
    out.splice(i++, 0, n);
  }
  return String.fromCodePoint(...out);
}

/** Cyrillic and Greek letters that look like Latin ones. */
const CONFUSABLES: Record<string, string> = {
  "а": "a", "е": "e", "о": "o", "р": "p", "с": "c", "у": "y", "х": "x", "і": "i", "ј": "j", "ѕ": "s",
  "ԁ": "d", "һ": "h", "ӏ": "l", "к": "k", "м": "m", "н": "h", "т": "t", "в": "b", "ь": "b", "ɡ": "g",
  "α": "a", "ο": "o", "ν": "v", "ι": "i", "κ": "k", "ρ": "p", "τ": "t", "υ": "u", "χ": "x", "ε": "e",
};

/** Folds common look-alike characters so `b1nance` and `blnance` compare equal to `binance`. */
export function foldHomoglyphs(s: string): string {
  return [...decodePunycodeLabel(s.toLowerCase())]
    .map((c) => CONFUSABLES[c] ?? c)
    .join("")
    .normalize("NFKD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/rn/g, "m")
    .replace(/vv/g, "w")
    .replace(/0/g, "o")
    .replace(/[1l|]/g, "i")
    .replace(/3/g, "e")
    .replace(/5/g, "s")
    .replace(/\$/g, "s")
    .replace(/4/g, "a")
    .replace(/7/g, "t")
    .replace(/[^a-z0-9]/g, "");
}

export function levenshtein(a: string, b: string): number {
  if (a === b) return 0;
  const prev = new Array(b.length + 1).fill(0).map((_, i) => i);
  for (let i = 1; i <= a.length; i++) {
    let diag = prev[0];
    prev[0] = i;
    for (let j = 1; j <= b.length; j++) {
      const tmp = prev[j];
      prev[j] = Math.min(prev[j] + 1, prev[j - 1] + 1, diag + (a[i - 1] === b[j - 1] ? 0 : 1));
      diag = tmp;
    }
  }
  return prev[b.length];
}

/** Words scammers add to a brand's name: binance-support, phantomwallet, seekerdrop. */
const BAIT_WORDS = [
  "support", "help", "login", "secure", "verify", "wallet", "pro", "global", "app", "trade", "trading",
  "invest", "official", "bonus", "airdrop", "claim", "vip", "online", "web", "auth", "recovery",
  "exchange", "drop", "swap", "earn", "reward", "stake", "staking", "bridge", "connect", "dapp", "mint", "presale",
  "service", "desk", "unlock", "restore", "refund", "giveaway", "gift", "free", "event", "promo",
  "account", "accounts", "team", "center", "centre", "care", "live", "hub", "portal", "update", "security",
  "safe", "validate", "sync", "now", "fix", "pay", "rewards", "claims", "airdrops", "wallets", "network",
  "recover", "rescue", "dispute", "kyc", "migrate", "migration", "rectify", "synchronize", "whitelist",
  "genesis", "sgt", "grant", "grants", "bounty", "bounties", "payout", "compensation",
];

/** Folded the same way as the names they're looked for in ("claim" reads as "ciaim"). */
const FOLDED_BAIT = BAIT_WORDS.map((w) => foldHomoglyphs(w));

/**
 * Words that only make sense as a scam's: an everyday-word brand needs one of these around it
 * (crypto-support, seekerdrop, pump-airdrop). Words like pro or pay are too common to count:
 * cryptopro and paygate are real businesses.
 */
const STRONG_BAIT = [
  "support", "help", "helpdesk", "login", "verify", "verification", "wallet", "wallets", "airdrop", "airdrops",
  "claim", "claims", "bonus", "recovery", "unlock", "restore", "refund", "giveaway", "reward", "rewards",
  "presale", "auth", "secure", "official", "service", "desk", "account", "validate", "sync", "drop", "connect",
  "recover", "rescue", "dispute", "kyc", "migrate", "migration", "rectify", "synchronize", "whitelist",
  "genesis", "sgt", "grant", "grants", "bounty", "bounties", "payout", "compensation",
].map((w) => foldHomoglyphs(w));

/** The brand's own address written into the name: gate-io, jup-ag, cryptocom, pump-fun. */
const ADDRESS_PARTS = ["io", "com", "ag", "fun", "so", "xyz", "net", "org", "trade", "finance", "exchange", "network"];

/**
 * Brand names that are also everyday words. A site called crypto-news, gate-house or
 * drift-boats isn't copying anyone, so these only count with a scammer's word added
 * (crypto-support, pump-airdrop) or in a typo shape (pummp, orrca).
 */
export const ORDINARY_NAMES = new Set([
  "crypto", "gate", "gemini", "bullish", "backpack", "phantom", "ledger", "exodus", "orca", "pump", "tensor",
  "marinade", "drift", "seeker", "squads", "kraken", "jupiter", "meteora", "kamino", "jito",
  "solana", "tether", "usdt", "usdc", "bonk",
]);

export interface LookalikeMatch {
  brand: string;
  reason: "homoglyph" | "typo" | "brand-plus-words" | "other-domain" | "brand-in-subdomain" | "hidden-before-at";
  distance: number;
  /** A match the name alone can't settle (a doubled letter on a four-letter name): fake only if the domain is new. */
  weak?: boolean;
}

/** Letters people mistake for each other at a glance, beyond those [foldHomoglyphs] already folds. */
const LOOK_ALIKE = new Set(["mn", "nm", "uv", "vu", "gq", "qg"]);

/**
 * How many typo-shaped changes turn [brand] into [label], or Infinity past two. Only the
 * changes typosquatters make count: a doubled letter (binnance, gatte), one of a double
 * dropped (trustwalet), two letters swapped (coinbsae), a look-alike letter (phantonn), and
 * on long names any dropped letter (metamsk). An ordinary edit, like the one between phone
 * and Pionex or orbit and Ourbit, doesn't count: those are real words, not copies.
 */
const VOWELS = "aeiouy";

export function typoCost(label: string, brand: string, ordinary = false): number {
  const a = label, b = brand;
  if (Math.abs(a.length - b.length) > 2) return Infinity;
  const INF = Infinity;
  const d: number[][] = Array.from({ length: a.length + 1 }, () => new Array(b.length + 1).fill(INF));
  d[0]![0] = 0;
  for (let i = 0; i <= a.length; i++) {
    for (let j = 0; j <= b.length; j++) {
      if (i === 0 && j === 0) continue;
      let best = INF;
      if (i > 0 && j > 0) {
        if (a[i - 1] === b[j - 1]) best = Math.min(best, d[i - 1]![j - 1]!);
        else if (LOOK_ALIKE.has(a[i - 1]! + b[j - 1]!)) best = Math.min(best, d[i - 1]![j - 1]! + 1);
      }
      // A letter added to the label: a doubled one, or on a long name any letter inside it
      // (binanace). Not at the end, where it makes plurals (phantoms).
      // A vowel set next to a vowel inside a long name reads as English spelling (whitebait from
      // WhiteBIT), so that one doesn't count.
      const added = a[i - 1] ?? "";
      const vowelPair = VOWELS.includes(added) && (VOWELS.includes(a[i - 2] ?? "") || VOWELS.includes(a[i] ?? ""));
      if (i > 0 && (a[i - 1] === a[i - 2] || a[i - 1] === a[i])) best = Math.min(best, d[i - 1]![j]! + 1);
      else if (i > 1 && i < a.length && b.length >= 7 && !ordinary && !vowelPair) best = Math.min(best, d[i - 1]![j]! + 1.5);
      // A brand letter left out: one of a double, or any on a long name. Leaving out a letter
      // that isn't doubled makes real words too (marine from Marinade), so it weighs a little more.
      // Never on an everyday word, where it gives another word (seker from seeker).
      if (j > 0 && !ordinary && (b[j - 1] === b[j - 2] || b[j - 1] === b[j])) best = Math.min(best, d[i]![j - 1]! + 1);
      else if (j > 0 && !ordinary && b.length >= 8) best = Math.min(best, d[i]![j - 1]! + 1.5);
      // Two letters swapped, past the first, on names of six letters or more: typosquats keep
      // the first letter (blank isn't LBank), and on short names a swap makes words (ocra, bitos).
      if (b.length >= 6 && i > 2 && j > 2 && a[i - 1] === b[j - 2] && a[i - 2] === b[j - 1] && a[i - 1] !== a[i - 2]) {
        best = Math.min(best, d[i - 2]![j - 2]! + 1);
      }
      d[i]![j] = best;
    }
  }
  return d[a.length]![b.length]!;
}

/** Whether what's left of a name, once the brand is taken off one end, is a scammer's word or the brand's own address. */
function baitRest(rest: string): boolean {
  if (!rest) return false;
  if (ADDRESS_PARTS.some((p) => rest === p || rest.startsWith(p) || rest.endsWith(p)) && rest.length <= 12) {
    // gateio, cryptocom-app, jupag-claim. Only a short remainder: "comfort" isn't an address.
    if (ADDRESS_PARTS.includes(rest) || FOLDED_BAIT.some((w) => rest.includes(w))) return true;
  }
  return FOLDED_BAIT.some((w) => rest.includes(w));
}

/** Whether a word only a scam would use is in the name: support, claim, airdrop. */
export function hasStrongBait(label: string): boolean {
  const f = foldHomoglyphs(label);
  return STRONG_BAIT.some((w) => f.includes(w));
}

/** Whether a scammer's word appears anywhere in the text. */
export function anyBait(text: string): boolean {
  return FOLDED_BAIT.some((w) => text.includes(w));
}

/** A brand's whole name at one end, with a scammer's word: phantomwallet, seekerdrop, bybitglobal. */
export function brandPlusBait(label: string, brand: string): boolean {
  const fb = foldHomoglyphs(brand);
  return fb.length >= 3 && hasBait(label, brand);
}

/**
 * A coin's ticker with only scammer words around it: sol-airdrop, claim-sol, usdc-claim, skrdrop.
 * The ticker alone is too short to match on (solar, soul), so it takes nothing but scam words
 * beside it. Gives the ticker found, or null.
 */
export function tickerPlusBait(label: string, tickers: readonly string[]): string | null {
  const s = foldHomoglyphs(label.replace(/-/g, ""));
  for (const ticker of tickers) {
    const t = foldHomoglyphs(ticker);
    if (s === t) continue;
    if (s.startsWith(t) && onlyScamWords(s.slice(t.length))) return ticker;
    if (s.endsWith(t) && onlyScamWords(s.slice(0, -t.length))) return ticker;
  }
  return null;
}

/** Whether the text splits wholly into words only a scam would use, and digits: "airdrop", "claim24". */
function onlyScamWords(text: string): boolean {
  const ok: boolean[] = new Array(text.length + 1).fill(false);
  ok[0] = true;
  for (let i = 1; i <= text.length; i++) {
    if (ok[i - 1] && /[0-9]/.test(text[i - 1]!)) { ok[i] = true; continue; }
    ok[i] = STRONG_BAIT.some((w) => w.length <= i && ok[i - w.length]! && text.slice(i - w.length, i) === w);
  }
  return /[a-z]/.test(text) && ok[text.length]!;
}

/** Whether the text splits wholly into scammer words, the brand's address and digits: "iosupport", "wallet24". */
function allBait(text: string): boolean {
  const parts = [...STRONG_BAIT, ...ADDRESS_PARTS];
  const ok: boolean[] = new Array(text.length + 1).fill(false);
  ok[0] = true;
  for (let i = 1; i <= text.length; i++) {
    if (ok[i - 1] && /[0-9]/.test(text[i - 1]!)) { ok[i] = true; continue; }
    ok[i] = parts.some((w) => w.length <= i && ok[i - w.length]! && text.slice(i - w.length, i) === w);
  }
  // Digits alone aren't a word: 05188 isn't OSL plus anything.
  return /[a-z]/.test(text) && ok[text.length]!;
}

/** The rest of the name when it starts or ends with the brand, else null. */
function restAround(fl: string, fb: string): string | null {
  if (fl.length <= fb.length) return null;
  if (fl.startsWith(fb)) return fl.slice(fb.length);
  if (fl.endsWith(fb)) return fl.slice(0, fl.length - fb.length);
  return null;
}

/** Whether the name, with the brand at one end, carries a scammer's word: binance-support, supportbinance. */
export function hasBait(label: string, brand: string): boolean {
  const rest = restAround(foldHomoglyphs(label), foldHomoglyphs(brand));
  return rest != null && baitRest(rest);
}

/**
 * Compares a domain label against a known brand label.
 * Returns a match when the label imitates the brand without being it.
 */
export function imitates(label: string, brand: string, ordinary = ORDINARY_NAMES.has(brand.toLowerCase()), tlds: string[] = []): LookalikeMatch | null {
  const l = label.toLowerCase();
  const b = brand.toLowerCase();
  if (b.length < 3 || l === b) return null;

  const fl = foldHomoglyphs(l);
  const fb = foldHomoglyphs(b);
  if (fl === fb) return { brand, reason: "homoglyph", distance: 0 };
  // The brand made plural: kucoins. Not on everyday words (gates, drifts), and only Fake when
  // the domain is new, since real names end that way too (paribus next to Paribu).
  if (!ordinary && fb.length >= 5 && fl === `${fb}s`) return { brand, reason: "typo", distance: 1, weak: true };

  // Typo shapes, keeping the first letter as typosquats do, and never on a name that is the
  // start of the brand (bing for BingX, zoom for Zoomex).
  if (!fb.startsWith(fl) && fl[0] === fb[0]) {
    const cost = typoCost(fl, fb, ordinary);
    // Short names: only a letter added (gatte, okxx), since one dropped gives words (wex). On
    // four letters or fewer even that gives real sites (orcca.org, jiito.net), so it's weak.
    if (cost <= 1.5 && (fb.length >= 6 || fl.length >= fb.length)) return { brand, reason: "typo", distance: 1, weak: fb.length <= 4 };
    // Two changes, on long names that keep their first two letters (phantonn, not bluish).
    if (cost === 2 && fb.length >= 7 && fl.slice(0, 2) === fb.slice(0, 2)) return { brand, reason: "typo", distance: 2 };
  }

  // The whole brand at one end of the name, with a scammer's word or its own address:
  // binance-support, supportbinance, gate-io, seekerdrop. In the middle of a word it's
  // chance (ambitious holds "bitio"), so it doesn't count.
  // Only when the brand's own letters are there (or digits and other look-alike tricks):
  // folding makes LBank read "ibank", which ibanking holds by chance.
  const rest = restAround(fl, fb);
  const letters = l.replace(/[^a-z]/g, "").length;
  const spelled = l.replace(/-/g, "").includes(b) || (/[^a-z-]|rn|vv/.test(l) && letters >= fb.length - 1);
  // The brand with its own address written in: phantom-app (phantom.app), cryptocom-app,
  // gate-io, jup-ag. That spells the brand out, everyday word or not.
  if (rest != null && spelled && fl.startsWith(fb)) {
    for (const t of tlds.map((x) => x.replace(/\./g, ""))) {
      if (!t || !rest.startsWith(t)) continue;
      const more = rest.slice(t.length);
      if (!more || FOLDED_BAIT.some((w) => more.includes(w))) return { brand, reason: "brand-plus-words", distance: rest.length };
    }
  }
  // A scammer's word as its own part of a hyphenated name, next to the brand with letters on
  // it: krakenfx-support, ledgerlive-recover.
  const tokens = l.split("-").map(foldHomoglyphs);
  if (tokens.length > 1 && l.includes(b) && tokens.some((t) => STRONG_BAIT.includes(t)) &&
      tokens.some((t) => t !== fb && (t.startsWith(fb) || t.endsWith(fb)) && t.length - fb.length <= (ordinary ? 2 : 4))) {
    return { brand, reason: "brand-plus-words", distance: fl.length - fb.length };
  }
  if (rest != null && spelled) {
    const hyphenated = l.split("-").map(foldHomoglyphs).includes(fb);
    // An everyday-word brand, or one of three letters, needs nothing but a scammer's words around
    // it: gate-support and okx-claim, not investigate or xboxlive.
    const baited = ordinary || fb.length <= 3 ? allBait(rest) : baitRest(rest);
    // A trailing x on a long brand reads as a trading app's name: hyperliquidx, binancex.
    const exed = !ordinary && fb.length >= 6 && rest === "x" && fl.startsWith(fb);
    if (baited || exed || (hyphenated && !ordinary)) return { brand, reason: "brand-plus-words", distance: rest.length };
  }
  return null;
}
