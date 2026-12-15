/**
 * How often the site check cries wolf: runs a word list (each word as a .com) or a list of busy
 * domains through checkPlatform, with no domain ages and CoinGecko's exchange list as recorded in
 * test/fixtures, and prints what comes back "Fake" or "Looks like / Uses … name".
 *
 *   npx tsx scripts/sweep-sites.ts words   path/to/words.txt
 *   npx tsx scripts/sweep-sites.ts domains path/to/top-domains.txt
 *
 * The lists themselves are large public files and aren't in the repository; docs/DETECTION.md has
 * the numbers from the last run.
 */
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { buildRegistry, checkPlatform } from "../src/platform.js";

const [mode, file] = process.argv.slice(2);
if ((mode !== "words" && mode !== "domains") || !file) {
  console.error("Usage: npx tsx scripts/sweep-sites.ts words|domains <file>");
  process.exit(1);
}

const fixtures = fileURLToPath(new URL("../test/fixtures/", import.meta.url));
const registry = buildRegistry([1, 2, 3, 4].flatMap((p) => JSON.parse(readFileSync(`${fixtures}exchanges_p${p}.json`, "utf8"))));
const lines = readFileSync(file, "utf8").split("\n").map((l) => l.trim().toLowerCase());
const inputs = mode === "words"
  ? lines.filter((w) => /^[a-z]{3,}$/.test(w)).map((w) => `${w}.com`)
  : lines.filter((d) => /^[a-z0-9.-]+\.[a-z]{2,}$/.test(d));

let fake = 0;
let unsure = 0;
for (const site of inputs) {
  const r = await checkPlatform(site, registry, async () => null);
  if (r.verdict === "impersonation") {
    fake++;
    console.log(`FAKE    ${site}  ->  ${r.imitates?.name} (${r.imitates?.reason})`);
  } else if (r.imitates) {
    unsure++;
    console.log(`unsure  ${site}  ->  ${r.imitates?.name} (${r.imitates?.reason})`);
  }
}
console.log(`\n${inputs.length.toLocaleString("en-US")} ${mode}: ${fake} called Fake, ${unsure} "Looks like" or "Uses … name"`);
