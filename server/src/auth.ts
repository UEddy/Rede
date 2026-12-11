/**
 * Sign-In With Solana (SIWS). The phone signs a standard SIWS message with the user's wallet
 * through Seeker Connect; the server checks it and returns a short-lived session token.
 */

const B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

export function base58Decode(s: string): Uint8Array<ArrayBuffer> {
  let n = 0n;
  for (const c of s) {
    const i = B58.indexOf(c);
    if (i < 0) throw new RangeError("Bad base58");
    n = n * 58n + BigInt(i);
  }
  const bytes: number[] = [];
  while (n > 0n) {
    bytes.unshift(Number(n & 0xffn));
    n >>= 8n;
  }
  for (const c of s) {
    if (c !== "1") break;
    bytes.unshift(0);
  }
  return Uint8Array.from(bytes);
}

const b64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0));
const b64url = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");

export interface SiwsFields {
  domain: string;
  address: string;
  issuedAt?: string;
  expirationTime?: string;
  nonce?: string;
}

/** Reads the fields we check from a SIWS (EIP-4361 style) message. */
export function parseSiwsMessage(message: string): SiwsFields | null {
  const lines = message.split("\n");
  const head = /^(\S+) wants you to sign in with your Solana account:$/.exec(lines[0] ?? "");
  const address = lines[1]?.trim();
  if (!head || !address) return null;
  const field = (name: string) => lines.find((l) => l.startsWith(`${name}: `))?.slice(name.length + 2).trim();
  return {
    domain: head[1],
    address,
    issuedAt: field("Issued At"),
    expirationTime: field("Expiration Time"),
    nonce: field("Nonce"),
  };
}

async function hmac(secret: string, data: string): Promise<Uint8Array> {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(data)));
}

const ALNUM = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789";
const NONCE_TTL_MS = 10 * 60_000;

/**
 * A stateless, server-signed nonce (alphanumeric, as SIWS requires): 12 random characters,
 * the expiry in base 36, then 16 hex characters of HMAC over both.
 */
export async function issueNonce(secret: string, now = Date.now()): Promise<{ nonce: string; expiresAt: string }> {
  const rnd = crypto.getRandomValues(new Uint8Array(12));
  const r = Array.from(rnd, (b) => ALNUM[b % ALNUM.length]).join("");
  const exp = now + NONCE_TTL_MS;
  const e = exp.toString(36).padStart(9, "0");
  const mac = Array.from((await hmac(secret, `nonce.${r}.${e}`)).slice(0, 8), (b) => b.toString(16).padStart(2, "0")).join("");
  return { nonce: `${r}${e}${mac}`, expiresAt: new Date(exp).toISOString() };
}

export async function checkNonce(nonce: string | undefined, secret: string, now = Date.now()): Promise<boolean> {
  if (!nonce || nonce.length !== 37) return false;
  const r = nonce.slice(0, 12);
  const e = nonce.slice(12, 21);
  const mac = Array.from((await hmac(secret, `nonce.${r}.${e}`)).slice(0, 8), (b) => b.toString(16).padStart(2, "0")).join("");
  return mac === nonce.slice(21) && parseInt(e, 36) >= now;
}

export interface SiwsInput {
  address: string;
  /** Base64 of the exact bytes the wallet signed. */
  signedMessage: string;
  /** Base64 Ed25519 signature. */
  signature: string;
}

export type SiwsResult = { ok: true; address: string; token: string; expiresAt: string } | { ok: false; reason: string };

export async function verifySiws(
  input: SiwsInput,
  opts: {
    domains: string[];
    secret: string;
    now?: number;
    maxAgeMs?: number;
    requireNonce?: boolean;
    /** Marks the nonce used; false when it was used before, so a signed message can't be replayed. */
    useNonce?: (nonce: string) => Promise<boolean>;
  },
): Promise<SiwsResult> {
  const now = opts.now ?? Date.now();
  let message: Uint8Array<ArrayBuffer>, signature: Uint8Array<ArrayBuffer>, publicKey: Uint8Array<ArrayBuffer>;
  try {
    message = b64(input.signedMessage);
    signature = b64(input.signature);
    publicKey = base58Decode(input.address);
  } catch {
    return { ok: false, reason: "Malformed sign-in data." };
  }
  if (publicKey.length !== 32 || signature.length !== 64) return { ok: false, reason: "Malformed sign-in data." };

  const fields = parseSiwsMessage(new TextDecoder().decode(message));
  if (!fields) return { ok: false, reason: "Not a Sign-In With Solana message." };
  if (fields.address !== input.address) return { ok: false, reason: "The message is for another account." };
  if (!opts.domains.includes(fields.domain)) return { ok: false, reason: "The message is for another app." };
  const issued = fields.issuedAt ? Date.parse(fields.issuedAt) : NaN;
  if (Number.isNaN(issued) || Math.abs(now - issued) > (opts.maxAgeMs ?? 10 * 60_000)) {
    return { ok: false, reason: "The sign-in request has expired." };
  }
  if (fields.expirationTime && Date.parse(fields.expirationTime) < now) {
    return { ok: false, reason: "The sign-in request has expired." };
  }
  if ((opts.requireNonce ?? true) && !(await checkNonce(fields.nonce, opts.secret, now))) {
    return { ok: false, reason: "The sign-in request wasn't issued by reved, or has expired." };
  }

  const key = await crypto.subtle.importKey("raw", publicKey, { name: "Ed25519" }, false, ["verify"]);
  const valid = await crypto.subtle.verify("Ed25519", key, signature, message);
  if (!valid) return { ok: false, reason: "The signature doesn't match." };
  if (opts.useNonce && fields.nonce && !(await opts.useNonce(fields.nonce))) {
    return { ok: false, reason: "That sign-in was already used. Try again." };
  }

  return { ok: true, address: input.address, ...(await issueSession(input.address, opts.secret, now)) };
}

/** A session token for a wallet that just proved itself, valid for 7 days. */
export async function issueSession(address: string, secret: string, now = Date.now()): Promise<{ token: string; expiresAt: string }> {
  const expiresAt = new Date(now + 7 * 24 * 3600_000).toISOString();
  const payload = `${address}.${Date.parse(expiresAt)}`;
  return { token: `${payload}.${b64url(await hmac(secret, payload))}`, expiresAt };
}

/** Returns the wallet address a session token was issued to, or null. */
export async function readSession(token: string | undefined, secret: string, now = Date.now()): Promise<string | null> {
  if (!token) return null;
  const parts = token.split(".");
  if (parts.length !== 3) return null;
  const [address, exp, mac] = parts;
  if (Number(exp) < now) return null;
  const expected = b64url(await hmac(secret, `${address}.${exp}`));
  if (expected.length !== mac.length) return null;
  let diff = 0;
  for (let i = 0; i < mac.length; i++) diff |= expected.charCodeAt(i) ^ mac.charCodeAt(i);
  return diff === 0 ? address : null;
}

/** What a reved key signs to see the vaults it guards. [minute] is Unix time in minutes. */
export const guardingMessage = (member: string, minute: number) => `reved: ${member} checks its vaults at ${minute}`;

/** Whether [member] signed [guardingMessage] within five minutes of [nowMs]. */
export async function memberAsked(member: string, minute: unknown, proof: unknown, nowMs: number): Promise<boolean> {
  const m = Number(minute);
  if (!Number.isInteger(m) || Math.abs(m - Math.floor(nowMs / 60_000)) > 5 || typeof proof !== "string") return false;
  try {
    const key = await crypto.subtle.importKey("raw", base58Decode(member), { name: "Ed25519" }, false, ["verify"]);
    const sig = Uint8Array.from(atob(proof), (ch) => ch.charCodeAt(0));
    return await crypto.subtle.verify("Ed25519", key, sig, new TextEncoder().encode(guardingMessage(member, m)));
  } catch {
    return false;
  }
}

/** What a reved key on the phone signs to agree to own a vault made by a signed-in wallet. */
export const ownerMessage = (owner: string, signedIn: string) => `reved: ${owner} owns a vault for ${signedIn}`;

/** Whether [owner] signed [ownerMessage] for this signed-in wallet. */
export async function ownerAgreed(owner: unknown, signedIn: string, proof: unknown): Promise<boolean> {
  if (typeof owner !== "string" || typeof proof !== "string") return false;
  try {
    const key = await crypto.subtle.importKey("raw", base58Decode(owner), { name: "Ed25519" }, false, ["verify"]);
    const sig = Uint8Array.from(atob(proof), (ch) => ch.charCodeAt(0));
    return await crypto.subtle.verify("Ed25519", key, sig, new TextEncoder().encode(ownerMessage(owner, signedIn)));
  } catch {
    return false;
  }
}
