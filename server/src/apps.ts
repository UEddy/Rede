/**
 * Wallets and Solana apps that scammers copy. CoinGecko's exchange list covers exchanges and
 * trading pools, but not wallets, and it files several pools under one app's domain
 * (Humidifi and Meteora pools under jup.ag, PumpSwap under pump.fun). This short list gives
 * those domains their real names and lets Rede catch imitations of wallets.
 *
 * `fuzzy` is false for names that are ordinary words (orca, pump, drift), where one changed
 * letter gives a real, unrelated word. Those are matched only when the name appears whole,
 * as in pump-fun.app or orca.claims.
 */
export interface KnownApp {
  name: string;
  kind: "wallet" | "app";
  /** Official domains. The first is shown to the user. */
  domains: string[];
  /** Brand labels to check imitations against. Empty: never matched as a brand. */
  labels: string[];
  /** Anyone can publish a page here (t.me/…, x.com/…), so the address says nothing about who's behind it. */
  userContent?: boolean;
  /** Only these subdomains hold pages anyone can make (sites.google.com, docs.google.com). */
  userSubdomains?: string[];
  /** A link shortener: the address hides where it goes. */
  shortener?: boolean;
  fuzzy: boolean;
  what: string;
}

export const KNOWN_APPS: KnownApp[] = [
  { name: "Phantom", kind: "wallet", domains: ["phantom.com", "phantom.app"], labels: ["phantom"], fuzzy: true, what: "a Solana wallet" },
  { name: "Solflare", kind: "wallet", domains: ["solflare.com"], labels: ["solflare"], fuzzy: true, what: "a Solana wallet" },
  { name: "Backpack", kind: "wallet", domains: ["backpack.app"], labels: ["backpack"], fuzzy: true, what: "a Solana wallet" },
  { name: "MetaMask", kind: "wallet", domains: ["metamask.io"], labels: ["metamask"], fuzzy: true, what: "a crypto wallet" },
  { name: "Trust Wallet", kind: "wallet", domains: ["trustwallet.com"], labels: ["trustwallet"], fuzzy: true, what: "a crypto wallet" },
  { name: "SafePal", kind: "wallet", domains: ["safepal.com"], labels: ["safepal"], fuzzy: true, what: "a crypto wallet" },
  { name: "Ledger", kind: "wallet", domains: ["ledger.com"], labels: ["ledger"], fuzzy: false, what: "a hardware wallet" },
  { name: "Trezor", kind: "wallet", domains: ["trezor.io"], labels: ["trezor"], fuzzy: true, what: "a hardware wallet" },
  { name: "Exodus", kind: "wallet", domains: ["exodus.com"], labels: ["exodus"], fuzzy: false, what: "a crypto wallet" },
  { name: "Jupiter", kind: "app", domains: ["jup.ag"], labels: ["jup", "jupiter"], fuzzy: false, what: "a Solana trading app" },
  { name: "Raydium", kind: "app", domains: ["raydium.io"], labels: ["raydium"], fuzzy: true, what: "a Solana trading app" },
  { name: "Orca", kind: "app", domains: ["orca.so"], labels: ["orca"], fuzzy: false, what: "a Solana trading app" },
  { name: "Meteora", kind: "app", domains: ["meteora.ag"], labels: ["meteora"], fuzzy: true, what: "a Solana trading app" },
  { name: "Pump.fun", kind: "app", domains: ["pump.fun"], labels: ["pump", "pumpfun"], fuzzy: false, what: "a Solana token launch app" },
  { name: "Magic Eden", kind: "app", domains: ["magiceden.io"], labels: ["magiceden"], fuzzy: true, what: "an NFT marketplace" },
  { name: "Tensor", kind: "app", domains: ["tensor.trade"], labels: ["tensor"], fuzzy: false, what: "an NFT marketplace" },
  { name: "Kamino", kind: "app", domains: ["kamino.finance"], labels: ["kamino"], fuzzy: true, what: "a Solana lending app" },
  { name: "Marinade", kind: "app", domains: ["marinade.finance"], labels: ["marinade"], fuzzy: true, what: "a Solana staking app" },
  { name: "Drift", kind: "app", domains: ["drift.trade"], labels: ["drift"], fuzzy: false, what: "a Solana trading app" },
  { name: "Jito", kind: "app", domains: ["jito.network"], labels: ["jito"], fuzzy: false, what: "a Solana staking app" },
  { name: "Solana Mobile", kind: "app", domains: ["solanamobile.com"], labels: ["solanamobile", "seeker", "skr"], fuzzy: false, what: "the maker of the Seeker phone and SKR" },
  { name: "Solana", kind: "app", domains: ["solana.com"], labels: [], fuzzy: false, what: "the Solana network's own site" },
  // Sites people check prices and transactions on: real ones shouldn't read as unknown.
  { name: "CoinGecko", kind: "app", domains: ["coingecko.com"], labels: ["coingecko"], fuzzy: true, what: "a crypto price site" },
  { name: "GeckoTerminal", kind: "app", domains: ["geckoterminal.com"], labels: ["geckoterminal"], fuzzy: true, what: "a crypto price site" },
  { name: "CoinMarketCap", kind: "app", domains: ["coinmarketcap.com"], labels: ["coinmarketcap"], fuzzy: true, what: "a crypto price site" },
  { name: "DEX Screener", kind: "app", domains: ["dexscreener.com"], labels: ["dexscreener"], fuzzy: true, what: "a crypto price site" },
  { name: "Birdeye", kind: "app", domains: ["birdeye.so"], labels: [], fuzzy: false, what: "a crypto price site" },
  { name: "Solscan", kind: "app", domains: ["solscan.io"], labels: ["solscan"], fuzzy: true, what: "a Solana block explorer" },
  { name: "Solana FM", kind: "app", domains: ["solana.fm"], labels: [], fuzzy: false, what: "a Solana block explorer" },
  { name: "Squads", kind: "app", domains: ["squads.so", "squads.xyz"], labels: ["squads"], fuzzy: false, what: "a Solana multisig app" },
  { name: "Hyperliquid", kind: "app", domains: ["hyperliquid.xyz", "hyperfoundation.org"], labels: ["hyperliquid"], fuzzy: true, what: "a trading app" },
  { name: "Etherscan", kind: "app", domains: ["etherscan.io"], labels: ["etherscan"], fuzzy: true, what: "an Ethereum block explorer" },
  // Well-known sites that aren't exchanges. Listing them stops near spellings of exchange names
  // and CoinGecko entries that point at them (a DEX filed under x.com or bitcoin.com) from
  // misnaming them. Labels stay empty: they're not checked for imitations.
  { name: "Bitcoin.org", kind: "app", domains: ["bitcoin.org"], labels: [], fuzzy: false, what: "the original Bitcoin information site" },
  { name: "Bitcoin.com", kind: "app", domains: ["bitcoin.com"], labels: [], fuzzy: false, what: "a crypto news and wallet site" },
  { name: "Ethereum.org", kind: "app", domains: ["ethereum.org"], labels: [], fuzzy: false, what: "the Ethereum network's own site" },
  { name: "X", kind: "app", domains: ["x.com", "twitter.com"], labels: [], fuzzy: false, what: "a social network", userContent: true },
  { name: "Telegram", kind: "app", domains: ["telegram.org", "t.me"], labels: [], fuzzy: false, what: "a messaging app", userContent: true },
  { name: "Discord", kind: "app", domains: ["discord.com", "discord.gg"], labels: [], fuzzy: false, what: "a chat app", userContent: true },
  { name: "GitHub", kind: "app", domains: ["github.com"], labels: [], fuzzy: false, what: "a code hosting site", userContent: true },
  { name: "Medium", kind: "app", domains: ["medium.com"], labels: [], fuzzy: false, what: "a blogging site", userContent: true },
  { name: "Linktree", kind: "app", domains: ["linktr.ee"], labels: [], fuzzy: false, what: "a link page site", userContent: true },
  { name: "OKCoin", kind: "app", domains: ["okcoin.com"], labels: [], fuzzy: false, what: "a crypto exchange, now part of OKX" },
  // Big sites whose subdomains carry other names (gemini.google.com, aws.amazon.com).
  { name: "Google", kind: "app", domains: ["google.com"], labels: [], fuzzy: false, what: "Google's own site", userSubdomains: ["sites", "docs", "drive", "forms", "groups", "script"] },
  { name: "YouTube", kind: "app", domains: ["youtube.com", "youtu.be"], labels: [], fuzzy: false, what: "a video site", userContent: true },
  { name: "Apple", kind: "app", domains: ["apple.com", "icloud.com"], labels: [], fuzzy: false, what: "Apple's own site" },
  { name: "Microsoft", kind: "app", domains: ["microsoft.com", "live.com", "office.com"], labels: [], fuzzy: false, what: "Microsoft's own site" },
  { name: "Amazon", kind: "app", domains: ["amazon.com"], labels: [], fuzzy: false, what: "Amazon's own site" },
  { name: "Wikipedia", kind: "app", domains: ["wikipedia.org"], labels: [], fuzzy: false, what: "an encyclopedia" },
  { name: "WhatsApp", kind: "app", domains: ["whatsapp.com", "wa.me", "chat.whatsapp.com"], labels: [], fuzzy: false, what: "a messaging app", userContent: true },
  { name: "Facebook", kind: "app", domains: ["facebook.com", "fb.com", "messenger.com"], labels: [], fuzzy: false, what: "a social network", userContent: true },
  { name: "Instagram", kind: "app", domains: ["instagram.com"], labels: [], fuzzy: false, what: "a social network", userContent: true },
  { name: "TikTok", kind: "app", domains: ["tiktok.com"], labels: [], fuzzy: false, what: "a video app", userContent: true },
  { name: "Reddit", kind: "app", domains: ["reddit.com"], labels: [], fuzzy: false, what: "a forum site", userContent: true },
  { name: "LinkedIn", kind: "app", domains: ["linkedin.com"], labels: [], fuzzy: false, what: "a social network", userContent: true },
  // Free hosting: anyone gets name.vercel.app or name.github.io in a minute, so scam pages live here.
  { name: "Vercel", kind: "app", domains: ["vercel.app"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "Netlify", kind: "app", domains: ["netlify.app"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "GitHub Pages", kind: "app", domains: ["github.io"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "Cloudflare Pages", kind: "app", domains: ["pages.dev", "workers.dev"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "Firebase", kind: "app", domains: ["web.app", "firebaseapp.com"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "Blogger", kind: "app", domains: ["blogspot.com"], labels: [], fuzzy: false, what: "a free blog host", userContent: true },
  { name: "Wix", kind: "app", domains: ["wixsite.com"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "Notion", kind: "app", domains: ["notion.site"], labels: [], fuzzy: false, what: "a free page host", userContent: true },
  { name: "GitBook", kind: "app", domains: ["gitbook.io"], labels: [], fuzzy: false, what: "a free docs host", userContent: true },
  { name: "Webflow", kind: "app", domains: ["webflow.io"], labels: [], fuzzy: false, what: "a free web host", userContent: true },
  { name: "IPFS", kind: "app", domains: ["ipfs.io", "dweb.link", "pinata.cloud", "fleek.co"], labels: [], fuzzy: false, what: "a file network anyone can publish to", userContent: true },
  // Short links hide where they go.
  { name: "Bitly", kind: "app", domains: ["bit.ly", "bitly.com"], labels: [], fuzzy: false, what: "a link shortener", userContent: true, shortener: true },
  { name: "TinyURL", kind: "app", domains: ["tinyurl.com"], labels: [], fuzzy: false, what: "a link shortener", userContent: true, shortener: true },
  { name: "Google Forms", kind: "app", domains: ["forms.gle"], labels: [], fuzzy: false, what: "a form maker", userContent: true },
  { name: "X", kind: "app", domains: ["t.co"], labels: [], fuzzy: false, what: "a link shortener", userContent: true, shortener: true },
  { name: "a link shortener", kind: "app", domains: ["cutt.ly", "is.gd", "rebrand.ly", "shorturl.at", "rb.gy", "tiny.cc", "ow.ly"], labels: [], fuzzy: false, what: "a link shortener", userContent: true, shortener: true },
];

/**
 * Other official domains of exchanges CoinGecko lists under one address. Keyed by domain,
 * valued by CoinGecko exchange id. Without these, gate.io (Gate moved to gate.com) reads as a
 * copy of Gate.
 */
export const EXCHANGE_ALIASES: Record<string, string> = {
  "gate.io": "gate",
  "htx.com": "huobi",
  "okex.com": "okex",
};
