import { describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { ALERTS } from "../src/alerts.js";
import { CoinGecko } from "../src/coingecko.js";
import { memoryLedger } from "../src/ledger.js";
import { lossOf, newsAlerts, pollNews, storyOf, type NewsItem } from "../src/news.js";
import { mockFetch, RECORDED_AT } from "./mock.js";

const item = (title: string, coins: string[] = [], source = "Crypto.news", at = "2026-12-15T08:05:08Z"): NewsItem => ({
  title,
  url: `https://example.com/${encodeURIComponent(title).slice(0, 40)}`,
  posted_at: at,
  source_name: source,
  related_coin_ids: coins,
});

describe("breaches from the news", () => {
  it("keeps headlines about a hack at a named crypto company or project", () => {
    const cases: [string, string[], string, string][] = [
      ["Etherscan Detects Unauthorized Access to Some of Its Servers", ["ethereum"], "Etherscan", "data breach"],
      ["SlowMist warns Ledger wallet flaw can expose private keys even after updates", [], "Ledger", "security flaw"],
      ["'gg no re': Hacker nets $5.2 million from Solana protocol Hylo in 12 seconds", [], "Hylo", "hacked"],
      ["Lavarage exploited on Solana, attacker drains lending pools", ["solana"], "Lavarage", "exploited"],
      ["THE BLOCK: OmniPair V1 exploit drains $155K", [], "OmniPair", "exploited"],
      ["Phantom users report drained wallets after fake update", [], "Phantom", "funds stolen"],
      // The biggest incidents read like tallies ("billion", "largest") but aren't.
      ["Bybit hacked for $1.5 billion in largest crypto heist ever", [], "Bybit", "hacked"],
      ["Bybit suffers $1.4 billion exploit as ETH cold wallet is drained", [], "Bybit", "exploited"],
      ["Upbit hot wallet hacked: $36M in Solana tokens moved", [], "Upbit", "hacked"],
      ["Record $200M hack hits Solana lender Kamino", [], "Kamino", "hacked"],
      // A breach at a crypto app is crypto news without the word.
      ["Coinbase says customer data leaked", [], "Coinbase", "data breach"],
    ];
    for (const [title, coins, who, kind] of cases) {
      const s = storyOf(item(title, coins));
      expect(s, title).not.toBeNull();
      expect([s!.who, s!.kind], title).toEqual([who, kind]);
    }
    expect(storyOf(item("Phantom users report drained wallets after fake update"))!.packages).toEqual(["app.phantom"]);
    expect(storyOf(item("Lavarage exploited on Solana, attacker drains lending pools"))!.solana).toBe(true);
    expect(storyOf(item("Etherscan Detects Unauthorized Access to Some of Its Servers", ["ethereum"]))!.solana).toBe(false);
    expect(lossOf("Bybit hacked for $1.5 billion")).toBe(1.5e9);
    expect(lossOf("CertiK: OmniPair Hack Causes About $155,000 in Losses")).toBe(155_000);
    expect(lossOf("Hacker nets $5.2M from Hylo, $9.86M drained")).toBe(9.86e6);
    expect(lossOf("OmniPair V1 exploit drains $155K")).toBe(155_000);
    expect(lossOf("Lavarage hacked")).toBeNull();
    // A chain named after a company isn't the company's app.
    expect(storyOf(item("Exploiter drains $2M from a lending pool on Robinhood Chain"))!.packages).toEqual([]);
  });

  it("leaves out tallies, arrests, follow-ups, rug pulls, other languages and breaches outside crypto", () => {
    for (const [title, coins] of [
      ["BLEEPINGCOMPUTER: Barnes & Noble discloses data breach exposing customer info", []],
      ["Payroll and Financial Systems Offline In Multiple US States After Cyberattack Hits Vendor", []],
      ["Crypto hack losses hit record $9 billion in 2026 as North Korea accounts for 83%: TRM Labs", []],
      ["North Korea Crypto Theft Hits $7.4 Billion, Outpaces Foreign Trade", ["bitcoin"]],
      ["French prosecutors uncover €48M crypto scam with 2,600 victims", []],
      ["Binance hacker selling ETH after October theft", ["ethereum"]],
      ["Binance Hacker Sold $38 Million in ETH, Lookonchain Says", []],
      ["PeckShield: Associated wallets of the Binance attacker transferred out 14,000 ETH", []],
      ["Data: About 11,900 ETH of Binance stolen funds moved", ["ethereum"]],
      ["Real World Assets rug pull drains $180,000 from Robinhood Chain pool in 14 minutes", []],
      ["Hylo offers 10% bounty to recover funds after $9.86M Solana exploit", ["solana"]],
      ["DOJ filings: Akira ransomware is Conti reborn, with five names and $400M in US ransoms", []],
      ["Bitcoin falls below $45K as tech sell-off spreads to Asia", ["bitcoin"]],
      ["XRP Ledger renames 'rippled' core software to XRPLD", ["ripple"]],
      ["某交易所遭黑客攻击，损失超千万美元", ["ethereum"]],
      ["Attacker drains $40M from a whale's multisig", []],
    ] as [string, string[]][]) {
      expect(storyOf(item(title, coins)), title).toBeNull();
    }
  });

  it("makes one alert per incident, with each outlet as a source, and defers to a hand-written one", async () => {
    const ledger = memoryLedger(() => RECORDED_AT);
    const pages: Record<number, NewsItem[]> = {
      1: [
        item("Lavarage exploited on Solana, attacker drains lending pools", ["solana"], "PANews (EN)", "2026-12-15T07:00:00Z"),
        item("Bitcoin falls below $45K", ["bitcoin"]),
        { ...item("Lavarage exploit: lending pools drained", [], "The Block", "2026-12-15T07:30:00Z"), url: "https://example.com/other" },
      ],
      2: [item("Hacker nets $5.2 million from Solana protocol Hylo", [], "The Block", "2026-12-12T01:00:00Z")],
    };
    const f = mockFetch([[/\/news\?/, (u: string) => pages[Number(new URL(u).searchParams.get("page"))] ?? []]]);
    const cg = new CoinGecko({ apiKey: "k", fetch: f });
    expect(await pollNews(cg, ledger)).toBe(3);
    // The first read goes back as far as the feed does; later ones read the newest pages.
    expect(f.calls.filter((u) => u.includes("/news")).length).toBe(3);
    await pollNews(cg, ledger);
    const alerts = await newsAlerts(ledger, ALERTS);
    expect(alerts.map((a) => a.who)).toEqual(["Lavarage"]);
    const [a] = alerts;
    expect(a).toMatchObject({ date: "2026-12-15", short: "Lavarage: exploited", solana: true, fromNews: true });
    expect(a.sources.map((s) => s.name)).toEqual(["PANews", "The Block"]);
    expect(a.what).toMatch(/hasn't checked the details by hand/);
  });

  it("keeps a second incident at the same company apart from the first", async () => {
    const ledger = memoryLedger(() => RECORDED_AT);
    const pages: Record<number, NewsItem[]> = {
      1: [
        { ...item("Phantom users report drained wallets after fake update", [], "The Block", "2026-12-15T07:00:00Z"), url: "https://example.com/b" },
        { ...item("Phantom wallets drained through a fake extension", [], "Decrypt", "2026-12-02T07:00:00Z"), url: "https://example.com/a" },
      ],
    };
    const cg = new CoinGecko({ apiKey: "k", fetch: mockFetch([[/\/news\?/, (u: string) => pages[Number(new URL(u).searchParams.get("page"))] ?? []]]) });
    await pollNews(cg, ledger);
    const alerts = await newsAlerts(ledger, []);
    expect(alerts.map((a) => [a.who, a.date]).sort()).toEqual([["Phantom", "2026-12-02"], ["Phantom", "2026-12-15"]]);
    expect(new Set(alerts.map((a) => a.id)).size).toBe(2);
  });

  it("serves news alerts with the hand-written ones and credits CoinGecko", async () => {
    const f = mockFetch([
      [/\/news\?/, (u: string) => (u.includes("page=1") ? [item("Lavarage exploited on Solana", ["solana"])] : [])],
    ]);
    const app = createApp({
      cg: new CoinGecko({ apiKey: "k", fetch: f }),
      fetch: f,
      rpcMainnet: "https://api.mainnet-beta.solana.com",
      rpcDevnet: "https://api.devnet.solana.com",
      sessionSecret: "s",
      siwsDomains: [],
      now: () => RECORDED_AT,
    });
    const body = await (await app.request("/v1/alerts")).json();
    expect(body.alerts[0]).toMatchObject({ who: "Lavarage", fromNews: true });
    expect(body.alerts.find((a: { who: string }) => a.who === "Hylo")).toMatchObject({ solana: true });
    expect(body.attribution.text).toBe("Data provided by CoinGecko");
    // Read once per 15 minutes, not once per request.
    const reads = f.calls.length;
    await app.request("/v1/alerts");
    expect(f.calls.length).toBe(reads);
  });
});
