import { createApp, depsFromConfig, type Config } from "./app.js";

let app: ReturnType<typeof createApp> | null = null;

export default {
  fetch(req: Request, env: Config, ctx: unknown) {
    app ??= createApp(depsFromConfig(env));
    return app.fetch(req, env, ctx as never);
  },
};

// The Durable Object behind nonces, limits and test SOL grants (wrangler.toml).
export { LedgerObject as Ledger } from "./ledger.js";
