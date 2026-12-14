import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { buildRegistry, checkPlatform, type CgExchange } from "../src/platform.js";
import { fixture } from "./mock.js";

// The lists docs/DETECTION.md reports on: look-alike scam addresses, and real sites (exchanges,
// wallets, Solana apps, big sites) that must not be called fake. Checked with no domain ages,
// the hardest case: the live check also reads each domain's age.
const exchanges: CgExchange[] = [1, 2, 3, 4].flatMap((p) => fixture(`exchanges_p${p}.json`));
const registry = buildRegistry(exchanges);
const noAge = async () => null;
const list = (name: string) => readFileSync(new URL(`./sites/${name}`, import.meta.url), "utf8").split("\n").filter(Boolean);

describe("site lists", () => {
  it("calls the look-alike scam addresses fake", async () => {
    const missed: string[] = [];
    for (const site of list("lookalikes.txt")) {
      if ((await checkPlatform(site, registry, noAge)).verdict !== "impersonation") missed.push(site);
    }
    // A doubled letter on a four-letter name also makes real sites (orcca.org), so these get the
    // caution answer until their age shows they're new; gattee.io is two changes from Gate.
    expect(missed.sort()).toEqual(["gattee.io", "mexcc.com", "okxx.com"]);
  });

  it("doesn't call the real sites fake", async () => {
    const fake: string[] = [];
    for (const site of list("real.txt")) {
      if ((await checkPlatform(site, registry, noAge)).verdict === "impersonation") fake.push(site);
    }
    // cryptocom.com is about 7 years old: with its age, the live check says "Uses Crypto.com's name".
    expect(fake).toEqual(["cryptocom.com"]);
    expect((await checkPlatform("cryptocom.com", registry, async () => 2413)).verdict).toBe("not_tracked");
  });
});
