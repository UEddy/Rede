import { createApp, depsFromConfig, type Config } from "./app.js";
import { durableLedger } from "./ledger.js";
import { pollNews } from "./news.js";

let app: ReturnType<typeof createApp> | null = null;

export default {
  fetch(req: Request, env: Config, ctx: unknown) {
    app ??= createApp(depsFromConfig(env));
    return app.fetch(req, env, ctx as never);
  },
  /** Every 15 minutes (wrangler.toml): read the news for new breaches, so alerts don't wait for a visitor. */
  async scheduled(_event: unknown, env: Config) {
    if (!env.LEDGER) return;
    const ledger = durableLedger(env.LEDGER);
    if (await ledger.once("news:poll", 10 * 60_000)) await pollNews(depsFromConfig(env).cg, ledger);
  },
};

// The Durable Object behind nonces, limits, test SOL grants, reports, vault lookups and news (wrangler.toml).
export { LedgerObject as Ledger } from "./ledger.js";
