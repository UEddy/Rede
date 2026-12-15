import { beforeEach, describe, expect, it } from "vitest";
import { checkClaim } from "../src/claims.js";
import { CoinGecko } from "../src/coingecko.js";
import { imitates, parseSite } from "../src/domain.js";
import { buildRegistry, checkPlatform, domainAgeDays, resetRdapCache, type CgExchange } from "../src/platform.js";
import { walletValue } from "../src/wallet.js";
import { BONK, coingeckoRoutes, fixture, mockFetch, RECORDED_AT, type Route } from "./mock.js";

const exchanges: CgExchange[] = [1, 2, 3, 4].flatMap((p) => fixture(`exchanges_p${p}.json`));
const registry = buildRegistry(exchanges);
const noAge = async () => null;

function cg(routes: Route[] = coingeckoRoutes) {
  const f = mockFetch(routes);
  return { cg: new CoinGecko({ allowPublicFallback: true, fetch: f }), f };
}

describe("parseSite", () => {
  it("reads addresses in every form people paste them", () => {
    expect(parseSite("binance.com")?.domain).toBe("binance.com");
    expect(parseSite("https://www.binance.com/en/login")?.domain).toBe("binance.com");
    expect(parseSite("go to https://coinbase.secure-verify.io/login now")?.subdomain).toBe("coinbase");
    expect(parseSite("bіnance.com")?.punycode).toBe(true); // Cyrillic і
    expect(parseSite("not a site")).toBeNull();
    expect(parseSite("localhost")).toBeNull();
  });
});

describe("real sites", () => {
  it("never calls a well-known real site a fake", async () => {
    // Each of these was once flagged: a near spelling of an exchange (bitcoin and Hotcoin,
    // github and Bitkub, bing and BingX, zoom and Zoomex, base and BTSE), a moved domain
    // (gate.io), or a CoinGecko entry filed under a big site (x.com, bitcoin.com).
    for (const site of [
      "gate.io", "gate.com", "htx.com", "bitcoin.org", "bitcoin.com", "github.com", "x.com", "twitter.com",
      "bing.com", "zoom.us", "base.org", "ethereum.org", "t.me", "discord.com", "medium.com", "squads.so",
    ]) {
      const r = await checkPlatform(site, registry, noAge);
      expect(r.verdict, site).not.toBe("impersonation");
    }
    expect((await checkPlatform("bitcoin.com", registry, noAge)).headline).toBe("This is the real Bitcoin.com website.");
  });

  it("doesn't vouch for a page anyone can make", async () => {
    // A "Binance Support" Telegram chat still opens t.me. Calling that real would vouch for the scammer.
    for (const site of ["t.me/binance_support_help", "https://x.com/phantom_airdrop", "discord.gg/abc", "linktr.ee/claim", "github.com/a/b", "medium.com/@x"]) {
      const r = await checkPlatform(site, registry, noAge);
      expect(r.verdict, site).toBe("user_content");
      expect(r.headline, site).toMatch(/^A link on .+\. Anyone can make one/);
    }
  });

  it("knows big sites whose subdomains carry other names", async () => {
    // Gemini is an exchange, and Google's AI. gemini.google.com is Google's.
    const r = await checkPlatform("gemini.google.com", registry, noAge);
    expect(r.verdict).toBe("known_app");
    expect((await checkPlatform("https://docs.google.com/forms/d/abc", registry, noAge)).verdict).toBe("user_content");
    expect((await checkPlatform("sites.google.com/view/binance-help", registry, noAge)).verdict).toBe("user_content");
  });

  it("answers short links and free hosts without vouching for them", async () => {
    const short = await checkPlatform("bit.ly/3xYz", registry, noAge);
    expect(short.verdict).toBe("user_content");
    expect(short.headline).toBe("A short link hides where it goes. Rede can't check it until it's opened.");
    for (const site of ["wa.me/2348000000", "gateway.pinata.cloud/ipfs/Qm", "my-blog.vercel.app", "someone.github.io"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("user_content");
    }
    // A brand's name with a scammer's word on a free host, or the bare name on a host where
    // anyone can claim it, is a copy.
    for (const site of ["phantom-claim.vercel.app", "binance.netlify.app", "seekerdrop.pages.dev", "binance-support.github.io"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("impersonation");
    }
    // Brands publish docs and tools on GitHub Pages: those only say whose name they use.
    for (const site of ["binance-docs.github.io", "bybit-exchange.github.io", "metamask.github.io"]) {
      const r = await checkPlatform(site, registry, noAge);
      expect(r.verdict, site).toBe("not_tracked");
      expect(r.headline, site).toMatch(/^Uses .+ name on GitHub Pages, but isn't /);
    }
  });

  it("leaves old sites with a brand's name and an ordinary word alone", async () => {
    const old = async () => 13 * 365;
    for (const site of ["crypto-news.com", "kraken-rum.com"]) {
      expect((await checkPlatform(site, registry, old)).verdict, site).toBe("not_tracked");
    }
    // An old domain with a scammer's word added is still a fake.
    expect((await checkPlatform("binance-support.com", registry, old)).verdict).toBe("impersonation");
    // So is a new one with a brand that isn't an everyday word.
    expect((await checkPlatform("binance-rum.com", registry, async () => 20)).verdict).toBe("impersonation");
  });

  it("softens a brand's name on a domain registered years ago", async () => {
    const old = async () => 3140; // kraken.app: registered in 2017
    const r = await checkPlatform("kraken.app", registry, old);
    expect(r.verdict).toBe("not_tracked");
    expect(r.headline).toBe("Uses Kraken's name, but isn't kraken.com.");
    // A new one is still a fake. An old typo domain is only flagged as a look-alike: it has
    // been parked for years, and real sites share such names (tobit.com, ibank.com).
    expect((await checkPlatform("kraken.app", registry, async () => 40)).verdict).toBe("impersonation");
    const typo = await checkPlatform("krakken.com", registry, old);
    expect(typo.verdict).toBe("not_tracked");
    expect(typo.headline).toBe("Looks like Kraken, but isn't kraken.com.");
    // Unless it carries a scammer's word or another alphabet's letters.
    expect((await checkPlatform("kraken-support.com", registry, old)).verdict).toBe("impersonation");
    expect((await checkPlatform("xn--bnance-pvf.com", registry, old)).verdict).toBe("impersonation");
  });

  it("doesn't call ordinary words and busy sites fakes", async () => {
    // Each was once a "Fake": one edit from a brand (phone and Pionex, orbit and Ourbit), a brand
    // inside a word (investigate holds gate, ambitious holds bitlo), or a brand with a common word.
    // Found by running 274,804 English words and the 100,000 most visited domains through the check.
    for (const site of [
      "phone.com", "table.com", "orbit.com", "radius.com", "gaming.com", "finance.com", "balance.com", "debit.com",
      "condo.com", "valor.com", "gates.com", "toolkit.com", "paris.com", "tenor.com", "marine.com", "blank.com",
      "bluish.com", "investigate.com", "ambitious.com", "juno.com", "cryptopro.ru", "paygate.co.za", "xboxlive.com",
      "auth-gateway.net", "ibanking-services.com", "ocra.com", "ualr.edu", "05188.com", "crypto-news.com",
      "jupiter-hotel.com", "backpack-store.com", "orca-whales.org", "drift-boats.com", "okcoin.com", "seker.com",
      "ledgerwallet.com", "coinbase.bamboohr.com", "solanabeach.io", "phantoms.com",
    ]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).not.toBe("impersonation");
    }
  });

  it("calls a big site's name in another alphabet's letters a fake", async () => {
    // аpple.com with a Cyrillic "а", and the all-Cyrillic xn--80ak6aa92e.com.
    for (const site of ["аpple.com", "xn--80ak6aa92e.com", "gооgle.com"]) {
      expect((await checkPlatform(site, registry, async () => 4000)).verdict, site).toBe("impersonation");
    }
    expect((await checkPlatform("apple.com", registry, noAge)).verdict).toBe("known_app");
  });

  it("is unsure, not certain, about a short or everyday name on another domain", async () => {
    // orcca.org and jiito.net are real sites; a doubled letter on a four-letter name proves little.
    // With no age to go on it says to be careful, not that it's fake.
    for (const site of ["orcca.org", "jiito.net", "drift.com", "bitflyer.jp", "seeker.com"]) {
      const r = await checkPlatform(site, registry, noAge);
      expect(r.verdict, site).toBe("lookalike");
      expect(r.headline, site).toMatch(/^(Uses .+'s name|Looks like .+), but isn't /);
    }
    // A new one is a fake.
    expect((await checkPlatform("orcca.org", registry, async () => 30)).verdict).toBe("impersonation");
    // A vowel added next to a vowel reads as English spelling, so it isn't a match at all.
    for (const site of ["whitebait.com"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("not_tracked");
      expect((await checkPlatform(site, registry, noAge)).headline, site).toBe("Not a known exchange or app.");
    }
  });

  it("calls a domain registered before the exchange opened a look-alike, not a fake", async () => {
    // tobit.com is 31 years old; Toobit opened in 2022.
    const r = await checkPlatform("tobit.com", registry, async () => 31 * 365);
    expect(r.verdict).toBe("not_tracked");
    expect(r.headline).toMatch(/^Looks like Toobit, but isn't /);
  });

  it("still catches the copies", async () => {
    for (const site of ["binnance.com", "coinbsae.com", "gate-io.com", "gateio-support.com", "bitgett.com", "bingxx.com", "phantom-app.org",
      "phantomwallet.app", "solflarewallet.com", "jupiterexchange.io", "bybitglobal.com", "seekerdrop.com", "hyperliquid-app.com",
      "bitstap.com", "cryptocom-app.net", "ledger-recover.com", "krakenfx-support.com", "phanttom.app", "metamask-restore.io",
      "pumpfun-presale.io", "drift-claim.app", "support-binance.com", "coinbase.secure-login.net", "solana-mobile.claims",
      "solana-airdrop.com", "solana-claim.app", "solanawallet-verify.com", "seeker-genesis.com", "seekergenesis.claims",
      "ledger-live.app", "ledgerlive-update.com", "binanace.com", "usdc-claim.com", "tether-airdrop.com", "walletconnect-rectify.com"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("impersonation");
    }
  });
});

describe("imitates", () => {
  it("catches typos, look-alike letters and brand-plus-bait names", () => {
    expect(imitates("c0inbase", "coinbase")?.reason).toBe("homoglyph");
    expect(imitates("xn--bnance-pvf", "binance")?.reason).toBe("homoglyph");
    expect(imitates("krakken", "kraken")?.reason).toBe("typo");
    expect(imitates("binance-support", "binance")?.reason).toBe("brand-plus-words");
    expect(imitates("coinbase", "coinbase")).toBeNull();
    // Real words a letter or two from a brand are not copies: finance, phone (Pionex), orbit (Ourbit).
    expect(imitates("finance", "binance")).toBeNull();
    expect(imitates("phone", "pionex")).toBeNull();
    expect(imitates("orbit", "ourbit")).toBeNull();
    expect(imitates("ambitious", "bitlo")).toBeNull();
    // Typo shapes still are: a doubled letter, two swapped, one of a double dropped, a look-alike letter.
    expect(imitates("binnance", "binance")?.reason).toBe("typo");
    expect(imitates("coinbsae", "coinbase")?.reason).toBe("typo");
    expect(imitates("trustwalet", "trustwallet")?.reason).toBe("typo");
    expect(imitates("phantonn", "phantom")?.reason).toBe("typo");
    expect(imitates("weather", "binance")).toBeNull();
  });
});

describe("checkPlatform (F5)", () => {
  it("knows every exchange CoinGecko tracks", () => {
    expect(registry.count).toBe(898);
    expect(registry.byDomain.get("coinbase.com")?.id).toBe("gdax");
  });

  it("confirms the real exchange", async () => {
    const r = await checkPlatform("https://www.coinbase.com/signin", registry, noAge);
    expect(r.verdict).toBe("known_exchange");
    expect(r.exchange?.name).toBe("Coinbase Exchange");
    expect(r.reasons.join(" ")).toMatch(/never call or message you first/);
  });

  it.each([
    ["c0inbase.com", "homoglyph"],
    ["xn--bnance-pvf.com", "homoglyph"],
    ["krakken.com", "typo"],
    ["binance-support.net", "brand-plus-words"],
    ["kraken.app", "other-domain"],
    ["https://coinbase.secure-verify.io/login", "brand-in-subdomain"],
  ])("flags %s as an imitation (%s)", async (url, reason) => {
    const r = await checkPlatform(url, registry, async () => 12);
    expect(r.verdict).toBe("impersonation");
    expect(r.imitates?.reason).toBe(reason);
    expect(r.reasons.join(" ")).toMatch(/registered 12 days ago/);
  });

  it("says when a site is not a tracked exchange", async () => {
    const r = await checkPlatform("https://quantumprofit-ai.io/dashboard", registry, async () => 40);
    expect(r.verdict).toBe("not_tracked");
    expect(r.headline).toBe("Not a known exchange or app.");
  });

  it.each([
    ["jup.ag", "Jupiter"],
    ["https://station.jup.ag/swap", "Jupiter"],
    ["https://swap.pump.fun", "Pump.fun"],
    ["phantom.app", "Phantom"],
    ["solflare.com", "Solflare"],
    ["www.coingecko.com/en/coins/solana", "CoinGecko"],
    ["dexscreener.com/solana", "DEX Screener"],
    ["solscan.io/tx/abc", "Solscan"],
  ])("names the real wallet or app behind %s, not a pool that shares its domain", async (url, name) => {
    const r = await checkPlatform(url, registry, noAge);
    expect(r.verdict).toBe("known_app");
    expect(r.app?.name).toBe(name);
  });

  it.each([
    ["okx-earn.app", "OKX"],
    ["phantom-app.org", "Phantom"],
    ["solfIare.com", "Solflare"],
    ["jupiter-airdrop.com", "Jupiter"],
    ["pump-fun.app", "Pump.fun"],
    ["l3dger.com", "Ledger"],
    ["seeker-claim.xyz", "Solana Mobile"],
    ["skr-claim.io", "Solana Mobile"],
    ["claim-skr.app", "Solana Mobile"],
    ["coingeck0.com", "CoinGecko"],
    ["solscan-verify.io", "Solscan"],
  ])("flags %s as imitating %s", async (url, name) => {
    const r = await checkPlatform(url, registry, noAge);
    expect(r.verdict).toBe("impersonation");
    expect(r.imitates?.name).toBe(name);
  });

  it("calls a brand's name on another ending fake when it's new, and only names it when the age is unknown", async () => {
    expect((await checkPlatform("okx.app", registry, async () => 20)).verdict).toBe("impersonation");
    const unknown = await checkPlatform("biconomy.io", registry, noAge);
    expect(unknown.verdict).toBe("lookalike");
    expect(unknown.headline).toBe("Uses Biconomy.com's name, but isn't biconomy.com.");
    // Registered years ago, it's most likely the brand's own or an unrelated real site.
    expect((await checkPlatform("biconomy.io", registry, async () => 3000)).verdict).toBe("not_tracked");
  });

  it("says to be careful with a wallet or Solana app's name on another ending when its age is unknown", async () => {
    for (const site of ["phantom.co", "metamask.app", "solanamobile.app", "magiceden.app", "binance.me", "coinbase.pro", "orca.finance", "ledgerlive.com"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("lookalike");
    }
  });

  it("catches a coin's ticker with scam words, and a brand's address put in front of another", async () => {
    for (const [site, name] of [
      ["sol-airdrop.com", "Solana"], ["claim-sol.org", "Solana"], ["claimsol.com", "Solana"], ["skrdrop.app", "Solana Mobile"],
      ["jup-airdrop.com", "Jupiter"], ["circle.com-claim.xyz", "Circle"], ["phantom.app-verify.net", "Phantom"],
    ]) {
      const r = await checkPlatform(site!, registry, noAge);
      expect(r.verdict, site).toBe("impersonation");
      expect(r.imitates?.name, site).toBe(name);
    }
    // Everyday words that start with a ticker are left alone.
    for (const site of ["solar.com", "solid.com", "console.com", "soul-claim.com", "solidus.com"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("not_tracked");
    }
  });

  it("catches a brand with a product word on a new domain", async () => {
    for (const site of ["kraken-pro.net", "solana-labs.net", "okxweb3.com", "seekerphone.xyz", "drift-protocol.io"]) {
      expect((await checkPlatform(site, registry, async () => 120)).verdict, site).toBe("impersonation");
      // Unknown age: it says whose name it uses. Years old: a real business, left alone.
      expect((await checkPlatform(site, registry, noAge)).headline, site).toMatch(/^Uses .+ name, but isn't /);
      expect((await checkPlatform(site, registry, async () => 3000)).headline, site).toBe("Not a known exchange or app.");
    }
  });

  it("knows Rede's own website and API, though they sit on free hosts", async () => {
    for (const site of ["tryrede.vercel.app", "https://reved-api.eddyudotong.workers.dev/health"]) {
      const r = await checkPlatform(site, registry, noAge);
      expect(r.verdict, site).toBe("known_app");
      expect(r.app?.name, site).toBe("Rede");
    }
    expect((await checkPlatform("rede.vercel.app", registry, noAge)).verdict).toBe("user_content");
  });

  it("sees through an address hidden before an @", async () => {
    const r = await checkPlatform("https://binance.com@evil-login.io/verify", registry, noAge);
    expect(r.verdict).toBe("impersonation");
    expect(r.domain).toBe("evil-login.io");
    expect(r.imitates?.name).toBe("Binance");
    expect(r.imitates?.reason).toBe("hidden-before-at");
    expect(r.reasons[0]).toMatch(/really opens evil-login\.io/);
    const plain = await checkPlatform("https://user@example.org", registry, noAge);
    expect(plain.verdict).toBe("impersonation");
    expect(plain.imitates).toBeUndefined();
  });

  it.each(["pumpkin.com", "jump.com", "tensorflow.org", "orcas.org", "skrill.com", "seekers.org"])("leaves ordinary words like %s alone", async (url) => {
    expect((await checkPlatform(url, registry, noAge)).verdict).toBe("not_tracked");
  });

  it("rejects text without an address", async () => {
    expect((await checkPlatform("hello", registry, noAge)).verdict).toBe("invalid");
  });
});

describe("checkClaim (F6)", () => {
  it("catches a price SOL never traded at", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", price: 312.4, date: "2026-12-02" }, RECORDED_AT);
    expect(r.verdict).toBe("fake_price");
    expect(r.coin?.id).toBe("solana");
    expect(r.real!.high).toBeLessThan(100);
  });

  it("says how far under the real range a low entry price is", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", price: 20, date: "2026-12-02" }, RECORDED_AT);
    expect(r.verdict).toBe("fake_price");
    expect(r.headline).toMatch(/so the screen shows \d+% under the lowest real price\.$/);
  });

  it("accepts a price that matches the chart", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "solana", price: 60, date: "2026-12-09" }, RECORDED_AT);
    expect(r.verdict).toBe("consistent");
  });

  it("catches an inflated gain", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", gainPct: 38, side: "long", since: "2026-11-15" }, RECORDED_AT);
    expect(r.verdict).toBe("inflated_gain");
    expect(r.real!.changePct!).toBeLessThan(0);
    expect(r.headline).toMatch(/even buying at the bottom and selling at the top, SOL moved at most 16\.9% since 2026-11-15\.$/);
  });

  it("doesn't call a real short a fake: SOL fell, so a short could gain", async () => {
    const { cg: c } = cg();
    // SOL fell about 29% from its high in this window: a 20x short showing +500% is possible.
    const real = await checkClaim(c, { asset: "SOL", gainPct: 25, leverage: 20, side: "short", since: "2026-11-15" }, RECORDED_AT);
    expect(real.verdict).toBe("consistent");
    const fake = await checkClaim(c, { asset: "SOL", gainPct: 60, leverage: 20, side: "short", since: "2026-11-15" }, RECORDED_AT);
    expect(fake.verdict).toBe("inflated_gain");
    expect(fake.headline).toMatch(/^The screen shows \+1200% at 20x short, which needs SOL to fall 60\.0%, but even shorting at the top and closing at the bottom, SOL moved at most 29\.4%/);
    // With no side on the screen, either direction counts.
    expect((await checkClaim(c, { asset: "SOL", gainPct: 25, since: "2026-11-15" }, RECORDED_AT)).verdict).toBe("consistent");
  });

  it("checks a dateless entry price against the whole period since", async () => {
    const { cg: c } = cg();
    const ok = await checkClaim(c, { asset: "SOL", price: 60, since: "2026-11-15" }, RECORDED_AT);
    expect(ok.verdict).toBe("consistent");
    expect(ok.real!.from).toBe("2026-11-15");
    const fake = await checkClaim(c, { asset: "SOL", price: 182.4, since: "2026-11-15" }, RECORDED_AT);
    expect(fake.verdict).toBe("fake_price");
    // No date on the screen: it says "hasn't traded since", not "never".
    expect(fake.headline).toMatch(/^SOL hasn't traded at \$182\.40 since 2026-11-15/);
  });

  it("quotes a leveraged gain as the screen showed it", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", gainPct: 34.8, leverage: 20, side: "long", since: "2026-11-15" }, RECORDED_AT);
    expect(r.verdict).toBe("inflated_gain");
    expect(r.headline).toMatch(/^The screen shows \+696% at 20x long, which needs SOL to rise 34\.8%/);
    expect(r.real!.from).toBe("2026-11-15");
  });

  it("ends a dated gain on its date, not today", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "SOL", gainPct: 60, side: "long", date: "2026-11-25" }, RECORDED_AT);
    expect(r.verdict).toBe("inflated_gain");
    expect(r.real!.to).toBe("2026-11-25");
    expect(r.headline).toMatch(/moved at most \d+\.\d% from 2026-1\d-\d\d to 2026-11-25\.$/);
  });

  it("reads prices older than a year from the range endpoint", async () => {
    const { cg: c, f } = cg();
    const ok = await checkClaim(c, { asset: "SOL", price: 190, date: "2024-03-16" }, RECORDED_AT);
    expect(ok.verdict).toBe("consistent");
    expect(ok.real!.from).toBe("2024-03-16");
    expect(ok.real!.to).toBe("2024-03-16");
    expect(f.calls.some((u) => u.includes("/market_chart/range?") && u.includes("from=1710460800"))).toBe(true);
    const fake = await checkClaim(c, { asset: "SOL", price: 420, date: "2024-03-16" }, RECORDED_AT);
    expect(fake.verdict).toBe("fake_price");
  });

  it("flags coins CoinGecko doesn't list", async () => {
    const { cg: c } = cg();
    const r = await checkClaim(c, { asset: "QTMX", price: 4.2 }, RECORDED_AT);
    expect(r.verdict).toBe("unknown_asset");
  });
});

describe("walletValue (F4)", () => {
  const owner = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
  const rpc: Route = [
    /api\.mainnet-beta\.solana\.com/,
    (_u, init) => {
      const { method, params } = JSON.parse(String(init!.body));
      if (method === "getBalance") return { jsonrpc: "2.0", id: 1, result: { value: 2_500_000_000 } };
      const legacy = params[1].programId.startsWith("Tokenkeg");
      const accounts = legacy
        ? [{ account: { data: { parsed: { info: { mint: BONK, tokenAmount: { uiAmount: 10_000_000 } } } } } }]
        : [];
      return { jsonrpc: "2.0", id: 1, result: { value: accounts } };
    },
  ];

  it("prices SOL and tokens through CoinGecko", async () => {
    const { cg: c, f } = cg([rpc, ...coingeckoRoutes]);
    const v = await walletValue(c, f, "https://api.mainnet-beta.solana.com", owner, "usd");
    expect(v.sol).toBe(2.5);
    // 2.5 SOL × $60.80 + 10M BONK × $0.0000019
    expect(v.totalUsd).toBeCloseTo(2.5 * 60.8049 + 10_000_000 * 0.000001904, 1);
    expect(v.holdings[0].mint).toBe("So11111111111111111111111111111111111111112");
  });

  it("converts to the user's currency", async () => {
    const { cg: c, f } = cg([rpc, ...coingeckoRoutes]);
    const v = await walletValue(c, f, "https://api.mainnet-beta.solana.com", owner, "NGN");
    expect(v.currency).toBe("ngn");
    expect(v.total / v.totalUsd).toBeCloseTo(81403 / 59.62, 0);
  });

  it("uses CoinGecko's wallet balances with a Pro key, without any RPC call", async () => {
    const f = mockFetch([[/pro-api\.coingecko\.com\/api\/v3\/onchain\/wallets\/.+\/balances\?networks=solana/, () => fixture("cg_wallet_balances.json")]]);
    const c = new CoinGecko({ apiKey: "k", fetch: f });
    const v = await walletValue(c, f, "https://rpc.invalid", owner, "usd");
    expect(v.sol).toBeCloseTo(72.043, 3);
    expect(v.totalUsd).toBeCloseTo(4299.55 + 19, 2);
    expect(v.unpriced).toBe(1);
    expect(f.calls.some((u) => u.includes("rpc.invalid"))).toBe(false);
  });

  it("rejects a bad address", async () => {
    const { cg: c, f } = cg();
    await expect(walletValue(c, f, "x", "not-an-address")).rejects.toThrow(RangeError);
  });
});

describe("domainAgeDays", () => {
  const now = Date.parse("2026-12-10T00:00:00Z");
  const iana: Route = [
    /data\.iana\.org\/rdap\/dns\.json/,
    () => ({ services: [[["com", "net"], ["http://rdap.verisign.test/net/v1/", "https://rdap.verisign.test/net/v1/"]]] }),
  ];
  const registered = (date: string) => () => ({ events: [{ eventAction: "registration", eventDate: date }] });
  beforeEach(() => resetRdapCache());

  it("asks the registry IANA lists for the domain's TLD", async () => {
    const f = mockFetch([iana, [/rdap\.verisign\.test\/net\/v1\/domain\/binance-support\.net/, registered("2026-06-11T08:31:06Z")]]);
    expect(await domainAgeDays("binance-support.net", f, now)).toBe(181);
    expect(f.calls.some((u) => u.startsWith("https://rdap.verisign.test/"))).toBe(true);
  });

  it("follows rdap.org's redirect for TLDs IANA doesn't list", async () => {
    const f = mockFetch([
      [/data\.iana\.org/, () => ({ services: [] })],
      [/rdap\.org\/domain\/scam\.xyz/, () => new Response(null, { status: 302, headers: { location: "https://rdap.centralnic.test/domain/scam.xyz" } })],
      [/rdap\.centralnic\.test/, registered("2026-12-01T00:00:00Z")],
    ]);
    expect(await domainAgeDays("scam.xyz", f, now)).toBe(9);
  });

  it("says nothing rather than guessing when no registry answers", async () => {
    const f = mockFetch([[/data\.iana\.org/, () => new Response("", { status: 503 })], [/rdap\.org/, () => new Response("", { status: 404 })]]);
    expect(await domainAgeDays("unknown.example", f, now)).toBeNull();
  });
});


describe("Solana's own names", () => {
  it("catches copies of the Solana Foundation, Superteam and Solana coins", async () => {
    for (const [site, brand] of [
      ["solana-foundation-grant.org", "Solana Foundation"], ["solana-grants.org", "Solana"], ["superteam-earn.xyz", "Superteam"],
      ["bonk-airdrop.io", "Bonk"], ["bonkdrop.io", "Bonk"], ["wif-claim.com", "dogwifhat"], ["phantom-grant.org", "Phantom"],
    ]) {
      const r = await checkPlatform(site, registry, noAge);
      expect([r.verdict, r.imitates?.name], site).toEqual(["impersonation", brand]);
    }
  });

  it("knows the real ones, and a brand's old link service isn't called fake", async () => {
    for (const site of ["solana.org", "superteam.fun", "earn.superteam.fun", "bonkcoin.com", "dogwifcoin.org", "revolut.com", "cash.app"]) {
      expect((await checkPlatform(site, registry, noAge)).verdict, site).toBe("known_app");
    }
    const link = await checkPlatform("trustwallet.page.link", registry, noAge);
    expect(link.verdict).toBe("not_tracked");
    expect(link.headline).toBe("Uses Trust Wallet's name on Firebase Dynamic Links, but isn't trustwallet.com.");
  });

  it("calls a brand made plural fake only when the domain is new", async () => {
    expect((await checkPlatform("kucoins.com", registry, async () => 30)).verdict).toBe("impersonation");
    expect((await checkPlatform("kucoins.com", registry, noAge)).verdict).toBe("lookalike");
    expect((await checkPlatform("paribus.co", registry, async () => 3000)).verdict).not.toBe("impersonation");
  });
});
