/**
 * Wallets and Solana apps that scammers copy. CoinGecko's exchange list covers exchanges and
 * trading pools, but not wallets, and it files several pools under one app's domain
 * (Humidifi and Meteora pools under jup.ag, PumpSwap under pump.fun). This short list gives
 * those domains their real names and lets reved catch imitations of wallets.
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
];
