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

const BAIT_WORDS = [
  "support", "help", "login", "secure", "verify", "wallet", "pro", "global", "app", "trade", "trading",
  "invest", "official", "bonus", "airdrop", "claim", "vip", "online", "web", "auth", "recovery", "us", "x",
  "exchange", "drop", "swap", "earn", "reward", "stake", "staking", "bridge", "connect", "dapp", "mint", "presale",
];

export interface LookalikeMatch {
  brand: string;
  reason: "homoglyph" | "typo" | "brand-plus-words" | "other-domain" | "brand-in-subdomain" | "hidden-before-at";
  distance: number;
}

/**
 * Compares a domain label against a known brand label.
 * Returns a match when the label imitates the brand without being it.
 */
/** A brand's whole name with a bait word added: phantomwallet, seekerdrop, bybitglobal. */
export function brandPlusBait(label: string, brand: string): LookalikeMatch | null {
  const fl = foldHomoglyphs(label.toLowerCase());
  const fb = foldHomoglyphs(brand.toLowerCase());
  if (fb.length < 5 || fl === fb || !fl.includes(fb)) return null;
  const rest = fl.replace(fb, "");
  if (!BAIT_WORDS.some((w) => w.length >= 3 && rest.includes(foldHomoglyphs(w)))) return null;
  return { brand, reason: "brand-plus-words", distance: fl.length - fb.length };
}

export function imitates(label: string, brand: string): LookalikeMatch | null {
  const l = label.toLowerCase();
  const b = brand.toLowerCase();
  if (b.length < 4 || l === b) return null;

  const fl = foldHomoglyphs(l);
  const fb = foldHomoglyphs(b);
  if (fl === fb) return { brand, reason: "homoglyph", distance: 0 };

  const d = levenshtein(fl, fb);
  // A real word that is the start of a brand (bing for BingX, zoom for Zoomex) isn't a copy.
  if (fb.startsWith(fl)) return null;
  // On names of four or five letters, one swapped letter is often a real word (base and BTSE),
  // so only an added letter counts there (gatte, okxx). Longer names: any one change.
  if (d === 1 && (fb.length >= 6 || (fb.length >= 4 && fl.length > fb.length))) return { brand, reason: "typo", distance: d };
  // Two changes only count when the first letter is kept, as typosquats do (binnace, coinbsae).
  // Otherwise real words two letters apart get flagged: bitcoin and Hotcoin, github and Bitkub.
  if (fb.length >= 6 && d === 2 && fl[0] === fb[0]) return { brand, reason: "typo", distance: d };

  // binance-support, coinbasepro-login, krakenglobal
  if (fl.includes(fb) && fl.length > fb.length) {
    const rest = fl.replace(fb, "");
    // Compare in the same folded letters: "wallet" folds to "waiiet" like the name around it.
    const baited = BAIT_WORDS.some((w) => rest.includes(foldHomoglyphs(w))) || l.includes("-");
    if (baited) return { brand, reason: "brand-plus-words", distance: fl.length - fb.length };
  }
  return null;
}
