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
  opts: { domains: string[]; secret: string; now?: number; maxAgeMs?: number },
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

  const key = await crypto.subtle.importKey("raw", publicKey, { name: "Ed25519" }, false, ["verify"]);
  const valid = await crypto.subtle.verify("Ed25519", key, signature, message);
  if (!valid) return { ok: false, reason: "The signature doesn't match." };

  const expiresAt = new Date(now + 7 * 24 * 3600_000).toISOString();
  const payload = `${input.address}.${Date.parse(expiresAt)}`;
  const token = `${payload}.${b64url(await hmac(opts.secret, payload))}`;
  return { ok: true, address: input.address, token, expiresAt };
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
