import { describe, expect, it } from "vitest";
import { CoinGecko } from "../src/coingecko.js";
import { checkOffer } from "../src/offer.js";
import { mockFetch, type Route } from "./mock.js";

const SEEKER = { coins: [
  { id: "seeker-2", name: "Seeker", symbol: "SKR", market_cap_rank: 410 },
  { id: "skr-copy", name: "SKR", symbol: "SKR", market_cap_rank: null },
] };

function cg(extra: Route[] = []) {
  const routes: Route[] = [
    ...extra,
    [/\/search\?query=SKR$/i, () => SEEKER],
    [/\/search\?query=/, () => ({ coins: [] })],
    [/\/simple\/price\?ids=seeker-2/, () => ({ "seeker-2": { usd: 0.152, eur: 0.131 } })],
  ];
  return new CoinGecko({ allowPublicFallback: true, fetch: mockFetch(routes) });
}

describe("checkOffer", () => {
  it("flags SKR offered far under CoinGecko's live price", async () => {
    const r = await checkOffer(cg(), "SKR", 0.02);
    expect(r.verdict).toBe("below_market");
    expect(r.coin?.id).toBe("seeker-2");
    expect(r.belowPct).toBe(87);
    expect(r.headline).toBe(
      "Risky: This offer is 87% under CoinGecko's price for $SKR: $0.02 against $0.152. Anyone holding real $SKR could sell it for more on an exchange, so a deal like this takes your SOL and sends nothing.",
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

  it("calls out a presale for a coin no market lists", async () => {
    const r = await checkOffer(cg(), "GROKX", 0.005);
    expect(r.verdict).toBe("unlisted");
    expect(r.headline).toMatch(/^Risky: CoinGecko lists no coin called GROKX\./);
  });
});
