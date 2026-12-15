/**
 * Wallets and Solana apps that scammers copy. CoinGecko's exchange list covers exchanges and
 * trading pools, but not wallets, and it files several pools under one app's domain
 * (Humidifi and Meteora pools under jup.ag, PumpSwap under pump.fun). This short list gives
 * those domains their real names and lets Rede catch imitations of wallets.
 *
 * How a name is matched is in domain.ts: names that are everyday words (orca, pump, drift)
 * are listed there in ORDINARY_NAMES and need a scammer's word next to them.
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
  /** Companies get their own page here (coinbase.bamboohr.com), but so can anyone who signs up. */
  tenant?: boolean;
  what: string;
}

export const KNOWN_APPS: KnownApp[] = [
  { name: "Phantom", kind: "wallet", domains: ["phantom.com", "phantom.app"], labels: ["phantom"], what: "a Solana wallet" },
  { name: "Solflare", kind: "wallet", domains: ["solflare.com"], labels: ["solflare"], what: "a Solana wallet" },
  { name: "Backpack", kind: "wallet", domains: ["backpack.app"], labels: ["backpack"], what: "a Solana wallet" },
  { name: "MetaMask", kind: "wallet", domains: ["metamask.io"], labels: ["metamask"], what: "a crypto wallet" },
  { name: "Trust Wallet", kind: "wallet", domains: ["trustwallet.com"], labels: ["trustwallet"], what: "a crypto wallet" },
  { name: "SafePal", kind: "wallet", domains: ["safepal.com"], labels: ["safepal"], what: "a crypto wallet" },
  { name: "Ledger", kind: "wallet", domains: ["ledger.com", "ledgerwallet.com"], labels: ["ledger", "ledgerlive"], what: "a hardware wallet" },
  { name: "Trezor", kind: "wallet", domains: ["trezor.io"], labels: ["trezor"], what: "a hardware wallet" },
  { name: "Exodus", kind: "wallet", domains: ["exodus.com"], labels: ["exodus"], what: "a crypto wallet" },
  { name: "Jupiter", kind: "app", domains: ["jup.ag"], labels: ["jup", "jupiter"], what: "a Solana trading app" },
  { name: "Raydium", kind: "app", domains: ["raydium.io"], labels: ["raydium"], what: "a Solana trading app" },
  { name: "Orca", kind: "app", domains: ["orca.so"], labels: ["orca"], what: "a Solana trading app" },
  { name: "Meteora", kind: "app", domains: ["meteora.ag"], labels: ["meteora"], what: "a Solana trading app" },
  { name: "Pump.fun", kind: "app", domains: ["pump.fun"], labels: ["pump", "pumpfun"], what: "a Solana token launch app" },
  { name: "Magic Eden", kind: "app", domains: ["magiceden.io"], labels: ["magiceden"], what: "an NFT marketplace" },
  { name: "Tensor", kind: "app", domains: ["tensor.trade"], labels: ["tensor"], what: "an NFT marketplace" },
  { name: "Kamino", kind: "app", domains: ["kamino.finance"], labels: ["kamino"], what: "a Solana lending app" },
  { name: "Marinade", kind: "app", domains: ["marinade.finance"], labels: ["marinade"], what: "a Solana staking app" },
  { name: "Drift", kind: "app", domains: ["drift.trade"], labels: ["drift"], what: "a Solana trading app" },
  { name: "Jito", kind: "app", domains: ["jito.network"], labels: ["jito"], what: "a Solana staking app" },
  // Rede's own website and API, which sit on free hosts until it has its own domain.
  { name: "Rede", kind: "app", domains: ["tryrede.vercel.app", "reved-api.eddyudotong.workers.dev"], labels: [], what: "this scam checker" },
  { name: "Solana Mobile", kind: "app", domains: ["solanamobile.com"], labels: ["solanamobile", "seeker", "skr"], what: "the maker of the Seeker phone and SKR" },
  { name: "Solana", kind: "app", domains: ["solana.com"], labels: ["solana"], what: "the Solana network's own site" },
  { name: "Revolut", kind: "app", domains: ["revolut.com"], labels: ["revolut"], what: "a bank app that also sells crypto" },
  { name: "Cash App", kind: "app", domains: ["cash.app"], labels: ["cashapp"], what: "a payments app that also sells bitcoin" },
  { name: "Solana Foundation", kind: "app", domains: ["solana.org"], labels: ["solanafoundation"], what: "the Solana Foundation's site, which runs its grants" },
  { name: "Superteam", kind: "app", domains: ["superteam.fun"], labels: ["superteam"], what: "Solana's builder community, whose Earn board pays bounties" },
  { name: "Bonk", kind: "app", domains: ["bonkcoin.com"], labels: ["bonk"], what: "the BONK coin's own site" },
  { name: "dogwifhat", kind: "app", domains: ["dogwifcoin.org"], labels: ["dogwifhat", "dogwifcoin"], what: "the WIF coin's own site" },
  // Sites people check prices and transactions on: real ones shouldn't read as unknown.
  { name: "CoinGecko", kind: "app", domains: ["coingecko.com"], labels: ["coingecko"], what: "a crypto price site" },
  { name: "GeckoTerminal", kind: "app", domains: ["geckoterminal.com"], labels: ["geckoterminal"], what: "a crypto price site" },
  { name: "CoinMarketCap", kind: "app", domains: ["coinmarketcap.com"], labels: ["coinmarketcap"], what: "a crypto price site" },
  { name: "DEX Screener", kind: "app", domains: ["dexscreener.com"], labels: ["dexscreener"], what: "a crypto price site" },
  { name: "Birdeye", kind: "app", domains: ["birdeye.so"], labels: [], what: "a crypto price site" },
  { name: "Solscan", kind: "app", domains: ["solscan.io"], labels: ["solscan"], what: "a Solana block explorer" },
  { name: "Solana FM", kind: "app", domains: ["solana.fm"], labels: [], what: "a Solana block explorer" },
  { name: "Squads", kind: "app", domains: ["squads.so", "squads.xyz"], labels: ["squads"], what: "a Solana multisig app" },
  { name: "Hyperliquid", kind: "app", domains: ["hyperliquid.xyz", "hyperfoundation.org"], labels: ["hyperliquid"], what: "a trading app" },
  { name: "Etherscan", kind: "app", domains: ["etherscan.io"], labels: ["etherscan"], what: "an Ethereum block explorer" },
  { name: "WalletConnect", kind: "app", domains: ["walletconnect.com", "walletconnect.network", "reown.com"], labels: ["walletconnect"], what: "the protocol wallets use to connect to apps" },
  { name: "Tether", kind: "app", domains: ["tether.to"], labels: ["tether", "usdt"], what: "the issuer of USDT" },
  { name: "Circle", kind: "app", domains: ["circle.com"], labels: ["usdc"], what: "the issuer of USDC" },
  // Well-known sites that aren't exchanges. Listing them stops near spellings of exchange names
  // and CoinGecko entries that point at them (a DEX filed under x.com or bitcoin.com) from
  // misnaming them. Labels stay empty: they're not checked for imitations.
  { name: "Bitcoin.org", kind: "app", domains: ["bitcoin.org"], labels: [], what: "the original Bitcoin information site" },
  { name: "Bitcoin.com", kind: "app", domains: ["bitcoin.com"], labels: [], what: "a crypto news and wallet site" },
  { name: "Ethereum.org", kind: "app", domains: ["ethereum.org"], labels: [], what: "the Ethereum network's own site" },
  { name: "X", kind: "app", domains: ["x.com", "twitter.com"], labels: [], what: "a social network", userContent: true },
  { name: "Telegram", kind: "app", domains: ["telegram.org", "t.me"], labels: [], what: "a messaging app", userContent: true },
  { name: "Discord", kind: "app", domains: ["discord.com", "discord.gg"], labels: [], what: "a chat app", userContent: true },
  { name: "GitHub", kind: "app", domains: ["github.com"], labels: [], what: "a code hosting site", userContent: true },
  { name: "Medium", kind: "app", domains: ["medium.com"], labels: [], what: "a blogging site", userContent: true },
  { name: "Linktree", kind: "app", domains: ["linktr.ee"], labels: [], what: "a link page site", userContent: true },
  { name: "OKCoin", kind: "app", domains: ["okcoin.com"], labels: [], what: "a crypto exchange, now part of OKX" },
  // Big sites whose subdomains carry other names (gemini.google.com, aws.amazon.com).
  { name: "Google", kind: "app", domains: ["google.com"], labels: [], what: "Google's own site", userSubdomains: ["sites", "docs", "drive", "forms", "groups", "script"] },
  { name: "YouTube", kind: "app", domains: ["youtube.com", "youtu.be"], labels: [], what: "a video site", userContent: true },
  { name: "Apple", kind: "app", domains: ["apple.com", "icloud.com"], labels: [], what: "Apple's own site" },
  { name: "Microsoft", kind: "app", domains: ["microsoft.com", "live.com", "office.com"], labels: [], what: "Microsoft's own site" },
  { name: "Amazon", kind: "app", domains: ["amazon.com"], labels: [], what: "Amazon's own site" },
  { name: "Wikipedia", kind: "app", domains: ["wikipedia.org"], labels: [], what: "an encyclopedia" },
  { name: "WhatsApp", kind: "app", domains: ["whatsapp.com", "wa.me", "chat.whatsapp.com"], labels: [], what: "a messaging app", userContent: true },
  { name: "Facebook", kind: "app", domains: ["facebook.com", "fb.com", "messenger.com"], labels: [], what: "a social network", userContent: true },
  { name: "Instagram", kind: "app", domains: ["instagram.com"], labels: [], what: "a social network", userContent: true },
  { name: "TikTok", kind: "app", domains: ["tiktok.com"], labels: [], what: "a video app", userContent: true },
  { name: "Reddit", kind: "app", domains: ["reddit.com"], labels: [], what: "a forum site", userContent: true },
  { name: "LinkedIn", kind: "app", domains: ["linkedin.com"], labels: [], what: "a social network", userContent: true },
  // Free hosting: anyone gets name.vercel.app or name.github.io in a minute, so scam pages live here.
  { name: "Vercel", kind: "app", domains: ["vercel.app"], labels: [], what: "a free web host", userContent: true },
  { name: "Netlify", kind: "app", domains: ["netlify.app"], labels: [], what: "a free web host", userContent: true },
  { name: "GitHub Pages", kind: "app", domains: ["github.io"], labels: [], what: "a free web host", userContent: true },
  { name: "Cloudflare Pages", kind: "app", domains: ["pages.dev", "workers.dev"], labels: [], what: "a free web host", userContent: true },
  { name: "Firebase", kind: "app", domains: ["web.app", "firebaseapp.com"], labels: [], what: "a free web host", userContent: true },
  { name: "Blogger", kind: "app", domains: ["blogspot.com"], labels: [], what: "a free blog host", userContent: true },
  { name: "Wix", kind: "app", domains: ["wixsite.com"], labels: [], what: "a free web host", userContent: true },
  { name: "Notion", kind: "app", domains: ["notion.site"], labels: [], what: "a free page host", userContent: true },
  { name: "GitBook", kind: "app", domains: ["gitbook.io"], labels: [], what: "a free docs host", userContent: true },
  { name: "Webflow", kind: "app", domains: ["webflow.io"], labels: [], what: "a free web host", userContent: true },
  { name: "IPFS", kind: "app", domains: ["ipfs.io", "dweb.link", "pinata.cloud", "fleek.co", "eth.limo", "eth.link"], labels: [], what: "a file network anyone can publish to", userContent: true },
  // Help desks and hiring sites give each company a subdomain. A real company uses them, and
  // so can a scammer who signs up under its name.
  { name: "Zendesk", kind: "app", domains: ["zendesk.com"], labels: [], what: "a help desk service", userContent: true, tenant: true },
  { name: "Freshdesk", kind: "app", domains: ["freshdesk.com"], labels: [], what: "a help desk service", userContent: true, tenant: true },
  { name: "BambooHR", kind: "app", domains: ["bamboohr.com"], labels: [], what: "a hiring and HR service", userContent: true, tenant: true },
  { name: "Greenhouse", kind: "app", domains: ["greenhouse.io"], labels: [], what: "a hiring service", userContent: true, tenant: true },
  { name: "Lever", kind: "app", domains: ["lever.co"], labels: [], what: "a hiring service", userContent: true, tenant: true },
  { name: "Workday", kind: "app", domains: ["myworkdayjobs.com"], labels: [], what: "a hiring service", userContent: true, tenant: true },
  { name: "Atlassian", kind: "app", domains: ["atlassian.net"], labels: [], what: "a work tools service", userContent: true, tenant: true },
  { name: "Statuspage", kind: "app", domains: ["statuspage.io"], labels: [], what: "a status page service", userContent: true, tenant: true },
  // Short links hide where they go.
  { name: "Firebase Dynamic Links", kind: "app", domains: ["page.link"], labels: [], what: "Google's link service that apps used for their own links (shut down in 2025)", userContent: true, tenant: true },
  { name: "Bitly", kind: "app", domains: ["bit.ly", "bitly.com"], labels: [], what: "a link shortener", userContent: true, shortener: true },
  { name: "TinyURL", kind: "app", domains: ["tinyurl.com"], labels: [], what: "a link shortener", userContent: true, shortener: true },
  { name: "Google Forms", kind: "app", domains: ["forms.gle"], labels: [], what: "a form maker", userContent: true },
  { name: "X", kind: "app", domains: ["t.co"], labels: [], what: "a link shortener", userContent: true, shortener: true },
  { name: "a link shortener", kind: "app", domains: ["cutt.ly", "is.gd", "rebrand.ly", "shorturl.at", "rb.gy", "tiny.cc", "ow.ly"], labels: [], what: "a link shortener", userContent: true, shortener: true },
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
