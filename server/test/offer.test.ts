import { describe, expect, it } from "vitest";
import { CoinGecko } from "../src/coingecko.js";
import { checkOffer } from "../src/offer.js";
import { mockFetch, type Route } from "./mock.js";

const SEEKER = { coins: [
  { id: "seeker-2", name: "Seeker", symbol: "SKR", market_cap_rank: 410 },
  { id: "skr-copy", name: "SKR", symbol: "SKR", market_cap_rank: null },
] };

// Two small coins share the ticker, as most meme tickers do.
const GROK = { coins: [
  { id: "grok-2", name: "Grok 2", symbol: "GROK", market_cap_rank: 1890 },
  { id: "grok-meme", name: "Grok", symbol: "GROK", market_cap_rank: null },
] };

function cg(extra: Route[] = []) {
  const routes: Route[] = [
    ...extra,
    [/\/search\?query=SKR$/i, () => SEEKER],
    [/\/search\?query=GROK$/i, () => GROK],
    [/\/search\?query=USDT$/i, () => ({ coins: [{ id: "tether", name: "Tether", symbol: "USDT", market_cap_rank: 3 }] })],
    [/\/search\?query=/, () => ({ coins: [] })],
    [/\/simple\/price\?ids=tether/, () => ({ tether: { usd: 1.0 } })],
    [/\/simple\/price\?ids=seeker-2/, () => ({ "seeker-2": { usd: 0.152, eur: 0.131 } })],
  ];
  return new CoinGecko({ allowPublicFallback: true, fetch: mockFetch(routes) });
}

describe("checkOffer", () => {
  it("flags a dollar coin sold at a discount", async () => {
    const r = await checkOffer(cg(), "USDT", 0.9);
    expect(r.verdict).toBe("below_market");
    expect(r.belowPct).toBe(10);
    expect(r.headline).toMatch(/\$USDT is a dollar coin/);
    expect((await checkOffer(cg(), "USDT", 0.97)).verdict).not.toBe("below_market");
  });

  it("calls an offer shown as 30% under a bait, not just off the price", async () => {
    // 0.1065 / 0.152 is 70.07% of the price: shown as 30% under, so it must count as 30%.
    const r = await checkOffer(cg(), "SKR", 0.1065);
    expect(r.belowPct).toBe(30);
    expect(r.verdict).toBe("below_market");
  });

  it("flags SKR offered far under CoinGecko's live price", async () => {
    const r = await checkOffer(cg(), "SKR", 0.02);
    expect(r.verdict).toBe("below_market");
    expect(r.coin?.id).toBe("seeker-2");
    expect(r.belowPct).toBe(87);
    expect(r.headline).toBe(
      "Risky: This offer is 87% under CoinGecko's price for $SKR: $0.02 against $0.152. Anyone holding real $SKR could sell it for more on an exchange, so a deal like this takes your payment and sends nothing.",
    );
  });

  it("gives the live price in the person's currency too", async () => {
    const r = await checkOffer(cg(), "$skr", 0.05, "EUR");
    expect(r.verdict).toBe("below_market");
    expect(r.live).toBe(0.131);
    expect(r.currency).toBe("eur");
  });

  it("stays quiet about an offer close to the market", async () => {
    const r = await checkOffer(cg(), "SKR", 0.14);
    expect(r.verdict).toBe("market");
    expect(r.headline).toMatch(/close to the \$0\.14/);
  });

  it("flags a presale priced far over the market", async () => {
    const r = await checkOffer(cg(), "SKR", 0.5);
    expect(r.verdict).toBe("above_market");
    expect(r.times).toBe(3.3);
    expect(r.headline).toMatch(/^Risky: This asks 3\.3× CoinGecko's price for \$SKR: \$0\.50 against \$0\.152\./);
  });

  it("says plainly when an offer is noticeably off the price, without calling it a scam", async () => {
    const under = await checkOffer(cg(), "SKR", 0.13);
    expect(under.verdict).toBe("off_market");
    expect(under.headline).toMatch(/The message asks \$0\.13, 14% under that\./);
    const over = await checkOffer(cg(), "SKR", 0.18);
    expect(over.verdict).toBe("off_market");
    expect(over.headline).toMatch(/18% over that\./);
  });

  it("calls 20% under or a quarter over the live price bait, so a 25% discount doesn't slip past", async () => {
    expect((await checkOffer(cg(), "SKR", 0.12)).verdict).toBe("below_market");
    expect((await checkOffer(cg(), "SKR", 0.2)).verdict).toBe("above_market");
  });

  it("won't price a ticker several small coins share", async () => {
    const r = await checkOffer(cg(), "GROK", 0.01);
    expect(r.verdict).toBe("unverified");
    expect(r.headline).toMatch(/^2 coins on CoinGecko are called \$GROK/);
  });

  it("calls out a presale for a coin no market lists", async () => {
    const r = await checkOffer(cg(), "GROKX", 0.005);
    expect(r.verdict).toBe("unlisted");
    expect(r.headline).toMatch(/^Risky: CoinGecko lists no coin called GROKX\./);
  });
});
