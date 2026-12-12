/**
 * Thanks in SKR, on mainnet: when your trusted person cancels a withdrawal from your vault, you can
 * send them SKR from your own wallet. The server only builds the transaction; your wallet signs it
 * and pays its fee, so reved never holds or moves anyone's SKR.
 */
import {
  ComputeBudgetProgram,
  PublicKey,
  SystemProgram,
  TransactionInstruction,
  TransactionMessage,
  VersionedTransaction,
} from "@solana/web3.js";
import { SKR_MINT } from "./seeker.js";
import { type Chain, VaultError } from "./vault.js";

const ATA_PROGRAM = new PublicKey("ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL");
const MEMO_PROGRAM = new PublicKey("MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr");
const TOKEN_PROGRAMS = ["TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA", "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb"];
export const THANKS_MIN = 1;
export const THANKS_MAX = 10_000;
export const THANKS_MEMO = "reved: thanks for stopping a withdrawal";

const b64 = (bytes: Uint8Array) => Buffer.from(bytes).toString("base64");

function address(value: unknown, whose: string): PublicKey {
  try {
    const k = new PublicKey(String(value ?? ""));
    if (!PublicKey.isOnCurve(k.toBytes())) throw new Error("off curve");
    return k;
  } catch {
    throw new VaultError(400, `That isn't a wallet address (${whose}).`);
  }
}

/** The token account [owner] holds [mint] in, under [program]. */
export function tokenAccount(owner: PublicKey, mint: PublicKey, program: PublicKey): PublicKey {
  return PublicKey.findProgramAddressSync([owner.toBuffer(), program.toBuffer(), mint.toBuffer()], ATA_PROGRAM)[0];
}

function whole(raw: bigint, decimals: number): string {
  const unit = 10n ** BigInt(decimals);
  const int = raw / unit;
  const frac = (raw % unit).toString().padStart(decimals, "0").slice(0, 2).replace(/0+$/, "");
  return int.toLocaleString("en-US") + (frac ? `.${frac}` : "");
}

/**
 * Builds the thank-you: [amount] whole SKR from [fromS] to [toS], with the receiver's SKR account
 * made if they have none yet (the sender pays its rent) and a memo saying why.
 */
export async function prepareThanks(chain: Chain, fromS: unknown, toS: unknown, amountS: unknown) {
  const from = address(fromS, "yours");
  const to = address(toS, "your trusted person's");
  if (from.equals(to)) throw new VaultError(400, "That's your own wallet. Use your trusted person's wallet address.");
  const amount = Number(amountS);
  if (!Number.isInteger(amount) || amount < THANKS_MIN || amount > THANKS_MAX) {
    throw new VaultError(400, `Send a whole number of SKR, from ${THANKS_MIN} to ${THANKS_MAX.toLocaleString("en-US")}.`);
  }
  const mint = new PublicKey(SKR_MINT);
  const mintInfo = await chain.account(mint);
  if (!mintInfo || !TOKEN_PROGRAMS.includes(mintInfo.owner.toBase58())) throw new VaultError(503, "SKR couldn't be read on Solana just now. Try again.");
  const program = mintInfo.owner;
  const decimals = mintInfo.data[44]!;
  const raw = BigInt(amount) * 10n ** BigInt(decimals);

  const source = tokenAccount(from, mint, program);
  const dest = tokenAccount(to, mint, program);
  const [sourceInfo, destInfo] = await Promise.all([chain.account(source), chain.account(dest)]);
  const held = sourceInfo && sourceInfo.data.length >= 72 ? sourceInfo.data.readBigUInt64LE(64) : 0n;
  if (held < raw) throw new VaultError(400, held === 0n ? "This wallet holds no SKR." : `This wallet holds ${whole(held, decimals)} SKR.`);

  const transferData = Buffer.alloc(10);
  transferData[0] = 12; // TransferChecked
  transferData.writeBigUInt64LE(raw, 1);
  transferData[9] = decimals;
  const instructions = [
    ComputeBudgetProgram.setComputeUnitLimit({ units: 60_000 }),
    // Makes the receiver's SKR account if it's missing, and does nothing if it's there.
    new TransactionInstruction({
      programId: ATA_PROGRAM,
      keys: [
        { pubkey: from, isSigner: true, isWritable: true },
        { pubkey: dest, isSigner: false, isWritable: true },
        { pubkey: to, isSigner: false, isWritable: false },
        { pubkey: mint, isSigner: false, isWritable: false },
        { pubkey: SystemProgram.programId, isSigner: false, isWritable: false },
        { pubkey: program, isSigner: false, isWritable: false },
      ],
      data: Buffer.from([1]),
    }),
    new TransactionInstruction({
      programId: program,
      keys: [
        { pubkey: source, isSigner: false, isWritable: true },
        { pubkey: mint, isSigner: false, isWritable: false },
        { pubkey: dest, isSigner: false, isWritable: true },
        { pubkey: from, isSigner: true, isWritable: false },
      ],
      data: transferData,
    }),
    new TransactionInstruction({ programId: MEMO_PROGRAM, keys: [{ pubkey: from, isSigner: true, isWritable: false }], data: Buffer.from(THANKS_MEMO) }),
  ];
  const message = new TransactionMessage({ payerKey: from, recentBlockhash: await chain.blockhash(), instructions }).compileToV0Message();
  return {
    tx: b64(new VersionedTransaction(message).serialize()),
    from: from.toBase58(),
    to: to.toBase58(),
    amount,
    /** True when the receiver had no SKR account, so the sender also pays its rent (about 0.002 SOL). */
    newAccount: !destInfo,
  };
}

/**
 * The relay for wallets that sign but don't send: it sends only a thank-you exactly like the one
 * [prepareThanks] builds (SKR to one account, the memo, nothing else), signed by its fee payer.
 */
export function checkThanks(tx: VersionedTransaction): string | null {
  const m = tx.message;
  const keys = m.staticAccountKeys;
  if (m.addressTableLookups.length > 0) return "Lookup tables aren't used by a thank-you.";
  if (!tx.signatures[0] || tx.signatures[0].every((b) => b === 0)) return "The wallet didn't sign it.";
  let transfers = 0;
  let memo = false;
  for (const ix of m.compiledInstructions) {
    const program = keys[ix.programIdIndex]!.toBase58();
    const data = Buffer.from(ix.data);
    if (program === ComputeBudgetProgram.programId.toBase58()) continue;
    if (program === ATA_PROGRAM.toBase58()) {
      if (data.length !== 1 || data[0] !== 1) return "Only the receiver's SKR account may be made.";
      continue;
    }
    if (program === MEMO_PROGRAM.toBase58()) {
      memo = data.toString() === THANKS_MEMO;
      if (!memo) return "That memo isn't reved's.";
      continue;
    }
    if (TOKEN_PROGRAMS.includes(program)) {
      if (data[0] !== 12 || data.length !== 10) return "Only a checked SKR transfer is allowed.";
      if (keys[ix.accountKeyIndexes[1]!]!.toBase58() !== SKR_MINT) return "That isn't SKR.";
      if (ix.accountKeyIndexes[3] !== 0) return "The SKR has to come from the wallet that pays the fee.";
      transfers++;
      continue;
    }
    return "That transaction does something besides send SKR.";
  }
  if (transfers !== 1 || !memo) return "That isn't a reved thank-you.";
  return null;
}

export async function sendThanks(chain: Chain, signedS: unknown) {
  let tx: VersionedTransaction;
  try {
    tx = VersionedTransaction.deserialize(Buffer.from(String(signedS ?? ""), "base64"));
  } catch {
    throw new VaultError(400, "That isn't a signed transaction.");
  }
  const problem = checkThanks(tx);
  if (problem) throw new VaultError(400, problem);
  return { signature: await chain.send(tx) };
}
