import {
  type AccountInfo,
  ComputeBudgetProgram,
  Keypair,
  PublicKey,
  SystemProgram,
  TransactionMessage,
  VersionedTransaction,
  type TransactionInstruction,
} from "@solana/web3.js";
import * as multisig from "@sqds/multisig";

/**
 * F8, the Cool-off Vault: the same pause as the guard, for savings, enforced on-chain.
 *
 * Savings sit in a Squads v4 multisig on devnet with a time lock. Two members:
 *  - the owner (reved on your phone): proposes, approves and executes withdrawals;
 *  - your trusted person (reved on their phone): can vote, which with a threshold of one means
 *    they can cancel any pending withdrawal alone.
 * Every withdrawal waits `timeLock` seconds after approval before Squads will execute it, and the
 * multisig has no config authority, so nobody can shorten the wait without going through it.
 *
 * The server builds every transaction and pays the fees from a devnet key derived from
 * SESSION_SECRET. It signs only transactions it built itself; the phone adds the member's
 * signature and hands the transaction back to be sent.
 */

export const DEMO_TIME_LOCK = 120;
export const DEMO_SAVINGS_LAMPORTS = 50_000_000; // 0.05 devnet SOL
const LAMPORTS = 1_000_000_000;

/** The few chain calls the vault needs, so tests can run against LiteSVM. */
export interface Chain {
  blockhash(): Promise<string>;
  account(key: PublicKey): Promise<AccountInfo<Buffer> | null>;
  balance(key: PublicKey): Promise<number>;
  /** Sends a signed transaction and waits for confirmation. */
  send(tx: VersionedTransaction): Promise<string>;
  /** Runs a transaction without sending it or checking signatures: null if it would succeed,
   * else the error with the program's logs. */
  simulate(tx: VersionedTransaction): Promise<string | null>;
}

export class VaultError extends Error {
  constructor(public status: 400 | 404 | 409 | 503, message: string) {
    super(message);
  }
}

/** The server's devnet fee payer. Derived, so no extra secret has to be stored. */
export async function feePayer(secret: string): Promise<Keypair> {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const seed = new Uint8Array(await crypto.subtle.sign("HMAC", key, new TextEncoder().encode("reved devnet fee payer v1")));
  return Keypair.fromSeed(seed);
}

function key(s: unknown, what: string): PublicKey {
  try {
    if (typeof s !== "string") throw new Error();
    return new PublicKey(s);
  } catch {
    throw new VaultError(400, `That isn't a Solana address (${what}).`);
  }
}

const b64 = (b: Uint8Array) => Buffer.from(b).toString("base64");

async function build(chain: Chain, payer: Keypair, ixs: TransactionInstruction[], extraSigners: Keypair[] = []) {
  const message = new TransactionMessage({ payerKey: payer.publicKey, recentBlockhash: await chain.blockhash(), instructions: ixs }).compileToV0Message();
  const tx = new VersionedTransaction(message);
  tx.sign([payer, ...extraSigners]);
  return tx;
}

/**
 * A transaction the phone must sign: the message bytes to sign, the transaction to return, and a
 * seal over reved's own instructions. With the seal, a wallet may add a priority fee (or Lighthouse
 * checks) and reved still sends it, signing again as fee payer; any other change is refused.
 */
async function forPhone(tx: VersionedTransaction, signer: PublicKey, payer: Keypair) {
  return { tx: b64(tx.serialize()), message: b64(tx.message.serialize()), signer: signer.toBase58(), seal: await seal(payer, tx) };
}

const COMPUTE_BUDGET = ComputeBudgetProgram.programId.toBase58();
const LIGHTHOUSE = "L2TExMFKdjpN9kozasaurPirfHy9P8sbXoAN1qA3S95";
/**
 * The most priority fee a wallet may add to a transaction reved pays for: 100,000 lamports
 * (0.0001 SOL), counted as unit price times unit limit. Without a limit, a transaction may use 1.4M units.
 */
const MAX_PRIORITY_LAMPORTS = 100_000n;
/** The smallest deposit: below this, the fee reved pays is most of what moves. */
export const MIN_DEPOSIT_LAMPORTS = 1_000_000;

/** reved's own instructions in [tx], as text: what the seal covers. */
function ownInstructions(tx: VersionedTransaction): string {
  const keys = tx.message.staticAccountKeys.map((k) => k.toBase58());
  return tx.message.compiledInstructions
    .filter((ix) => ![COMPUTE_BUDGET, LIGHTHOUSE].includes(keys[ix.programIdIndex]))
    .map((ix) => `${keys[ix.programIdIndex]}|${ix.accountKeyIndexes.map((i) => keys[i]).join(",")}|${b64(ix.data)}`)
    .join("\n");
}

async function seal(payer: Keypair, tx: VersionedTransaction): Promise<string> {
  const k = await crypto.subtle.importKey("raw", new Uint8Array(payer.secretKey), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  return b64(new Uint8Array(await crypto.subtle.sign("HMAC", k, new TextEncoder().encode(ownInstructions(tx)))));
}

/** Whether the wallet only added a priority fee or Lighthouse checks to a transaction reved sealed. */
async function onlyFeesAdded(payer: Keypair, tx: VersionedTransaction, sealS: unknown): Promise<boolean> {
  if (typeof sealS !== "string" || tx.message.addressTableLookups.length > 0) return false;
  const keys = tx.message.staticAccountKeys.map((k) => k.toBase58());
  let unitPrice = 0n;
  let unitLimit = 1_400_000n;
  for (const ix of tx.message.compiledInstructions) {
    const program = keys[ix.programIdIndex];
    if (program === COMPUTE_BUDGET) {
      // 2: unit limit (u32), 3: unit price (u64). Others ask for heap or data size, which cost nothing.
      if (ix.data[0] === 3) unitPrice = Buffer.from(ix.data).readBigUInt64LE(1);
      if (ix.data[0] === 2) unitLimit = BigInt(Buffer.from(ix.data).readUInt32LE(1));
      if (![1, 2, 3, 4].includes(ix.data[0])) return false;
    } else if (program === LIGHTHOUSE) {
      // Lighthouse checks only read accounts; one that names reved's fee payer could spend its SOL.
      if (ix.accountKeyIndexes.includes(0)) return false;
    } else if (program !== multisig.PROGRAM_ID.toBase58() && program !== SystemProgram.programId.toBase58()) return false;
    // Squads and System Program instructions are reved's own: the seal below proves they're unchanged.
  }
  // Unit price is in micro-lamports per unit.
  if (unitLimit > 1_400_000n || (unitPrice * unitLimit) / 1_000_000n > MAX_PRIORITY_LAMPORTS) return false;
  return (await seal(payer, tx)) === sealS;
}

async function loadMultisig(chain: Chain, address: PublicKey) {
  const info = await chain.account(address);
  if (!info || !info.owner.equals(multisig.PROGRAM_ID)) throw new VaultError(404, "No vault at that address.");
  return multisig.accounts.Multisig.fromAccountInfo(info)[0];
}

export async function createVault(
  chain: Chain,
  payer: Keypair,
  ownerS: unknown,
  guardianS: unknown,
  timeLock = DEMO_TIME_LOCK,
  grantLamports = DEMO_SAVINGS_LAMPORTS,
) {
  const owner = key(ownerS, "owner");
  const guardian = key(guardianS, "trusted person");
  if (owner.equals(guardian)) throw new VaultError(400, "Your trusted person needs their own key.");
  const createKey = Keypair.generate();
  const [multisigPda] = multisig.getMultisigPda({ createKey: createKey.publicKey });
  const [vaultPda] = multisig.getVaultPda({ multisigPda, index: 0 });
  const [configPda] = multisig.getProgramConfigPda({});
  const cfgInfo = await chain.account(configPda);
  if (!cfgInfo) throw new VaultError(503, "Squads isn't reachable on devnet right now.");
  const programConfig = multisig.accounts.ProgramConfig.fromAccountInfo(cfgInfo)[0];
  const { Permission, Permissions } = multisig.types;

  const tx = await build(chain, payer, [
    multisig.instructions.multisigCreateV2({
      treasury: programConfig.treasury,
      creator: payer.publicKey,
      multisigPda,
      // No config authority: changing the members or the wait needs a vault proposal, which waits too.
      configAuthority: null,
      threshold: 1,
      members: [
        { key: owner, permissions: Permissions.all() },
        { key: guardian, permissions: Permissions.fromPermissions([Permission.Vote]) },
      ],
      timeLock,
      createKey: createKey.publicKey,
      // Rent for finished withdrawals can be closed back to the fee payer that paid it.
      rentCollector: payer.publicKey,
      memo: "reved cool-off vault",
    }),
    // Free test SOL, so the vault has something to protect. The route decides who gets it.
    ...(grantLamports > 0 ? [SystemProgram.transfer({ fromPubkey: payer.publicKey, toPubkey: vaultPda, lamports: grantLamports })] : []),
  ], [createKey]);
  const signature = await chain.send(tx);
  return { multisig: multisigPda.toBase58(), vault: vaultPda.toBase58(), signature, granted: grantLamports };
}

export interface Withdrawal {
  index: number;
  /** A SOL transfer reved made, a change to the vault's settings, or anything else. */
  kind: "transfer" | "settings" | "other";
  /** For settings and other: what it would do, in plain words. */
  change: string | null;
  status: "pending" | "waiting" | "ready" | "sent" | "cancelled" | "rejected";
  lamports: number | null;
  to: string | null;
  approvedAt: number | null;
  readyAt: number | null;
  closedAt: number | null;
  /** Who cancelled it, for a cancelled withdrawal: the owner, or the trusted person stepping in. */
  cancelledBy?: string | null;
}

export async function vaultState(chain: Chain, multisigS: unknown, nowSec = Math.floor(Date.now() / 1000)) {
  const multisigPda = key(multisigS, "vault");
  const ms = await loadMultisig(chain, multisigPda);
  const [vaultPda] = multisig.getVaultPda({ multisigPda, index: 0 });
  const last = Number(ms.transactionIndex);
  const withdrawals: Withdrawal[] = [];
  for (let i = last; i >= 1 && withdrawals.length < 5; i--) {
    const [txPda] = multisig.getTransactionPda({ multisigPda, index: BigInt(i) });
    const [propPda] = multisig.getProposalPda({ multisigPda, transactionIndex: BigInt(i) });
    const [txInfo, propInfo] = await Promise.all([chain.account(txPda), chain.account(propPda)]);
    if (!txInfo) continue;
    const item = readItem(txInfo, ms.timeLock);
    const transfer = item.transfer;
    const proposal = propInfo ? multisig.accounts.Proposal.fromAccountInfo(propInfo)[0] : null;
    const status = proposal?.status ?? null;
    const at = (s: { timestamp?: unknown } | null) => (s && "timestamp" in s ? Number(s.timestamp) : null);
    let w: Withdrawal = { index: i, kind: item.kind, change: item.change, status: "pending", lamports: transfer?.lamports ?? null, to: transfer?.to ?? null, approvedAt: null, readyAt: null, closedAt: null };
    switch (status?.__kind) {
      case "Approved": {
        const approvedAt = at(status)!;
        const readyAt = approvedAt + ms.timeLock;
        w = { ...w, status: nowSec >= readyAt ? "ready" : "waiting", approvedAt, readyAt };
        break;
      }
      case "Executed":
        w = { ...w, status: "sent", closedAt: at(status) };
        break;
      case "Cancelled":
        w = { ...w, status: "cancelled", closedAt: at(status), cancelledBy: proposal?.cancelled[0]?.toBase58() ?? null };
        break;
      case "Rejected":
        w = { ...w, status: "rejected", closedAt: at(status) };
        break;
    }
    withdrawals.push(w);
  }
  const perms = (mask: number) => (mask === 7 ? "owner" : mask === 2 ? "trusted" : "member");
  return {
    cluster: "devnet",
    multisig: multisigPda.toBase58(),
    vault: vaultPda.toBase58(),
    lamports: await chain.balance(vaultPda),
    timeLock: ms.timeLock,
    threshold: ms.threshold,
    // Squads keeps members sorted by key; the owner reads better first.
    members: ms.members.map((m) => ({ key: m.key.toBase58(), role: perms(m.permissions.mask) })).sort((a, b) => (a.role === "owner" ? -1 : b.role === "owner" ? 1 : 0)),
    withdrawals,
    now: nowSec,
  };
}

/**
 * What sits at a transaction index. reved only makes SOL transfers, but the owner's wallet can
 * propose anything Squads allows, and a settings change (dropping the trusted person, shortening
 * the wait, a spending limit that skips it) is just what someone pressuring them would ask for.
 * Squads holds those behind the same wait, so they're reported the same way.
 */
function readItem(info: AccountInfo<Buffer>, timeLock: number): { kind: Withdrawal["kind"]; change: string | null; transfer: { lamports: number; to: string } | null } {
  try {
    const vt = multisig.accounts.VaultTransaction.fromAccountInfo(info)[0];
    const transfer = readTransfer(vt.message);
    return transfer ? { kind: "transfer", change: null, transfer } : { kind: "other", change: "run a transaction reved didn't make", transfer: null };
  } catch {
    // Not a vault transaction.
  }
  try {
    const ct = multisig.accounts.ConfigTransaction.fromAccountInfo(info)[0];
    return { kind: "settings", change: describeChanges(ct.actions, timeLock), transfer: null };
  } catch {
    return { kind: "other", change: "run a transaction reved didn't make", transfer: null };
  }
}

const waitWords = (sec: number) => sec <= 0 ? "no wait" : sec % 86_400 === 0 ? `${sec / 86_400} day${sec === 86_400 ? "" : "s"}` : sec % 3_600 === 0 ? `${sec / 3_600} hour${sec === 3_600 ? "" : "s"}` : sec % 60 === 0 ? `${sec / 60} minute${sec === 60 ? "" : "s"}` : `${sec} seconds`;

export function describeChanges(actions: multisig.generated.ConfigAction[], timeLock: number): string {
  const parts = actions.map((a) => {
    switch (a.__kind) {
      case "AddMember": return "add a member";
      case "RemoveMember": return `remove the member ${a.oldMember.toBase58().slice(0, 4)}…`;
      case "ChangeThreshold": return `need ${a.newThreshold} approval${a.newThreshold === 1 ? "" : "s"}`;
      case "SetTimeLock": return a.newTimeLock < timeLock ? `shorten the wait to ${waitWords(a.newTimeLock)}` : `change the wait to ${waitWords(a.newTimeLock)}`;
      case "AddSpendingLimit": return "add a spending limit that skips the wait";
      case "RemoveSpendingLimit": return "remove a spending limit";
      case "SetRentCollector": return "change who collects rent";
      default: return "change the vault's settings";
    }
  });
  return parts.length ? parts.join(", ") : "change the vault's settings";
}

/** A plain SOL transfer out of the vault, the only kind of withdrawal reved creates. */
function readTransfer(message: multisig.generated.VaultTransactionMessage): { lamports: number; to: string } | null {
  const ix = message.instructions[0];
  if (!ix) return null;
  const program = message.accountKeys[ix.programIdIndex];
  const data = Buffer.from(ix.data);
  if (!program?.equals(SystemProgram.programId) || data.length < 12 || data.readUInt32LE(0) !== 2) return null;
  const to = message.accountKeys[ix.accountIndexes[1]];
  return { lamports: Number(data.readBigUInt64LE(4)), to: to.toBase58() };
}

export async function prepareWithdrawal(chain: Chain, payer: Keypair, multisigS: unknown, memberS: unknown, toS: unknown, lamports: unknown) {
  const multisigPda = key(multisigS, "vault");
  const member = key(memberS, "member");
  const to = key(toS, "destination");
  if (typeof lamports !== "number" || !Number.isSafeInteger(lamports) || lamports <= 0) throw new VaultError(400, "Choose an amount to withdraw.");
  const ms = await loadMultisig(chain, multisigPda);
  const me = ms.members.find((m) => m.key.equals(member));
  if (!me || me.permissions.mask !== 7) throw new VaultError(400, "Only the vault's owner can start a withdrawal.");
  const [vaultPda] = multisig.getVaultPda({ multisigPda, index: 0 });
  const balance = await chain.balance(vaultPda);
  if (lamports > balance) throw new VaultError(400, `The vault holds ${(balance / LAMPORTS).toFixed(4)} SOL.`);
  const transactionIndex = BigInt(Number(ms.transactionIndex) + 1);

  const inner = new TransactionMessage({
    payerKey: vaultPda,
    recentBlockhash: PublicKey.default.toBase58(), // replaced by Squads at execution
    instructions: [SystemProgram.transfer({ fromPubkey: vaultPda, toPubkey: to, lamports })],
  });
  const tx = await build(chain, payer, [
    multisig.instructions.vaultTransactionCreate({
      multisigPda, transactionIndex, creator: member, rentPayer: payer.publicKey, vaultIndex: 0, ephemeralSigners: 0, transactionMessage: inner,
      memo: "reved withdrawal",
    }),
    multisig.instructions.proposalCreate({ multisigPda, transactionIndex, creator: member, rentPayer: payer.publicKey }),
    // Approving starts the wait; nothing can make it shorter.
    multisig.instructions.proposalApprove({ multisigPda, transactionIndex, member }),
  ]);
  return { index: Number(transactionIndex), ...(await forPhone(tx, member, payer)) };
}

export async function prepareCancel(chain: Chain, payer: Keypair, multisigS: unknown, memberS: unknown, index: unknown) {
  const multisigPda = key(multisigS, "vault");
  const member = key(memberS, "member");
  if (typeof index !== "number" || !Number.isSafeInteger(index) || index < 1) throw new VaultError(400, "Which withdrawal?");
  const ms = await loadMultisig(chain, multisigPda);
  if (!ms.members.some((m) => m.key.equals(member))) throw new VaultError(400, "Only the vault's owner or trusted person can cancel.");
  const tx = await build(chain, payer, [
    multisig.instructions.proposalCancel({ multisigPda, transactionIndex: BigInt(index), member, memo: "reved: cancelled" }),
  ]);
  return { index, ...(await forPhone(tx, member, payer)) };
}

export async function prepareExecute(chain: Chain, payer: Keypair, multisigS: unknown, memberS: unknown, index: unknown) {
  const multisigPda = key(multisigS, "vault");
  const member = key(memberS, "member");
  if (typeof index !== "number" || !Number.isSafeInteger(index) || index < 1) throw new VaultError(400, "Which withdrawal?");
  // The SDK only reads the vault transaction (and lookup tables, which reved never uses).
  const connection = {
    getAccountInfo: (k: PublicKey) => chain.account(k),
    getAddressLookupTable: async () => ({ value: null }),
  } as unknown as Parameters<typeof multisig.instructions.vaultTransactionExecute>[0]["connection"];
  const { instruction } = await multisig.instructions.vaultTransactionExecute({ connection, multisigPda, transactionIndex: BigInt(index), member });
  const tx = await build(chain, payer, [instruction]);
  return { index, ...(await forPhone(tx, member, payer)) };
}

/**
 * Asks Solana whether a withdrawal could be sent now, without anyone signing: the program runs
 * the send as it would for real, and its refusal comes back. "Try to send it now" uses this, so
 * the wallet is never asked to sign a transaction that is bound to fail.
 */
export async function tryExecute(chain: Chain, payer: Keypair, multisigS: unknown, memberS: unknown, index: unknown) {
  const p = await prepareExecute(chain, payer, multisigS, memberS, index);
  const tx = VersionedTransaction.deserialize(Buffer.from(p.tx, "base64"));
  const err = await chain.simulate(tx);
  return err == null
    ? { index: p.index, ready: true, reason: "Solana would send it now: the wait is over." }
    : { index: p.index, ready: false, reason: explain(err), raw: err.slice(0, 300) };
}

/** Adds the phone's signature to a transaction the server prepared, and sends it. */
export async function submit(chain: Chain, payer: Keypair, txS: unknown, signerS: unknown, signatureS: unknown) {
  if (typeof txS !== "string" || typeof signatureS !== "string") throw new VaultError(400, "Send {tx, signer, signature}.");
  const tx = VersionedTransaction.deserialize(Buffer.from(txS, "base64"));
  const signer = key(signerS, "signer");
  // Only transactions this server built and paid for: anything else isn't ours to send.
  if (!tx.message.staticAccountKeys[0]?.equals(payer.publicKey)) throw new VaultError(400, "That transaction wasn't prepared by reved.");
  const sig = Buffer.from(signatureS, "base64");
  if (sig.length !== 64) throw new VaultError(400, "A signature is 64 bytes.");
  try {
    tx.addSignature(signer, sig);
  } catch {
    throw new VaultError(400, "That key doesn't need to sign this transaction.");
  }
  try {
    return { signature: await chain.send(tx) };
  } catch (e) {
    throw new VaultError(409, explain(String((e as Error)?.message ?? e)));
  }
}

/**
 * A transaction the phone's wallet signed whole, through Mobile Wallet Adapter. reved's own
 * fee-payer signature must still verify: that proves reved built it and the wallet changed nothing.
 */
export async function submitSigned(chain: Chain, payer: Keypair, signedS: unknown, sealS?: unknown) {
  if (typeof signedS !== "string") throw new VaultError(400, "Send {signedTx}.");
  let tx: VersionedTransaction;
  try {
    tx = VersionedTransaction.deserialize(Buffer.from(signedS, "base64"));
  } catch {
    throw new VaultError(400, "That isn't a Solana transaction.");
  }
  if (!tx.message.staticAccountKeys[0]?.equals(payer.publicKey)) throw new VaultError(400, "That transaction wasn't prepared by reved.");
  const bytes = (b: Uint8Array) => new Uint8Array(b) as Uint8Array<ArrayBuffer>;
  const message = bytes(tx.message.serialize());
  const verifier = await crypto.subtle.importKey("raw", bytes(payer.publicKey.toBytes()), { name: "Ed25519" }, false, ["verify"]);
  if (!(await crypto.subtle.verify("Ed25519", verifier, bytes(tx.signatures[0]), message))) {
    if (!(await onlyFeesAdded(payer, tx, sealS))) throw new VaultError(400, "Your wallet changed the transaction, so reved won't send it.");
    // The wallet added a priority fee: reved's instructions are as sealed, so pay for it again.
    tx.sign([payer]);
  }
  for (let i = 1; i < tx.message.header.numRequiredSignatures; i++) {
    if (tx.signatures[i].every((b) => b === 0)) throw new VaultError(400, "Your wallet didn't sign the transaction.");
  }
  try {
    return { signature: await chain.send(tx) };
  } catch (e) {
    throw new VaultError(409, explain(String((e as Error)?.message ?? e)));
  }
}

/**
 * Moving SOL from your wallet into your vault, straight from your wallet to the vault. Like every
 * other step, reved pays the fee and the wallet only signs (signTransactions): some wallets, Phantom
 * among them in Testnet mode, sign but never answer a request to sign and send.
 */
export async function prepareDeposit(chain: Chain, payer: Keypair, multisigS: unknown, fromS: unknown, lamports: unknown) {
  const multisigPda = key(multisigS, "vault");
  const from = key(fromS, "wallet");
  if (typeof lamports !== "number" || !Number.isSafeInteger(lamports) || lamports <= 0) throw new VaultError(400, "Choose an amount to add.");
  if (lamports < MIN_DEPOSIT_LAMPORTS) throw new VaultError(400, "Add at least 0.001 SOL.");
  await loadMultisig(chain, multisigPda);
  const [vaultPda] = multisig.getVaultPda({ multisigPda, index: 0 });
  const balance = await chain.balance(from);
  if (balance < lamports) {
    throw new VaultError(400, `Your wallet has ${(balance / LAMPORTS).toFixed(4)} devnet SOL. Get more free at faucet.solana.com.`);
  }
  const tx = await build(chain, payer, [SystemProgram.transfer({ fromPubkey: from, toPubkey: vaultPda, lamports })]);
  return { vault: vaultPda.toBase58(), ...(await forPhone(tx, from, payer)) };
}

/** Squads v4 error codes (Anchor custom errors from 6000) that people can act on. */
const SQUADS_ERRORS: Record<number, string> = {
  6021: "Solana refused: the wait isn't over yet. Squads won't release it before the countdown ends.",
  6008: "That withdrawal was already sent or cancelled.",
  6012: "That withdrawal was already cancelled.",
  6010: "That withdrawal was already approved.",
  6004: "That key isn't allowed to do this in this vault.",
  6005: "That key isn't a member of this vault.",
  6007: "A newer withdrawal replaced that one. Start it again.",
};

/**
 * Squads and Solana errors in words people understand. Anything unrecognised keeps a short piece
 * of the raw error, so a failure can still be traced.
 */
export function explain(raw: string): string {
  const custom = /custom program error: 0x([0-9a-f]+)|"Custom":(\d+)/i.exec(raw);
  const code = custom ? (custom[1] ? parseInt(custom[1], 16) : Number(custom[2])) : null;
  if (code != null && SQUADS_ERRORS[code]) return SQUADS_ERRORS[code];
  if (/TimeLockNotReleased/.test(raw)) return SQUADS_ERRORS[6021];
  if (/InvalidProposalStatus/.test(raw)) return SQUADS_ERRORS[6008];
  if (/insufficient (funds|lamports)|custom program error: 0x1\b/i.test(raw)) return "Not enough devnet SOL for that.";
  if (/Blockhash not found|block height exceeded/i.test(raw)) return "That took too long. Try again.";
  return `Solana devnet refused the transaction (${raw.replace(/\s+/g, " ").slice(0, 160)}).`;
}

/** Base58, as Solana writes signatures. */
function bs58encode(bytes: Uint8Array): string {
  const alphabet = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";
  let n = BigInt("0x" + (Buffer.from(bytes).toString("hex") || "0"));
  let out = "";
  while (n > 0n) { out = alphabet[Number(n % 58n)] + out; n /= 58n; }
  for (const b of bytes) { if (b !== 0) break; out = "1" + out; }
  return out;
}

/** Errors that mean the RPC node we reached is behind, not that the transaction is wrong. */
const LAGGING = /Blockhash not found|AccountNotInitialized|0xbc4\b|could not find account|AccountNotFound/i;

/** Solana RPC over fetch, for the Worker. */
export function rpcChain(url: string, fetcher: typeof fetch = fetch): Chain {
  let id = 0;
  async function call<T>(method: string, params: unknown[]): Promise<T> {
    const res = await fetcher(url, { method: "POST", headers: { "content-type": "application/json", "user-agent": "reved-api/1.0" }, body: JSON.stringify({ jsonrpc: "2.0", id: ++id, method, params }) });
    if (!res.ok) throw new VaultError(503, `Solana devnet answered ${res.status}: ${(await res.text().catch(() => "")).slice(0, 120)}`);
    const json = (await res.json()) as { result?: T; error?: { message: string; data?: { logs?: string[] } } };
    if (json.error) throw new Error(`${json.error.message} ${(json.error.data?.logs ?? []).join(" ")}`);
    return json.result as T;
  }
  return {
    blockhash: async () => (await call<{ value: { blockhash: string } }>("getLatestBlockhash", [{ commitment: "confirmed" }])).value.blockhash,
    balance: async (k) => (await call<{ value: number }>("getBalance", [k.toBase58(), { commitment: "confirmed" }])).value,
    account: async (k) => {
      const r = await call<{ value: { data: [string, string]; owner: string; lamports: number; executable: boolean; rentEpoch: number } | null }>(
        "getAccountInfo", [k.toBase58(), { encoding: "base64", commitment: "confirmed" }],
      );
      if (!r.value) return null;
      return { data: Buffer.from(r.value.data[0], "base64"), owner: new PublicKey(r.value.owner), lamports: r.value.lamports, executable: r.value.executable, rentEpoch: r.value.rentEpoch };
    },
    simulate: async (tx) => {
      const r = await call<{ value: { err: unknown; logs?: string[] | null } }>("simulateTransaction", [
        b64(tx.serialize()), { encoding: "base64", sigVerify: false, replaceRecentBlockhash: true, commitment: "confirmed" },
      ]);
      return r.value.err == null ? null : `${JSON.stringify(r.value.err)} ${(r.value.logs ?? []).join(" ")}`;
    },
    send: async (tx) => {
      // Devnet's public RPC is several nodes behind one address, and the one that simulates can lag
      // the one that confirmed the vault a second ago. The same signed transaction can be sent again.
      let sig = "";
      for (let attempt = 0; ; attempt++) {
        try {
          sig = await call<string>("sendTransaction", [b64(tx.serialize()), { encoding: "base64", preflightCommitment: "confirmed" }]);
          break;
        } catch (e) {
          const message = String((e as Error)?.message ?? e);
          // Sent before (a retry after a lost answer): its fate is in the signature status below.
          if (/already been processed/i.test(message)) { sig = bs58encode(tx.signatures[0]); break; }
          if (attempt >= 3 || !LAGGING.test(message)) throw e;
          await new Promise((r) => setTimeout(r, 1500));
        }
      }
      for (let i = 0; i < 30; i++) {
        const st = await call<{ value: ({ confirmationStatus?: string; err: unknown } | null)[] }>("getSignatureStatuses", [[sig]]);
        const s = st.value[0];
        if (s?.err) throw new Error(`Transaction failed: ${JSON.stringify(s.err)}`);
        if (s?.confirmationStatus === "confirmed" || s?.confirmationStatus === "finalized") return sig;
        await new Promise((r) => setTimeout(r, 1000));
      }
      return sig;
    },
  };
}
