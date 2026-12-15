/**
 * Safety alerts: breaches and hacks that people get scammed after. Scammers follow every breach
 * with fake "refund", "compensation" and "move your wallet now" messages, so each alert says
 * what happened, what to do, and which messages to ignore.
 *
 * Curated by hand from reporting by established outlets; each alert links its sources. Served by
 * the API so it can be updated without a new app. Incidents reported since are picked up from
 * CoinGecko's news feed (news.ts) and merged in. The app shows "On your phone" when one of the
 * listed apps is installed.
 */
export interface SafetyAlert {
  id: string;
  /** Day it was made public, YYYY-MM-DD. */
  date: string;
  /** Short name of who was hit, as people know it. */
  who: string;
  title: string;
  /** A title short enough for one line on Home. */
  short: string;
  /** What happened, in two or three plain sentences. */
  what: string;
  /** What to do now. */
  steps: string[];
  /** Messages scammers send after this breach. */
  expect: string[];
  /** Android packages of the affected app, to tell people it's on their phone. */
  packages: string[];
  /** It hit something on Solana, so every Seeker owner hears about it, app or no app. */
  solana?: boolean;
  /** The largest loss in dollars its headlines name, if any. Small ones on Solana don't notify everyone. */
  lossUsd?: number;
  /** Picked up from the news feed (news.ts), not written by hand. */
  fromNews?: boolean;
  sources: { name: string; url: string }[];
}

export const ALERTS: SafetyAlert[] = [
  {
    id: "hylo-2026-earn-pool",
    date: "2026-12-11",
    who: "Hylo",
    title: "Hylo, a Solana stablecoin protocol, lost about $5.2 million to an exploit",
    short: "Hylo exploited on Solana",
    what:
      "An attacker used flash loans to push up the price of hyloSOL for a few seconds and drained about 9.86 million hyUSD from Hylo's Earn Pool, netting about $5.2 million. hyUSD fell below $1. Hylo paused the protocol and offered the attacker a 10% bounty to return the rest.",
    steps: [
      "If you hold hyUSD or hyloSOL, or had funds in the Earn Pool, follow Hylo's official account for what happens next.",
      "Hylo won't send you a refund link. A \"claim your compensation\" page asks you to sign a transaction that empties your wallet.",
      "Don't sign anything on a site you reached from a message or a reply under Hylo's posts.",
    ],
    expect: [
      "\"Hylo compensation\" or \"hyUSD refund\" claim sites",
      "Replies and DMs from fake Hylo support accounts",
    ],
    packages: [],
    solana: true,
    sources: [
      { name: "The Block", url: "https://theblock.co/news/defi/2026-12-12-gg-no-re-hacker-nets-5-2-million-from-solana-protocol-hylo-in-12-seconds-455033" },
      { name: "Cointelegraph", url: "https://cointelegraph.com/news/hylo-offers-10-bounty-to-recover-funds-after-986m-solana-exploit" },
      { name: "crypto.news", url: "https://crypto.news/hylo-earn-pool-9-86-million-hyusd-exploit/" },
    ],
  },
  {
    id: "safepal-2026-orders",
    date: "2026-11-28",
    who: "SafePal",
    title: "SafePal customers' names and addresses leaked, and scammers are using them",
    short: "SafePal customer data leaked",
    what:
      "A flaw in SafePal's order tracking exposed the names, addresses and contact details of people who bought SafePal devices. It was disclosed in August with 39,798 orders and widened in November by 37,542 older orders. SafePal says seed phrases and private keys were not exposed.",
    steps: [
      "Your wallet itself is not affected. Don't move funds because a message tells you to.",
      "Treat any letter, email or call about your SafePal as fake, even if it has your real name and address.",
      "Never scan a QR code from a letter or type your recovery phrase anywhere. SafePal will never ask for it.",
      "If you already entered your recovery phrase somewhere, make a new wallet and move everything to it now.",
    ],
    expect: [
      "Printed letters with a QR code asking you to \"verify\" or \"upgrade\" your device",
      "Emails or calls that know your name and address and claim to be SafePal support",
    ],
    packages: ["io.safepal.wallet"],
    sources: [
      { name: "The Block", url: "https://www.theblock.co/news/business/2026-08-16-wallet-provider-safepal-says-data-breach-exposed-personal-info-of-nearly-40000-customers-411934" },
      { name: "CoinDesk", url: "https://www.coindesk.com/tech/2026/08/16/crypto-wallet-safepal-reveals-a-data-breach-exposing-nearly-40-000-customers-order-info" },
      { name: "crypto.news", url: "https://crypto.news/safepal-data-breach-37542-order-records/" },
    ],
  },
  {
    id: "binance-2026-hot-wallet",
    date: "2026-10-29",
    who: "Binance",
    title: "Binance hot wallets hacked; withdrawals paused, then restored",
    short: "Binance hot wallets hacked",
    what:
      "Attackers sent billions of dollars out of Binance's hot wallets on 29 October, with reported losses between about $5.7 and $6.3 billion. Binance paused deposits and withdrawals, restored them in stages from 1 November, and said it would cover user losses.",
    steps: [
      "Your Binance balance is covered by Binance. There is nothing to claim and no fee to pay.",
      "Only trust announcements inside the Binance app or on binance.com, typed by hand.",
      "Ignore anyone offering to \"recover\" or \"speed up\" a withdrawal for a fee.",
    ],
    expect: [
      "\"Binance compensation\" or \"refund\" links asking you to connect a wallet",
      "Fake support agents on Telegram or WhatsApp asking for a release or unlock fee",
      "Look-alike sites such as binance-support or binance-refund domains",
    ],
    packages: ["com.binance.dev"],
    sources: [
      { name: "Bloomberg", url: "https://www.bloomberg.com/news/articles/2026-10-29/binance-founder-says-possible-hack-of-exchange-bitcoin-falls" },
      { name: "CNN", url: "https://www.cnn.com/2026/10/30/tech/binance-crypto-heist-hnk-intl" },
    ],
  },
  {
    id: "ledger-cryptobilis-2026",
    date: "2026-10-09",
    who: "Ledger (bought from CryptoBilis)",
    title: "Thefts from Ledger devices sold by one reseller",
    short: "Thefts from resold Ledger devices",
    what:
      "Ledger warned customers who bought devices from the reseller CryptoBilis after suspected thefts of over $86 million in Southeast Asia. How the thefts happened has not been confirmed.",
    steps: [
      "Only buy hardware wallets directly from the maker.",
      "If yours came from CryptoBilis, don't set it up. If you already use it, move your funds to a new Ledger with a new recovery phrase.",
      "A device that arrives with a recovery phrase already written down is a scam. Never use it.",
    ],
    expect: ["Messages offering a free \"replacement\" device or asking you to \"re-verify\" your Ledger"],
    packages: ["com.ledger.live"],
    sources: [{ name: "The Coin Republic", url: "https://www.thecoinrepublic.com/2026/10/09/ledger-wallet-hack-probe-intensifies-after-86m-in-suspected-crypto-theft/" }],
  },
  {
    id: "coldcard-2026-firmware",
    date: "2026-08-05",
    who: "Coldcard",
    title: "Coldcard firmware flaw: move bitcoin from seeds made on the device",
    short: "Coldcard seed flaw: move your bitcoin",
    what:
      "A flaw in Coldcard hardware wallets led to bitcoin being drained from wallets whose seed was generated on the device. Reported losses range from $38 million to over $100 million. Coinkite told affected users to move their funds.",
    steps: [
      "If your seed was generated on a Coldcard, move your bitcoin to a new wallet with a new seed now.",
      "Follow only Coinkite's own instructions, from coinkite.com.",
    ],
    expect: ["Fake \"firmware update\" files or links", "Offers to check or recover your Coldcard for a fee"],
    packages: [],
    sources: [
      { name: "CBC News", url: "https://www.cbc.ca/news/world/bitcoin-coinkite-security-hack-9.7295582" },
      { name: "Fox Business", url: "https://www.foxbusiness.com/fox-news-tech/coldcard-wallet-attack-drains-up-89m-bitcoin-from-1200-addresses" },
    ],
  },
  {
    id: "trust-wallet-2025-extension",
    date: "2025-12-26",
    who: "Trust Wallet (browser extension)",
    title: "A bad Trust Wallet extension update stole about $7 million",
    short: "Trust Wallet extension theft",
    what:
      "A compromised update to the Trust Wallet Chrome extension drained wallets. Users of the extension were told to move their funds to a new wallet with a new recovery phrase.",
    steps: [
      "If you used the Trust Wallet extension then, use a new wallet with a new recovery phrase.",
      "Install wallet extensions only from the official store link on the maker's site.",
    ],
    expect: ["\"Trust Wallet refund\" forms asking for your recovery phrase"],
    packages: ["com.wallet.crypto.trustapp"],
    sources: [{ name: "BleepingComputer", url: "https://www.bleepingcomputer.com/news/security/trust-wallet-confirms-extension-hack-led-to-7-million-crypto-theft/" }],
  },
];

/** Advice that holds after every breach. */
export const BASICS: string[] = [
  "No real support team asks for your recovery phrase. Anyone who does is stealing.",
  "Your real name and address in a message doesn't make it real: leaked customer data is sold.",
  "Type your exchange's address yourself. Don't follow links in messages, even urgent ones.",
  "Read what you sign. A real airdrop or refund never needs you to approve a transaction you didn't expect.",
  "Buy hardware wallets only from the maker, and never use one that comes with a phrase written down.",
  "Keep savings somewhere that makes you wait, like Rede's vault, and spend from a small wallet.",
];

/** Newest first: the hand-written alerts plus any picked up from the news (news.ts). */
export function latestAlerts(limit = 20, fromNews: SafetyAlert[] = []) {
  const alerts = [...ALERTS, ...fromNews].sort((a, b) => b.date.localeCompare(a.date)).slice(0, limit);
  return { updated: alerts[0]?.date ?? null, alerts, basics: BASICS };
}
