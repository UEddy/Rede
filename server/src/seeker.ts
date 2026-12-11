/**
 * The Seeker side of a wallet: is there a Seeker Genesis Token, how much SKR it holds and what that
 * is worth (CoinGecko), and whether it holds a token pretending to be SKR. Fake "Seeker" tokens are
 * already trading, so this is part of the same job as the rest of reved: spotting the imitation.
 */
import type { CoinGecko, FetchLike } from "./coingecko.js";
import { isSolanaAddress, rpc } from "./wallet.js";

export const SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3";
/** From docs.solanamobile.com (Seeker Genesis Token). The metadata and group address are the same. */
export const SGT_MINT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4";
export const SGT_GROUP = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te";

const TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
const TOKEN_2022 = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";
/** CoinGecko's onchain tokens/multi endpoint takes up to 30 addresses per call. */
const MULTI_BATCH = 30;

interface TokenAccount {
  account: { data: { parsed: { info: { mint: string; tokenAmount: { amount: string; decimals: number; uiAmount: number | null } } } } };
}
interface MintAccount {
  data?: { parsed?: { info?: { mintAuthority?: string | null; extensions?: { extension: string; state?: Record<string, unknown> }[] } } };
}

export interface Lookalike {
  mint: string;
  name: string;
  symbol: string;
  amount: number;
}

export interface SeekerStatus {
  owner: string;
  /** The wallet's Seeker Genesis Token, or null if it holds none. */
  genesis: { mint: string; memberNumber: number | null } | null;
  skr: { amount: number; price: number | null; value: number | null; currency: string };
  /** Tokens in the wallet that call themselves SKR or Seeker but aren't the real mint. */
  lookalikes: Lookalike[];
  checkedAt: string;
}

/** A Seeker Genesis Token is a Token-2022 mint whose mint authority, metadata pointer and group all match. */
export function isGenesisMint(account: MintAccount | null): { memberNumber: number | null } | null {
  const info = account?.data?.parsed?.info;
  if (!info || info.mintAuthority !== SGT_MINT_AUTHORITY) return null;
  const ext = (name: string) => info.extensions?.find((e) => e.extension === name)?.state ?? {};
  if (ext("metadataPointer").metadataAddress !== SGT_GROUP) return null;
  const member = ext("tokenGroupMember");
  if (member.group !== SGT_GROUP) return null;
  return { memberNumber: typeof member.memberNumber === "number" ? member.memberNumber : null };
}

/** Name or symbol that a scammer would copy to pass a token off as SKR. */
export function looksLikeSkr(name: string, symbol: string): boolean {
  return /^\$?skr$/i.test(symbol.trim()) || /\bseeker\b|solana\s*mobile/i.test(name);
}

export async function seekerStatus(
  cg: CoinGecko,
  fetchImpl: FetchLike,
  rpcUrl: string,
  owner: string,
  currency = "usd",
): Promise<SeekerStatus> {
  if (!isSolanaAddress(owner)) throw new RangeError("Not a Solana address");
  const vs = currency.toLowerCase();
  const lists = await Promise.all(
    [TOKEN_PROGRAM, TOKEN_2022].map((programId) =>
      rpc<{ value: TokenAccount[] }>(fetchImpl, rpcUrl, "getTokenAccountsByOwner", [
        owner,
        { programId },
        { encoding: "jsonParsed", commitment: "confirmed" },
      ]),
    ),
  );

  // Only accounts that hold something count: an emptied account means the token was sent on.
  const held = new Map<string, { amount: number; nft: boolean; program: string }>();
  lists.forEach((list, i) => {
    for (const acc of list.value) {
      const info = acc.account.data.parsed.info;
      if (info.tokenAmount.amount === "0") continue;
      const prev = held.get(info.mint);
      // A mint can sit in more than one account: add them up, and it's an NFT only if one unit in all.
      const amount = (prev?.amount ?? 0) + (info.tokenAmount.uiAmount ?? 0);
      held.set(info.mint, {
        amount,
        nft: info.tokenAmount.decimals === 0 && amount === 1,
        program: prev?.program ?? (i === 0 ? TOKEN_PROGRAM : TOKEN_2022),
      });
    }
  });

  // Seeker Genesis Token: one-of-one Token-2022 mints, checked on-chain.
  let genesis: SeekerStatus["genesis"] = null;
  const candidates = [...held].filter(([, h]) => h.nft && h.program === TOKEN_2022).map(([m]) => m).slice(0, 100);
  if (candidates.length) {
    const mints = await rpc<{ value: (MintAccount | null)[] }>(fetchImpl, rpcUrl, "getMultipleAccounts", [
      candidates,
      { encoding: "jsonParsed", commitment: "confirmed" },
    ]);
    mints.value.forEach((acc, i) => {
      const g = genesis ? null : isGenesisMint(acc);
      if (g) genesis = { mint: candidates[i], ...g };
    });
  }

  // SKR, priced by CoinGecko in the user's currency.
  const amount = held.get(SKR_MINT)?.amount ?? 0;
  const prices = await cg
    .get<Record<string, Record<string, number>>>(
      "/simple/token_price/solana",
      { contract_addresses: SKR_MINT, vs_currencies: vs === "usd" ? "usd" : `usd,${vs}` },
      120,
    )
    .catch(() => null);
  const price = prices?.[SKR_MINT]?.[vs] ?? prices?.[SKR_MINT.toLowerCase()]?.[vs] ?? null;

  // Look-alikes: ask CoinGecko what each other fungible token calls itself.
  const others = [...held].filter(([m, h]) => m !== SKR_MINT && !h.nft).map(([m]) => m);
  const lookalikes: Lookalike[] = [];
  for (let i = 0; i < Math.min(others.length, MULTI_BATCH * 2); i += MULTI_BATCH) {
    const batch = others.slice(i, i + MULTI_BATCH);
    const res = await cg
      .get<{ data?: { attributes: { address: string; name: string; symbol: string } }[] }>(
        `/onchain/networks/solana/tokens/multi/${batch.join(",")}`,
        {},
        3600,
      )
      .catch(() => null);
    for (const t of res?.data ?? []) {
      const a = t.attributes;
      if (a.address !== SKR_MINT && looksLikeSkr(a.name ?? "", a.symbol ?? "")) {
        lookalikes.push({ mint: a.address, name: a.name, symbol: a.symbol, amount: held.get(a.address)?.amount ?? 0 });
      }
    }
  }

  return {
    owner,
    genesis,
    skr: { amount, price, value: price == null ? null : amount * price, currency: vs },
    lookalikes,
    checkedAt: new Date().toISOString(),
  };
}

/** How much SKR [owner] holds on mainnet, whichever token program its accounts use. */
export async function skrHeld(fetchImpl: FetchLike, rpcUrl: string, owner: string): Promise<number> {
  if (!isSolanaAddress(owner)) return 0;
  const list = await rpc<{ value: TokenAccount[] }>(fetchImpl, rpcUrl, "getTokenAccountsByOwner", [
    owner,
    { mint: SKR_MINT },
    { encoding: "jsonParsed", commitment: "confirmed" },
  ]);
  return list.value.reduce((n, a) => n + (a.account.data.parsed.info.tokenAmount.uiAmount ?? 0), 0);
}

export async function findGenesis(fetchImpl: FetchLike, rpcUrl: string, owner: string): Promise<{ mint: string; memberNumber: number | null } | null> {
  if (!isSolanaAddress(owner)) return null;
  const list = await rpc<{ value: TokenAccount[] }>(fetchImpl, rpcUrl, "getTokenAccountsByOwner", [
    owner,
    { programId: TOKEN_2022 },
    { encoding: "jsonParsed", commitment: "confirmed" },
  ]);
  const candidates = list.value
    .map((a) => a.account.data.parsed.info)
    .filter((i) => i.tokenAmount.decimals === 0 && i.tokenAmount.amount === "1")
    .map((i) => i.mint)
    .slice(0, 100);
  if (!candidates.length) return null;
  const mints = await rpc<{ value: (MintAccount | null)[] }>(fetchImpl, rpcUrl, "getMultipleAccounts", [
    candidates,
    { encoding: "jsonParsed", commitment: "confirmed" },
  ]);
  for (let i = 0; i < mints.value.length; i++) {
    const g = isGenesisMint(mints.value[i] ?? null);
    if (g) return { mint: candidates[i]!, ...g };
  }
  return null;
}
