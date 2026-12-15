import { type Context, Hono } from "hono";
import { issueNonce, memberAsked, ownerAgreed, readSession, verifySiws, type SiwsInput } from "./auth.js";
import { findGenesis, seekerStatus, skrHeld } from "./seeker.js";
import { durableLedger, memoryLedger, type DoNamespace, type Ledger } from "./ledger.js";
import { ALERTS, latestAlerts } from "./alerts.js";
import { newsAlerts, pollNews } from "./news.js";
import { checkClaim, type Claim } from "./claims.js";
import { checkToken } from "./token.js";
import { checkWalletAddress } from "./walletcheck.js";
import { checkOffer } from "./offer.js";
import { ICON_PNG_BASE64 } from "./icon.js";
import { CoinGecko, CoinGeckoError, type FetchLike } from "./coingecko.js";
import { checkPlatform, domainAgeDays, loadRegistry, type ExchangeRegistry } from "./platform.js";
import { isSolanaAddress, RpcError, walletValue } from "./wallet.js";
import {
  type Chain,
  createVault,
  DEMO_SAVINGS_LAMPORTS,
  DEMO_TIME_LOCK,
  feePayer,
  prepareCancel,
  prepareExecute,
  prepareWithdrawal,
  rpcChain,
  tryExecute,
  submit,
  submitSigned,
  prepareDeposit,
  VaultError,
  vaultState,
} from "./vault.js";

export interface Config {
  COINGECKO_API_KEY?: string;
  /** "true" lets a key-less dev server use CoinGecko's public API. Never set in production. */
  ALLOW_PUBLIC_FALLBACK?: string;
  SOLANA_RPC_MAINNET?: string;
  SOLANA_RPC_DEVNET?: string;
  /** Secret. Solana's public RPC blocks Cloudflare, so production reads the chain through Helius. */
  HELIUS_API_KEY?: string;
  /** Signs session tokens after Sign-In With Solana. Secret. */
  SESSION_SECRET?: string;
  /** Comma-separated domains a SIWS message may name. */
  SIWS_DOMAINS?: string;
  /** Set by Cloudflare on each deploy (wrangler.toml [version_metadata]). */
  CF_VERSION_METADATA?: { id: string; timestamp: string };
  /** Durable Object holding nonces, limits and test SOL grants (wrangler.toml). */
  LEDGER?: DoNamespace;
}

export interface Deps {
  cg: CoinGecko;
  fetch: FetchLike;
  rpcMainnet: string;
  rpcDevnet: string;
  sessionSecret: string;
  siwsDomains: string[];
  now?: () => number;
  /** Requests per minute per client. */
  rateLimit?: number;
  /** Which deploy is running, so a push can be confirmed live. */
  version?: { id: string; deployedAt: string };
  /** Solana devnet for the vault (F8). Defaults to JSON-RPC at rpcDevnet. */
  vaultChain?: Chain;
  /** Shared nonces and limits. Defaults to memory, which is per process. */
  ledger?: Ledger;
  /** Looks up the wallet's Seeker Genesis Token for the test SOL grant. Defaults to mainnet RPC. */
  genesisOf?: (owner: string) => Promise<{ mint: string } | null>;
  /** How much SKR the wallet holds. Defaults to mainnet RPC. */
  skrOf?: (owner: string) => Promise<number>;
}

const DAY_MS = 86_400_000;
const YEAR_MS = 365 * DAY_MS;
/** Test SOL grants a day for wallets without a Seeker Genesis Token. */
const GRANTS_PER_DAY = 25;
/** Vaults a day for wallets without a Seeker Genesis Token (each costs the server rent). */
const VAULTS_PER_DAY = 120;
/**
 * Per network address, so one person making wallets in a loop can't use up the day's allowance
 * for everyone else.
 */
/** Several judges or friends can share one office network. */
const VAULTS_PER_IP_DAY = 6;
const GRANTS_PER_IP_DAY = 3;
/**
 * SKR on mainnet that puts a wallet with the Seeker owners, ahead of the shared daily limits: about
 * what a Seeker owner holds, and enough that passing it between fresh wallets costs real money.
 * SKR moves, unlike a Genesis Token, so these vaults and grants also have their own daily cap.
 */
const SKR_FOR_PRIORITY = 1_000;
const SKR_PER_DAY = 25;
/** Reports one Seeker owner can make a day, and how long a report counts. */
const REPORTS_PER_DAY = 20;
const REPORT_TTL_MS = 90 * 24 * 3600_000;
/** Vaults a Genesis Token holder can make a day: they skip the shared limits, not every limit. */
const VAULTS_PER_GENESIS_DAY = 3;
/**
 * Sending is the one step that spends the fee payer's SOL (fees, and rent for a withdrawal), so
 * it has its own limits: per network address an hour, and for everyone a day.
 */
const SUBMITS_PER_IP_HOUR = 40;
const SUBMITS_PER_DAY = 3000;
/** SHA-256 of the certificate that signs the release APK (apksigner verify --print-certs). */
const RELEASE_CERT_SHA256 = "29:32:23:FD:30:1E:F5:3A:9B:FD:A7:8B:2C:53:97:B1:D6:51:6A:6E:ED:80:AF:4D:78:CE:61:43:0C:AE:E3:B0";
/** The fee payer stops giving test SOL below this, so it can still pay fees. */
const FEE_RESERVE_LAMPORTS = 1_000_000_000;
/**
 * Token, site and profit checks call CoinGecko or a registry: a shared limit, kept across server
 * instances. A signed-in phone is counted by its wallet, so phones sharing one network address
 * (a carrier's, or a venue's Wi-Fi) don't use up each other's checks; that address still has a
 * looser cap. A phone that hasn't signed in is counted by its address.
 */
const CHECKS_PER_IP_10_MIN = 60;
const CHECKS_PER_WALLET_10_MIN = 60;
const CHECKS_PER_SHARED_IP_10_MIN = 600;
/** Waits a vault can be made with, in seconds: the 2-minute demo or a day. */
const WAITS = [DEMO_TIME_LOCK, 86_400];

export const ATTRIBUTION = { text: "Data provided by CoinGecko", url: "https://www.coingecko.com" };

export function depsFromConfig(cfg: Config, fetchImpl: FetchLike = (i, init) => fetch(i, init)): Deps {
  return {
    cg: new CoinGecko({
      apiKey: cfg.COINGECKO_API_KEY || undefined,
      allowPublicFallback: cfg.ALLOW_PUBLIC_FALLBACK === "true",
      fetch: fetchImpl,
    }),
    fetch: fetchImpl,
    rpcMainnet: cfg.HELIUS_API_KEY
      ? `https://mainnet.helius-rpc.com/?api-key=${cfg.HELIUS_API_KEY}`
      : cfg.SOLANA_RPC_MAINNET || "https://api.mainnet-beta.solana.com",
    rpcDevnet: cfg.HELIUS_API_KEY
      ? `https://devnet.helius-rpc.com/?api-key=${cfg.HELIUS_API_KEY}`
      : cfg.SOLANA_RPC_DEVNET || "https://api.devnet.solana.com",
    sessionSecret: sessionSecret(cfg),
    siwsDomains: (cfg.SIWS_DOMAINS || "reved-api.eddyudotong.workers.dev,reved.pages.dev").split(",").map((d) => d.trim()).filter(Boolean),
    ledger: cfg.LEDGER ? durableLedger(cfg.LEDGER) : undefined,
    version: cfg.CF_VERSION_METADATA
      ? { id: cfg.CF_VERSION_METADATA.id, deployedAt: cfg.CF_VERSION_METADATA.timestamp }
      : undefined,
  };
}

function sessionSecret(cfg: Config): string {
  if (cfg.SESSION_SECRET) return cfg.SESSION_SECRET;
  if (cfg.ALLOW_PUBLIC_FALLBACK !== "true") throw new Error("SESSION_SECRET is not set");
  // Development only: sessions last until the process restarts.
  return crypto.randomUUID() + crypto.randomUUID();
}

class Limiter {
  private hits = new Map<string, { start: number; count: number }>();
  constructor(private perMinute: number, private now: () => number) {}
  allow(key: string): boolean {
    const t = this.now();
    const h = this.hits.get(key);
    if (!h || t - h.start >= 60_000) {
      if (this.hits.size > 10_000) this.hits.clear();
      this.hits.set(key, { start: t, count: 1 });
      return true;
    }
    h.count++;
    return h.count <= this.perMinute;
  }
}

export function createApp(deps: Deps) {
  const now = deps.now ?? Date.now;
  const limiter = new Limiter(deps.rateLimit ?? 60, now);
  const ledger = deps.ledger ?? memoryLedger(now);
  // The ledger never holds a wallet address or token mint in the clear: only a keyed hash of it.
  const tag = async (v: string) => {
    const k = await crypto.subtle.importKey("raw", new TextEncoder().encode(deps.sessionSecret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
    const sig = new Uint8Array(await crypto.subtle.sign("HMAC", k, new TextEncoder().encode(v)));
    return [...sig.slice(0, 16)].map((b) => b.toString(16).padStart(2, "0")).join("");
  };
  const genesisOf = deps.genesisOf ?? ((owner: string) => findGenesis(deps.fetch, deps.rpcMainnet, owner));
  const skrOf = deps.skrOf ?? ((owner: string) => skrHeld(deps.fetch, deps.rpcMainnet, owner));
  let registry: { value: Promise<ExchangeRegistry>; at: number } | null = null;
  const getRegistry = () => {
    if (!registry || now() - registry.at > 24 * 3600_000) {
      const value = loadRegistry(deps.cg);
      registry = { value, at: now() };
      value.catch(() => (registry = null));
    }
    return registry.value;
  };

  // A currency CoinGecko prices in, from its own list (cached for a day). Anything else is USD.
  let vsList: { value: Promise<Set<string>>; at: number } | null = null;
  const currencyOf = async (raw: string | undefined): Promise<string> => {
    const want = (raw ?? "usd").toLowerCase().trim().slice(0, 8);
    if (want === "usd") return want;
    if (!vsList || now() - vsList.at > 24 * 3600_000) {
      const value = deps.cg.get<string[]>("/simple/supported_vs_currencies", {}, 24 * 3600).then((l) => new Set(l));
      vsList = { value, at: now() };
      value.catch(() => (vsList = null));
    }
    const list = await vsList.value.catch(() => null);
    // If CoinGecko can't say, pass it through: the price call then decides.
    return list == null || list.has(want) ? want : "usd";
  };

  const app = new Hono();

  const ipOf = (c: { req: { header: (n: string) => string | undefined } }) =>
    c.req.header("cf-connecting-ip") ?? c.req.header("x-forwarded-for")?.split(",")[0]?.trim() ?? "local";

  app.use("/v1/*", async (c, next) => {
    // Counted per signed-in wallet where there is one, so phones behind one shared address aren't
    // limited together; the ledger's limits below still cap each address.
    const wallet = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
    if (!limiter.allow(wallet ? `w:${wallet}` : ipOf(c))) return c.json({ error: "Too many requests. Try again in a minute." }, 429);
    await next();
  });

  // The in-memory limiter above is per server instance; these routes, which each call CoinGecko
  // or a registry's RDAP server, also share one in the ledger.
  for (const path of ["/v1/token", "/v1/claims", "/v1/platform", "/v1/offer", "/v1/address", "/v1/report"]) {
    app.use(path, async (c, next) => {
      const wallet = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
      const ip = await tag(ipOf(c));
      const ok = wallet
        ? (await ledger.take(`check:wallet:${await tag(wallet)}`, CHECKS_PER_WALLET_10_MIN, 10 * 60_000)) &&
          (await ledger.take(`check:shared:${ip}`, CHECKS_PER_SHARED_IP_10_MIN, 10 * 60_000))
        : await ledger.take(`check:ip:${ip}`, CHECKS_PER_IP_10_MIN, 10 * 60_000);
      if (!ok) return c.json({ error: "Too many checks from this network. Try again in a few minutes." }, 429);
      await next();
    });
  }

  // The app's identity for Mobile Wallet Adapter points here, so wallets can show its icon.
  const icon = Uint8Array.from(atob(ICON_PNG_BASE64), (ch) => ch.charCodeAt(0));
  const serveIcon = () =>
    new Response(icon, { headers: { "content-type": "image/png", "cache-control": "public, max-age=86400" } });
  app.get("/favicon.png", serveIcon);
  app.get("/favicon.ico", serveIcon);
  app.get("/", (c) =>
    c.html(
      `<!doctype html><meta charset="utf-8"><title>Rede</title><link rel="icon" href="/favicon.png">` +
        `<body style="font-family:sans-serif;background:#F6F9F3;color:#13201A;padding:40px">` +
        `<h1>Rede</h1><p>The API behind the Rede app. Data provided by <a href="https://www.coingecko.com">CoinGecko</a>.</p>`,
    ),
  );

  // F8: the link a vault owner sends their trusted person. Chat apps don't open reved:// links,
  // so this page hands over to the app with one tap.
  app.get("/v/:multisig", (c) => {
    const m = c.req.param("multisig");
    if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)) return c.text("Not a vault link.", 404);
    const open = `intent://vault?m=${m}#Intent;scheme=reved;package=app.reved;end`;
    return c.html(
      `<!doctype html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Rede vault</title>` +
        `<link rel="icon" href="/favicon.png"><body style="font-family:sans-serif;background:#F6F9F3;color:#13201A;padding:28px;max-width:520px;margin:auto">` +
        `<h1 style="font-weight:600">Someone trusts you with their savings</h1>` +
        `<p>They started a withdrawal from their Rede cool-off vault. It waits before it can leave, and you can cancel it.</p>` +
        `<p><b>Call them first.</b> If someone is pushing them to send or buy crypto, cancel it.</p>` +
        `<p><a href="${open}" style="display:inline-block;background:#1F6F4E;color:#fff;padding:16px 26px;border-radius:999px;text-decoration:none;font-weight:600">Open in Rede</a></p>` +
        `<p style="color:#5B6B62;font-size:14px">Vault ${m} on Solana devnet · <a href="https://explorer.solana.com/address/${m}?cluster=devnet">Explorer</a></p>`,
    );
  });

  // Digital Asset Links: lets a wallet confirm that the app asking to connect as this site is the
  // Rede APK signed with this certificate.
  app.get("/.well-known/assetlinks.json", (c) =>
    c.json([
      {
        relation: ["delegate_permission/common.handle_all_urls", "delegate_permission/common.get_login_creds"],
        target: { namespace: "android_app", package_name: "app.reved", sha256_cert_fingerprints: [RELEASE_CERT_SHA256] },
      },
    ]),
  );
  app.get("/health", (c) => c.json({ ok: true, coingecko: deps.cg.mode, ...(deps.version ? { version: deps.version } : {}) }));

  /** F9: Sign-In With Solana. The wallet proves who you are; you get a session token back. */
  app.get("/v1/auth/nonce", async (c) => c.json(await issueNonce(deps.sessionSecret, now())));

  app.post("/v1/auth/siws", async (c) => {
    const body = await c.req.json<SiwsInput>().catch(() => null);
    if (!body?.address || !body.signedMessage || !body.signature) {
      return c.json({ error: "Send {address, signedMessage, signature}" }, 400);
    }
    const result = await verifySiws(body, {
      domains: deps.siwsDomains,
      secret: deps.sessionSecret,
      now: now(),
      useNonce: (n) => ledger.once(`nonce:${n}`, 11 * 60_000),
    });
    return result.ok ? c.json(result) : c.json({ error: result.reason }, 401);
  });

  /**
   * F8: the Cool-off Vault on Squads v4, devnet. The server builds and pays for each transaction;
   * the phone signs as a vault member. See vault.ts.
   */
  const chain = deps.vaultChain ?? rpcChain(deps.rpcDevnet, deps.fetch as typeof fetch);
  const payer = feePayer(deps.sessionSecret);
  const vaultRoute = (fn: (c: Context) => Promise<Response>) => async (c: Context) => {
    try {
      return await fn(c);
    } catch (e) {
      if (e instanceof VaultError) return c.json({ error: e.message }, e.status);
      return c.json({ error: "Solana devnet isn't answering. Try again in a minute." }, 503);
    }
  };
  const body = async (c: Context) => (await c.req.json<Record<string, unknown>>().catch(() => null)) ?? {};

  app.get("/v1/vault/info", vaultRoute(async (c) => {
    const p = await payer;
    // The address shows even when devnet can't be reached, so it can be funded.
    const lamports = await chain.balance(p.publicKey).catch(() => null);
    return c.json({ cluster: "devnet", feePayer: p.publicKey.toBase58(), lamports, timeLock: DEMO_TIME_LOCK });
  }));

  /**
   * Creating a vault spends the server's devnet SOL: rent for the vault, and 0.05 test SOL to put
   * in it. New wallets cost nothing to make, so the test SOL goes once per wallet, and only while
   * today's allowance lasts. A Seeker Genesis Token is one per phone, so its holder gets the test
   * SOL whatever the allowance, once per token. Without a grant, you add devnet SOL yourself.
   */
  app.post("/v1/vault", vaultRoute(async (c) => {
    const signedIn = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
    if (!signedIn) return c.json({ error: "Sign in with your wallet first." }, 401);
    const b = await body(c);
    // The owner is the signed-in wallet, or a Rede key on the phone that proves it agreed. So nobody
    // can make a vault "owned" by someone else's wallet with themselves as the trusted person.
    if (b.owner !== signedIn && !(await ownerAgreed(b.owner, signedIn, b.ownerProof))) {
      return c.json({ error: "The vault's owner has to be the wallet you signed in with." }, 403);
    }
    const genesis = await genesisOf(signedIn).catch(() => null);
    // Seeker owners skip the shared daily limits: a Genesis Token, or SKR in the signed-in wallet.
    const skr = genesis ? 0 : await skrOf(signedIn).catch(() => 0);
    const seeker = genesis != null || (skr >= SKR_FOR_PRIORITY && (await ledger.take("create:skr:day", SKR_PER_DAY, DAY_MS)));
    const ipTag = await tag(ipOf(c));
    if (genesis && !(await ledger.take(`create:sgt:${await tag(genesis.mint)}`, VAULTS_PER_GENESIS_DAY, DAY_MS))) {
      return c.json({ error: "This Genesis Token has made the vaults it can today. Try again tomorrow." }, 429);
    }
    if (!seeker && !(await ledger.take(`create:ip:${ipTag}`, VAULTS_PER_IP_DAY, DAY_MS))) {
      return c.json({ error: "This network has made the test vaults it can today. Try again tomorrow." }, 429);
    }
    if (!seeker && !(await ledger.take("create:day", VAULTS_PER_DAY, DAY_MS))) {
      return c.json({ error: "Rede has made all the test vaults it can today. Try again tomorrow." }, 429);
    }
    // Checked after the daily limits, so a "try tomorrow" doesn't also start a 10 minute wait.
    if (!(await ledger.take(`create:${await tag(signedIn)}`, 1, 10 * 60_000))) {
      return c.json({ error: "You just made a vault. Try again in 10 minutes." }, 429);
    }
    let grant = 0;
    let grantNote: "genesis" | "skr" | "allowance" | "used" | "none_left" = "used";
    // Keep enough test SOL to pay fees for vaults and withdrawals even when the gifts run out.
    const payerLamports = await chain.balance((await payer).publicKey).catch(() => null);
    if (payerLamports != null && payerLamports < FEE_RESERVE_LAMPORTS + DEMO_SAVINGS_LAMPORTS) grantNote = "none_left";
    else {
      // A wallet is marked as given test SOL only once it actually gets some, so a wallet that
      // arrived after the day's allowance ran out can still get it another day.
      const walletKey = `granted:${await tag(signedIn)}`;
      if ((await ledger.members(walletKey)).length > 0) grantNote = "used";
      else if (genesis && (await ledger.once(`grant:sgt:${await tag(genesis.mint)}`, YEAR_MS))) [grant, grantNote] = [DEMO_SAVINGS_LAMPORTS, "genesis"];
      else if (!genesis && seeker && (await ledger.take("grant:skr:day", SKR_PER_DAY, DAY_MS))) [grant, grantNote] = [DEMO_SAVINGS_LAMPORTS, "skr"];
      else if ((await ledger.take(`grant:ip:${ipTag}`, GRANTS_PER_IP_DAY, DAY_MS)) && (await ledger.take("grant:day", GRANTS_PER_DAY, DAY_MS))) {
        [grant, grantNote] = [DEMO_SAVINGS_LAMPORTS, "allowance"];
      } else grantNote = "none_left";
      if (grant > 0) await ledger.add(walletKey, "1", YEAR_MS);
    }
    // The wait is the person's choice: 2 minutes to try it, or 24 hours for savings they mean to keep.
    const timeLock = WAITS.includes(Number(b.timeLock)) ? Number(b.timeLock) : DEMO_TIME_LOCK;
    const v = await createVault(chain, await payer, b.owner, b.trusted, timeLock, grant);
    // So the trusted person's phone can find this vault and warn them when a withdrawal starts.
    if (typeof b.trusted === "string") await ledger.add(`guarding:${await tag(b.trusted)}`, v.multisig, YEAR_MS);
    // So a new phone can find the vault again from the wallet that owns it.
    if (typeof b.owner === "string") await ledger.add(`owning:${await tag(b.owner)}`, v.multisig, YEAR_MS);
    return c.json({ ...v, grant: grantNote, genesis: genesis != null, skr });
  }));

  app.post("/v1/vault/submit", vaultRoute(async (c) => {
    if (!(await ledger.take(`submit:ip:${await tag(ipOf(c))}`, SUBMITS_PER_IP_HOUR, 3_600_000))) {
      return c.json({ error: "That's a lot of vault steps from this network. Try again in an hour." }, 429);
    }
    if (!(await ledger.take("submit:day", SUBMITS_PER_DAY, DAY_MS))) {
      return c.json({ error: "Rede has sent all the vault steps it can today. Try again tomorrow." }, 429);
    }
    const b = await body(c);
    // Either the whole transaction, signed by the wallet, or a member key's signature to add.
    if (b.signedTx != null) return c.json(await submitSigned(chain, await payer, b.signedTx, b.seal));
    return c.json(await submit(chain, await payer, b.tx, b.signer, b.signature));
  }));

  /**
   * For the trusted person's phone: the vaults this Rede key can cancel withdrawals from, with
   * any withdrawal that is waiting. Vault membership is public on Solana; this only saves a search.
   */
  app.get("/v1/guarding", vaultRoute(async (c) => {
    const member = (c.req.query("member") ?? "").trim();
    if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(member)) return c.json({ error: "Add ?member= with a Rede key." }, 400);
    // Only the phone holding that key may ask, so nobody can look up whose vaults it guards.
    if (!(await memberAsked(member, c.req.query("at"), c.req.query("sig"), now()))) {
      return c.json({ error: "Sign the request with that Rede key." }, 401);
    }
    const vaults = [];
    for (const multisig of (await ledger.members(`guarding:${await tag(member)}`)).slice(-5)) {
      const state = await vaultState(chain, multisig, Math.floor(now() / 1000)).catch(() => null);
      if (!state) continue;
      vaults.push({
        multisig,
        timeLock: state.timeLock,
        waiting: state.withdrawals.filter((w: { status: string }) => w.status === "waiting"),
      });
    }
    // What a waiting withdrawal is worth in the trusted person's currency, so they can tell a
    // small top-up from someone's savings. A failed price lookup never holds back the alert.
    let solPrice: number | null = null;
    const currency = await currencyOf(c.req.query("currency"));
    if (vaults.some((v) => v.waiting.length > 0)) {
      const sp = await deps.cg
        .get<Record<string, Record<string, number>>>("/simple/price", { ids: "solana", vs_currencies: currency }, 60)
        .catch(() => null);
      solPrice = sp?.solana?.[currency] ?? null;
    }
    return c.json({ vaults, solPrice, currency, attribution: solPrice == null ? undefined : ATTRIBUTION });
  }));

  /**
   * For a new or reset phone: the vaults this wallet still owns, newest last, checked on-chain.
   * The savings stay safe without this, since the wallet owns them; it only saves a search.
   */
  app.get("/v1/owned", vaultRoute(async (c) => {
    const owner = (c.req.query("owner") ?? "").trim();
    if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(owner)) return c.json({ error: "Add ?owner= with a wallet address." }, 400);
    // Only the wallet itself may ask which vaults it owns.
    const signedIn = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
    if (!signedIn) return c.json({ error: "Sign in with your wallet first." }, 401);
    if (signedIn !== owner) return c.json({ error: "You can only look up vaults for the wallet you signed in with." }, 403);
    const vaults = [];
    for (const multisig of (await ledger.members(`owning:${await tag(owner)}`)).slice(-5)) {
      const state = await vaultState(chain, multisig, Math.floor(now() / 1000)).catch(() => null);
      if (state?.members.some((m: { key: string; role: string }) => m.key === owner && m.role === "owner")) vaults.push(multisig);
    }
    return c.json({ vaults });
  }));

  app.get("/v1/vault/:multisig", vaultRoute(async (c) => {
    const state = await vaultState(chain, c.req.param("multisig"), Math.floor(now() / 1000));
    // What the savings are worth in your currency, from CoinGecko.
    const currency = await currencyOf(c.req.query("currency"));
    const price = await deps.cg
      .get<Record<string, Record<string, number>>>("/simple/price", { ids: "solana", vs_currencies: currency }, 120)
      .then((r) => r.solana?.[currency] ?? null)
      .catch(() => null);
    const value = price == null ? null : { amount: (state.lamports / 1e9) * price, currency, solPrice: price };
    return c.json({ ...state, value, attribution: ATTRIBUTION });
  }));

  // A withdrawal makes the server pay rent for two accounts, so it needs a signed-in wallet,
  // and each wallet gets a few an hour.
  app.post("/v1/vault/:multisig/withdraw", vaultRoute(async (c) => {
    const signedIn = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
    if (!signedIn) return c.json({ error: "Sign in with your wallet first." }, 401);
    if (!(await ledger.take(`withdraw:${await tag(signedIn)}`, 12, 3_600_000))) {
      return c.json({ error: "That's a lot of withdrawals. Try again in an hour." }, 429);
    }
    const b = await body(c);
    return c.json(await prepareWithdrawal(chain, await payer, c.req.param("multisig"), b.member, b.to, b.lamports));
  }));

  app.post("/v1/vault/:multisig/deposit", vaultRoute(async (c) => {
    const b = await body(c);
    return c.json(await prepareDeposit(chain, await payer, c.req.param("multisig"), b.from, b.lamports));
  }));

  app.post("/v1/vault/:multisig/cancel", vaultRoute(async (c) => {
    const b = await body(c);
    return c.json(await prepareCancel(chain, await payer, c.req.param("multisig"), b.member, b.index));
  }));

  /** Would Solana send this withdrawal now? A dry run: nobody signs, nothing is sent. */
  app.post("/v1/vault/:multisig/execute/try", vaultRoute(async (c) => {
    const b = await body(c);
    return c.json(await tryExecute(chain, await payer, c.req.param("multisig"), b.member, b.index));
  }));

  app.post("/v1/vault/:multisig/execute", vaultRoute(async (c) => {
    const b = await body(c);
    return c.json(await prepareExecute(chain, await payer, c.req.param("multisig"), b.member, b.index));
  }));

  /** Safety alerts: recent breaches, what to do, and the scam messages that follow them. */
  app.get("/v1/alerts", async (c) => {
    // The schedule reads the news every 15 minutes (worker.ts); this catches up if it hasn't run.
    if (await ledger.once("news:poll", 15 * 60_000)) await pollNews(deps.cg, ledger).catch(() => 0);
    c.header("cache-control", "public, max-age=300");
    const fromNews = await newsAlerts(ledger, ALERTS).catch(() => []);
    return c.json({ ...latestAlerts(20, fromNews), attribution: ATTRIBUTION });
  });

  /**
   * Seeker owners' reports. A wallet holding a Seeker Genesis Token (one per phone) or 1,000 SKR
   * can report a site or a Solana address as a scam; other people's checks then show the count.
   * Genesis Token reports and SKR-wallet reports are counted apart: SKR can be passed from wallet
   * to wallet, so one person can make several SKR reports, and they're shown as wallets, not owners.
   * A report is an amber line in the answer, never the verdict: it doesn't make anything Fake.
   */
  type ReportBy = "genesis" | "skr";
  const reportKey = async (kind: "site" | "address", target: string, by: ReportBy) => `reports:${by}:${await tag(`${kind}:${target}`)}`;
  const reportsFor = async (kind: "site" | "address", target: string) => {
    const [genesis, skr] = await Promise.all((["genesis", "skr"] as const).map(async (by) => (await ledger.members(await reportKey(kind, target, by))).length));
    return { genesis: genesis!, skr: skr! };
  };
  const upTo20 = (n: number) => (n >= 20 ? "20 or more" : String(n));
  const reportLine = ({ genesis, skr }: { genesis: number; skr: number }) => {
    const who = [
      genesis ? `${upTo20(genesis)} Seeker owner${genesis === 1 ? "" : "s"} with a Genesis Token` : "",
      skr ? `${upTo20(skr)} wallet${skr === 1 ? "" : "s"} holding 1,000 SKR` : "",
    ].filter(Boolean).join(" and ");
    return `Reported as a scam by ${who}. Reports are what people saw, not proof${skr ? ", and one person can hold several SKR wallets" : ""}.`;
  };
  /**
   * Only what could be a scam's is open to reports, so nobody can smear a real business: a site
   * Rede calls fake, or one that uses no brand's name; never a real exchange, app or listed coin,
   * a site that only shares a brand's name (binance.co.jp may be Binance's own), a program, or a
   * wallet nothing stands out about (an exchange's hot wallet, a merchant).
   */
  const siteReportable = (r: { verdict: string; imitates?: unknown }) => r.verdict === "impersonation" || (r.verdict === "not_tracked" && !r.imitates);
  const addressReportable = (r: { verdict: string; account?: string }) =>
    !["established", "not_a_token", "wallet", "invalid"].includes(r.verdict) && r.account !== "program";

  app.post("/v1/report", async (c) => {
    const signedIn = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
    if (!signedIn) return c.json({ error: "Sign in with your wallet first." }, 401);
    const b = await body(c);
    const target = typeof b.target === "string" ? b.target.trim().slice(0, 2048) : "";
    let kind: "site" | "address";
    let key: string;
    if (isSolanaAddress(target)) {
      [kind, key] = ["address", target];
      const token = await checkToken(deps.cg, target, "usd", now());
      if (token.verdict === "established") return c.json({ error: "CoinGecko lists this coin, so it can't be reported here." }, 400);
      if (token.verdict === "not_a_token") {
        const wallet = await checkWalletAddress(deps.cg, deps.fetch, deps.rpcMainnet, target, now()).catch(() => null);
        if (!wallet) return c.json({ error: "Solana didn't answer for this address just now. Try again in a minute." }, 503);
        if (wallet.account === "program") return c.json({ error: "This is a Solana program, not anyone's wallet, so it can't be reported." }, 400);
        if (!addressReportable(wallet)) {
          return c.json({ error: "Nothing stands out about this wallet, so it can't be reported: busy wallets, like an exchange's, are kept safe from smears." }, 400);
        }
      }
    } else {
      const site = target ? await checkPlatform(target, await getRegistry(), async () => null) : null;
      if (!site?.domain || !siteReportable(site)) {
        return c.json({ error: "Only a site Rede calls fake, or an unknown site that uses no brand's name, can be reported." }, 400);
      }
      [kind, key] = ["site", site.domain];
    }
    const genesis = await genesisOf(signedIn).catch(() => null);
    const skr = genesis ? 0 : await skrOf(signedIn).catch(() => 0);
    if (!genesis && skr < SKR_FOR_PRIORITY) {
      return c.json({ error: "Reports come from Seeker owners: a wallet with a Seeker Genesis Token or 1,000 SKR." }, 403);
    }
    const by: ReportBy = genesis ? "genesis" : "skr";
    const reporter = await tag(genesis ? `sgt:${genesis.mint}` : `wallet:${signedIn}`);
    if (!(await ledger.take(`report:by:${reporter}`, REPORTS_PER_DAY, DAY_MS))) {
      return c.json({ error: "That's all the reports one wallet can make today." }, 429);
    }
    await ledger.add(await reportKey(kind, key, by), reporter, REPORT_TTL_MS);
    const counts = await reportsFor(kind, key);
    return c.json({ target: key, kind, reports: counts.genesis + counts.skr, reportsGenesis: counts.genesis, reportsSkr: counts.skr, by });
  });

  /** F5: is this trading site a real exchange? */
  app.get("/v1/platform", async (c) => {
    const url = c.req.query("url")?.slice(0, 2048);
    if (!url) return c.json({ error: "Add ?url=" }, 400);
    const result = await checkPlatform(url, await getRegistry(), (d) => domainAgeDays(d, deps.fetch, now()));
    const canReport = result.domain != null && siteReportable(result);
    const counts = canReport ? await reportsFor("site", result.domain!) : { genesis: 0, skr: 0 };
    const reports = counts.genesis + counts.skr;
    return c.json({
      ...result,
      reasons: reports ? [...result.reasons, reportLine(counts)] : result.reasons,
      reports, reportsGenesis: counts.genesis, reportsSkr: counts.skr, reportable: canReport, attribution: ATTRIBUTION,
    });
  });

  /** Adds Seeker owners' reports to a token or wallet answer. */
  const withReports = async <T extends { verdict: string; account?: string; signals: { level: string; text: string }[] }>(address: string, r: T) => {
    const canReport = isSolanaAddress(address) && addressReportable(r);
    const counts = canReport ? await reportsFor("address", address) : { genesis: 0, skr: 0 };
    const reports = counts.genesis + counts.skr;
    return {
      ...r,
      signals: reports ? [...r.signals, { level: "caution", text: reportLine(counts) }] : r.signals,
      reports, reportsGenesis: counts.genesis, reportsSkr: counts.skr, reportable: canReport,
    };
  };

  /** F7: a Solana token someone is pushing. Is it safe to buy? */
  app.get("/v1/token", async (c) => {
    const mint = (c.req.query("mint") ?? "").trim();
    if (!mint) return c.json({ error: "Add ?mint=" }, 400);
    const currency = await currencyOf(c.req.query("currency"));
    const token = await checkToken(deps.cg, mint, currency, now());
    // Not a token CoinGecko knows: a wallet someone wants you to pay, or to copy. Check it as one.
    // If Solana doesn't answer, the plain "not a token" answer still stands.
    if (token.verdict === "not_a_token" && isSolanaAddress(mint)) {
      const wallet = await checkWalletAddress(deps.cg, deps.fetch, deps.rpcMainnet, mint, now()).catch(() => null);
      if (wallet) return c.json({ ...(await withReports(mint, wallet)), attribution: ATTRIBUTION });
    }
    return c.json({ ...(await withReports(mint, token)), attribution: ATTRIBUTION });
  });

  /** A Solana wallet address someone handed you, checked with Solana and CoinGecko's wallet data. */
  app.get("/v1/address", async (c) => {
    const address = (c.req.query("address") ?? "").trim();
    if (!isSolanaAddress(address)) return c.json({ error: "Add ?address= with a Solana address" }, 400);
    // A token's address gets the token check, as at /v1/token.
    const token = await checkToken(deps.cg, address, await currencyOf(c.req.query("currency")), now());
    if (token.verdict !== "not_a_token") return c.json({ ...(await withReports(address, token)), attribution: ATTRIBUTION });
    return c.json({ ...(await withReports(address, await checkWalletAddress(deps.cg, deps.fetch, deps.rpcMainnet, address, now()))), attribution: ATTRIBUTION });
  });

  /** A coin offered in a chat ("OTC", "presale", "discount"): is the price below the market? */
  app.get("/v1/offer", async (c) => {
    const asset = (c.req.query("asset") ?? "").trim().slice(0, 20);
    const price = Number(c.req.query("price"));
    if (!/^\$?[A-Za-z][A-Za-z0-9]{0,14}$/.test(asset) || !(price > 0) || !Number.isFinite(price)) {
      return c.json({ error: "Add ?asset=SKR&price=0.02 (the price in USD)" }, 400);
    }
    const currency = await currencyOf(c.req.query("currency"));
    return c.json({ ...(await checkOffer(deps.cg, asset, price, currency)), attribution: ATTRIBUTION });
  });

  /** F6: do the numbers on a profits screenshot match CoinGecko's price history? */
  app.post("/v1/claims", async (c) => {
    const body = await c.req.json<{ claims?: Claim[] }>().catch(() => null);
    const claims = (body?.claims ?? []).filter((x) => x && typeof x.asset === "string" && x.asset.length <= 40);
    if (claims.length === 0) return c.json({ error: "Send {claims:[{asset, price?, date?, gainPct?}]}" }, 400);
    const results = [];
    for (const claim of claims.slice(0, 5)) results.push(await checkClaim(deps.cg, claim, now()));
    const order = ["fake_price", "inflated_gain", "unknown_asset", "no_data", "consistent"];
    const worst = results.map((r) => r.verdict).sort((a, b) => order.indexOf(a) - order.indexOf(b))[0];
    return c.json({ verdict: worst, results, attribution: ATTRIBUTION });
  });

  /**
   * F4: what the scammer is asking you to risk, in your currency. Only for the wallet you signed
   * in with: the session from Sign-In With Solana must name the same address, so nobody can use
   * this API to look up someone else's wallet.
   */
  app.get("/v1/wallet/value", async (c) => {
    const owner = c.req.query("owner") ?? "";
    const bearer = c.req.header("authorization")?.replace(/^Bearer\s+/i, "");
    const signedIn = await readSession(bearer, deps.sessionSecret, now());
    if (!signedIn) return c.json({ error: "Sign in with your wallet first." }, 401);
    if (signedIn !== owner) return c.json({ error: "You can only value the wallet you signed in with." }, 403);
    const currency = await currencyOf(c.req.query("currency"));
    const cluster = c.req.query("cluster") === "devnet" ? deps.rpcDevnet : deps.rpcMainnet;
    const result = await walletValue(deps.cg, deps.fetch, cluster, owner, currency);
    return c.json({ ...result, attribution: ATTRIBUTION });
  });

  /** Seeker: the wallet's Genesis Token, its SKR in your currency, and any fake SKR in it. Mainnet. */
  app.get("/v1/seeker", async (c) => {
    const owner = c.req.query("owner") ?? "";
    const signedIn = await readSession(c.req.header("authorization")?.replace(/^Bearer\s+/i, ""), deps.sessionSecret, now());
    if (!signedIn) return c.json({ error: "Sign in with your wallet first." }, 401);
    if (signedIn !== owner) return c.json({ error: "You can only check the wallet you signed in with." }, 403);
    const currency = await currencyOf(c.req.query("currency"));
    const result = await seekerStatus(deps.cg, deps.fetch, deps.rpcMainnet, owner, currency);
    return c.json({ ...result, attribution: ATTRIBUTION });
  });

  app.notFound((c) => c.json({ error: "Not found" }, 404));

  app.onError((err, c) => {
    if (err instanceof RangeError) return c.json({ error: err.message }, 400);
    if (err instanceof CoinGeckoError) {
      if (err.status === 429) return c.json({ error: "Price data is busy. Try again in a few seconds." }, 503);
      return c.json({ error: "Price data is unavailable right now." }, 502);
    }
    if (err instanceof RpcError) return c.json({ error: "The Solana network didn't answer. Try again." }, 502);
    console.error(err);
    return c.json({ error: "Something went wrong." }, 500);
  });

  return app;
}
