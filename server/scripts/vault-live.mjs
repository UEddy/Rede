// Live end-to-end run of the Cool-off Vault against the deployed API on Solana devnet.
// npm run vault:live  (about 2.5 minutes: it waits out the real 2-minute time lock)
import { createRequire } from "node:module";
const require = createRequire(import.meta.url);
const { ComputeBudgetProgram, Keypair, TransactionMessage, VersionedTransaction } = require("@solana/web3.js");
const nacl = { sign: (msg, kp) => require("@noble/curves/ed25519").ed25519.sign(msg, kp.secretKey.slice(0, 32)) };

const API = process.env.REVED_API ?? "https://reved-api.eddyudotong.workers.dev";
const b64 = (b) => Buffer.from(b).toString("base64");
const log = (...a) => console.log(new Date().toISOString().slice(11, 19), ...a);
async function call(method, path, body, token) {
  const r = await fetch(API + path, {
    method, headers: { "content-type": "application/json", ...(token ? { authorization: `Bearer ${token}` } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  const j = await r.json();
  if (!r.ok) throw new Error(`${method} ${path} -> ${r.status} ${JSON.stringify(j)}`);
  return j;
}
const sign = async (prepared, kp) =>
  call("POST", "/v1/vault/submit", { tx: prepared.tx, signer: prepared.signer, signature: b64(nacl.sign(Buffer.from(prepared.message, "base64"), kp)) });

// What a wallet does through Seeker Connect's signTransactions, here with a priority fee added the way
// some wallets do: it signs the whole transaction and hands it back, and reved sends it.
const walletSends = async (prepared, kp) => {
  const m = TransactionMessage.decompile(VersionedTransaction.deserialize(Buffer.from(prepared.tx, "base64")).message);
  const fee = [ComputeBudgetProgram.setComputeUnitLimit({ units: 400_000 }), ComputeBudgetProgram.setComputeUnitPrice({ microLamports: 5_000 })];
  const tx = new VersionedTransaction(new TransactionMessage({ ...m, instructions: [...fee, ...m.instructions] }).compileToV0Message());
  tx.sign([kp]);
  return call("POST", "/v1/vault/submit", { signedTx: b64(tx.serialize()), seal: prepared.seal });
};

const owner = Keypair.generate(), ada = Keypair.generate(), dest = Keypair.generate();
const me = owner.publicKey.toBase58();

// 1. Sign in with Solana as the owner.
const { nonce } = await call("GET", "/v1/auth/nonce");
const msg = `reved-api.eddyudotong.workers.dev wants you to sign in with your Solana account:\n${me}\n\nSign in to reved\n\nURI: https://reved-api.eddyudotong.workers.dev\nVersion: 1\nChain ID: devnet\nNonce: ${nonce}\nIssued At: ${new Date().toISOString()}`;
const session = await call("POST", "/v1/auth/siws", { address: me, signedMessage: b64(Buffer.from(msg)), signature: b64(nacl.sign(Buffer.from(msg), owner)) });
log("signed in", me.slice(0, 6));

// 2. Create the vault: owner + Ada (vote only), 120 s time lock, 0.05 SOL demo savings.
const v = await call("POST", "/v1/vault", { owner: me, trusted: ada.publicKey.toBase58() }, session.token);
log("vault created", v.multisig, "tx", v.signature, "test SOL:", v.grant);
if (v.grant !== "allowance" && v.grant !== "genesis") {
  log("This vault got no free test SOL (today's allowance is used up), so the withdrawal steps can't run. Try again tomorrow.");
  process.exit(2);
}
let s = await call("GET", `/v1/vault/${v.multisig}?currency=usd`);
log("balance", s.lamports / 1e9, "SOL =", s.value?.amount?.toFixed(2), "USD; members", s.members.map((m) => m.role).join(","));

// 3. Scammer-pressured withdrawal; Ada cancels it from her phone.
let p = await call("POST", `/v1/vault/${v.multisig}/withdraw`, { member: me, to: dest.publicKey.toBase58(), lamports: 20_000_000 }, session.token);
await sign(p, owner);
s = await call("GET", `/v1/vault/${v.multisig}`);
log("withdrawal", p.index, "status", s.withdrawals[0].status, "ready in", s.withdrawals[0].readyAt - s.now, "s");
try { await sign(await call("POST", `/v1/vault/${v.multisig}/execute`, { member: me, index: p.index }), owner); log("!! early send went through"); }
catch (e) { log("early send refused:", e.message.match(/"error":"([^"]+)"/)?.[1] ?? e.message); }
await sign(await call("POST", `/v1/vault/${v.multisig}/cancel`, { member: ada.publicKey.toBase58(), index: p.index }), ada);
s = await call("GET", `/v1/vault/${v.multisig}`);
log("after Ada cancel:", s.withdrawals.find((w) => w.index === p.index).status);

// 4. A real withdrawal waits out the time lock and is sent. This time the owner signs as a wallet
// does, adding a priority fee, so the wallet path runs on devnet too.
p = await call("POST", `/v1/vault/${v.multisig}/withdraw`, { member: me, to: dest.publicKey.toBase58(), lamports: 10_000_000 }, session.token);
await walletSends(p, owner);
log("second withdrawal signed the wallet's way, with a priority fee");
s = await call("GET", `/v1/vault/${v.multisig}`);
const wait = s.withdrawals.find((w) => w.index === p.index).readyAt - s.now + 3;
log("second withdrawal waiting", wait, "s");
await new Promise((r) => setTimeout(r, wait * 1000));
const sent = await walletSends(await call("POST", `/v1/vault/${v.multisig}/execute`, { member: me, index: p.index }), owner);
s = await call("GET", `/v1/vault/${v.multisig}`);
log("sent", sent.signature, "status", s.withdrawals.find((w) => w.index === p.index).status, "vault left", s.lamports / 1e9, "SOL");
log("explorer https://explorer.solana.com/address/" + v.multisig + "?cluster=devnet");
