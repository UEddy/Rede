import { serve } from "@hono/node-server";
import { createApp, depsFromConfig } from "./app.js";

try {
  process.loadEnvFile();
} catch {
  // No .env file: use the real environment.
}

const app = createApp(depsFromConfig(process.env));
const port = Number(process.env.PORT ?? 8787);
serve({ fetch: app.fetch, port }, () => console.log(`reved API on http://localhost:${port}`));
