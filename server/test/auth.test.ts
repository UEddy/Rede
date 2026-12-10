import { memoryLedger } from "../src/ledger.js";
import { describe, expect, it } from "vitest";
import { base58Decode, checkNonce, issueNonce, parseSiwsMessage, readSession, verifySiws } from "../src/auth.js";

const B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
function base58Encode(bytes: Uint8Array): string {
  let n = 0n;
  for (const b of bytes) n = (n << 8n) | BigInt(b);
  let s = "";
  while (n > 0n) {
    s = B58[Number(n % 58n)] + s;
    n /= 58n;
  }
  for (const b of bytes) {
    if (b !== 0) break;
    s = "1" + s;
  }
  return s;
}
const b64 = (b: Uint8Array) => btoa(String.fromCharCode(...b));
const NOW = Date.parse("2026-12-10T09:00:00Z");

async function wallet() {
  const kp = (await crypto.subtle.generateKey({ name: "Ed25519" }, true, ["sign", "verify"])) as CryptoKeyPair;
  const raw = new Uint8Array(await crypto.subtle.exportKey("raw", kp.publicKey));
  return { address: base58Encode(raw), sign: async (m: Uint8Array<ArrayBuffer>) => new Uint8Array(await crypto.subtle.sign("Ed25519", kp.privateKey, m)) };
}

const message = (domain: string, address: string, nonce: string, issuedAt = "2026-12-10T08:59:00Z") =>
  `${domain} wants you to sign in with your Solana account:\n${address}\n\nSign in to Reved.\n\nURI: https://${domain}\nVersion: 1\nChain ID: mainnet\nNonce: ${nonce}\nIssued At: ${issuedAt}`;

async function signed(domain = "reved.pages.dev", issuedAt?: string, nonce?: string) {
  const w = await wallet();
  const n = nonce ?? (await issueNonce("s3cret", NOW)).nonce;
  const bytes = new TextEncoder().encode(message(domain, w.address, n, issuedAt));
  return { address: w.address, signedMessage: b64(bytes), signature: b64(await w.sign(bytes)) };
}
const opts = { domains: ["reved.pages.dev"], secret: "s3cret", now: NOW };

describe("Sign-In With Solana", () => {
  it("round-trips base58", () => {
    const k = "So11111111111111111111111111111111111111112";
    expect(base58Encode(base58Decode(k))).toBe(k);
    expect(base58Decode(k)).toHaveLength(32);
  });

  it("parses the standard message", () => {
    const f = parseSiwsMessage(message("reved.pages.dev", "abc", "abc123"));
    expect(f).toMatchObject({ domain: "reved.pages.dev", address: "abc", nonce: "abc123" });
  });

  it("accepts a valid sign-in and issues a session", async () => {
    const input = await signed();
    const r = await verifySiws(input, opts);
    expect(r.ok).toBe(true);
    if (!r.ok) return;
    expect(await readSession(r.token, "s3cret", NOW)).toBe(input.address);
    expect(await readSession(r.token, "other", NOW)).toBeNull();
    expect(await readSession(r.token, "s3cret", NOW + 8 * 86_400_000)).toBeNull();
  });

  it("only accepts nonces the server issued, until they expire", async () => {
    const { nonce } = await issueNonce("s3cret", NOW);
    expect(nonce).toMatch(/^[A-Za-z0-9]{37}$/);
    expect(await checkNonce(nonce, "s3cret", NOW + 60_000)).toBe(true);
    expect(await checkNonce(nonce, "s3cret", NOW + 11 * 60_000)).toBe(false);
    expect(await checkNonce(nonce, "other", NOW)).toBe(false);
    expect(await verifySiws(await signed(undefined, undefined, "madeUpNonce123"), opts)).toMatchObject({ ok: false });
  });

  it("accepts each signed sign-in once", async () => {
    const ledger = memoryLedger(() => NOW);
    const input = await signed();
    const withLedger = { ...opts, useNonce: (n: string) => ledger.once(`nonce:${n}`, 11 * 60_000) };
    expect((await verifySiws(input, withLedger)).ok).toBe(true);
    expect(await verifySiws(input, withLedger)).toMatchObject({ ok: false, reason: "That sign-in was already used. Try again." });
  });

  it("rejects a forged signature", async () => {
    const a = await signed();
    const b = await signed();
    expect(await verifySiws({ ...a, signature: b.signature }, opts)).toMatchObject({ ok: false });
  });

  it("rejects another app's domain and old messages", async () => {
    expect(await verifySiws(await signed("evil.app"), opts)).toMatchObject({ ok: false, reason: "The message is for another app." });
    expect(await verifySiws(await signed(undefined, "2026-12-09T08:00:00Z"), opts)).toMatchObject({ ok: false, reason: "The sign-in request has expired." });
  });
});
