import { ComputeBudgetProgram, Keypair, PublicKey, SystemProgram, TransactionInstruction, TransactionMessage, VersionedTransaction } from "@solana/web3.js";
import * as multisig from "@sqds/multisig";
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { LiteSVM } from "litesvm";
import { ed25519 } from "@noble/curves/ed25519";
import { beforeEach, describe, expect, it } from "vitest";
import { createApp } from "../src/app.js";
import { guardingMessage, issueSession, ownerMessage } from "../src/auth.js";
import { CoinGecko } from "../src/coingecko.js";
import { mockFetch } from "./mock.js";
import {
  type Chain,
  createVault,
  explain,
  tryExecute,
  DEMO_SAVINGS_LAMPORTS,
  DEMO_TIME_LOCK,
  feePayer,
  prepareCancel,
  prepareExecute,
  prepareWithdrawal,
  submit,
  submitSigned,
  prepareDeposit,
  vaultState,
  VaultError,
} from "../src/vault.js";

/**
 * Runs the vault against the real Squads v4 program (copied from devnet into test/fixtures) in
 * LiteSVM, a local Solana VM. Every transaction here is one the API would send to devnet.
 */
const fixture = (f: string) => fileURLToPath(new URL(`./fixtures/${f}`, import.meta.url));
// LiteSVM speaks @solana/kit; its address type is a branded string.
type Addr = Parameters<LiteSVM["getAccount"]>[0];
const addr = (k: PublicKey) => k.toBase58() as Addr;

function liteChain(svm: LiteSVM): Chain {
  return {
    blockhash: async () => svm.latestBlockhash(),
    balance: async (k) => Number(svm.getBalance(addr(k)) ?? 0n),
    account: async (k) => {
      const a = svm.getAccount(addr(k));
      if (!a.exists) return null;
      return { data: Buffer.from(a.data), owner: new PublicKey(a.programAddress), lamports: Number(a.lamports), executable: a.executable, rentEpoch: 0 };
    },
    simulate: async (tx: VersionedTransaction) => {
      svm.withSigverify(false);
      try {
        const keys = tx.message.staticAccountKeys.slice(0, tx.message.header.numRequiredSignatures);
        const signatures = Object.fromEntries(keys.map((k, i) => [k.toBase58(), tx.signatures[i]]));
        const r = svm.simulateTransaction({ messageBytes: tx.message.serialize(), signatures } as unknown as Parameters<LiteSVM["simulateTransaction"]>[0]);
        return "err" in r && typeof r.err === "function" ? `${String(r.err())} ${r.meta().logs().join(" ")}` : null;
      } finally {
        svm.withSigverify(true);
      }
    },
    send: async (tx: VersionedTransaction) => {
      const keys = tx.message.staticAccountKeys.slice(0, tx.message.header.numRequiredSignatures);
      const signatures = Object.fromEntries(keys.map((k, i) => [k.toBase58(), tx.signatures[i]]));
      const r = svm.sendTransaction({ messageBytes: tx.message.serialize(), signatures } as unknown as Parameters<LiteSVM["sendTransaction"]>[0]);
      svm.expireBlockhash();
      if ("err" in r && typeof r.err === "function") throw new Error(`${String(r.err())} ${r.meta().logs().join(" ")}`);
      return "ok";
    },
  };
}

/** What the phone does: sign the message bytes with its key, send the signature back. */
function phoneSigns(p: { message: string }, k: Keypair) {
  return Buffer.from(ed25519.sign(Buffer.from(p.message, "base64"), k.secretKey.slice(0, 32))).toString("base64");
}

describe("cool-off vault on Squads v4 (F8)", () => {
  let svm: LiteSVM;
  let chain: Chain;
  let payer: Keypair;
  const owner = Keypair.generate();
  const trusted = Keypair.generate();
  const stranger = Keypair.generate();
  const scammer = Keypair.generate().publicKey;

  function advance(seconds: number) {
    const clock = svm.getClock();
    clock.unixTimestamp = clock.unixTimestamp + BigInt(seconds);
    svm.setClock(clock);
  }
  const now = () => Number(svm.getClock().unixTimestamp);

  beforeEach(async () => {
    svm = new LiteSVM();
    svm.addProgramFromFile(addr(multisig.PROGRAM_ID), fixture("squads_v4.so"));
    const cfg = JSON.parse(readFileSync(fixture("squads_program_config.json"), "utf8"));
    const data = Buffer.from(cfg.data, "base64");
    svm.setAccount({ address: cfg.address, data, executable: false, lamports: BigInt(cfg.lamports), programAddress: cfg.owner, space: BigInt(data.length) } as never);
    chain = liteChain(svm);
    payer = await feePayer("test-secret");
    svm.airdrop(addr(payer.publicKey), 10_000_000_000n as never);
  });

  it("derives the same fee payer from the same secret", async () => {
    expect((await feePayer("test-secret")).publicKey.equals(payer.publicKey)).toBe(true);
    expect((await feePayer("other")).publicKey.equals(payer.publicKey)).toBe(false);
  });

  it("creates a time-locked vault with demo savings", async () => {
    const v = await createVault(chain, payer, owner.publicKey.toBase58(), trusted.publicKey.toBase58());
    const s = await vaultState(chain, v.multisig, now());
    expect(s.lamports).toBe(DEMO_SAVINGS_LAMPORTS);
    expect(s.timeLock).toBe(DEMO_TIME_LOCK);
    expect(s.threshold).toBe(1);
    // Rent for finished withdrawals can come back to the fee payer that paid it.
    const info = await chain.account(new PublicKey(v.multisig));
    expect(multisig.accounts.Multisig.fromAccountInfo(info!)[0].rentCollector?.equals(payer.publicKey)).toBe(true);
    expect(s.members).toEqual([
      { key: owner.publicKey.toBase58(), role: "owner" },
      { key: trusted.publicKey.toBase58(), role: "trusted" },
    ]);
  });

  it("makes a withdrawal wait, then lets it through", async () => {
    const v = await createVault(chain, payer, owner.publicKey.toBase58(), trusted.publicKey.toBase58());
    const w = await prepareWithdrawal(chain, payer, v.multisig, owner.publicKey.toBase58(), scammer.toBase58(), 20_000_000);
    await submit(chain, payer, w.tx, w.signer, phoneSigns(w, owner));
    let s = await vaultState(chain, v.multisig, now());
    expect(s.withdrawals[0]).toMatchObject({ index: 1, status: "waiting", lamports: 20_000_000, to: scammer.toBase58() });
    expect(s.withdrawals[0].readyAt! - s.withdrawals[0].approvedAt!).toBe(DEMO_TIME_LOCK);

    // Squads itself refuses before the wait is over: the app can't skip it.
    // The dry run reports the chain's refusal without anyone signing.
    const dry = await tryExecute(chain, payer, v.multisig, owner.publicKey.toBase58(), 1);
    expect(dry.ready).toBe(false);
    expect(dry.reason).toMatch(/^Solana refused: the wait isn't over yet/);
    const early = await prepareExecute(chain, payer, v.multisig, owner.publicKey.toBase58(), 1);
    await expect(submit(chain, payer, early.tx, early.signer, phoneSigns(early, owner))).rejects.toThrow("the wait isn't over yet");

    advance(DEMO_TIME_LOCK + 1);
    s = await vaultState(chain, v.multisig, now());
    expect(s.withdrawals[0].status).toBe("ready");
    expect((await tryExecute(chain, payer, v.multisig, owner.publicKey.toBase58(), 1)).ready).toBe(true);
    const exec = await prepareExecute(chain, payer, v.multisig, owner.publicKey.toBase58(), 1);
    await submit(chain, payer, exec.tx, exec.signer, phoneSigns(exec, owner));
    s = await vaultState(chain, v.multisig, now());
    expect(s.withdrawals[0].status).toBe("sent");
    expect(await chain.balance(scammer)).toBe(20_000_000);
  });

  it("lets the trusted person cancel a withdrawal from their own phone", async () => {
    const v = await createVault(chain, payer, owner.publicKey.toBase58(), trusted.publicKey.toBase58());
    const w = await prepareWithdrawal(chain, payer, v.multisig, owner.publicKey.toBase58(), scammer.toBase58(), 30_000_000);
    await submit(chain, payer, w.tx, w.signer, phoneSigns(w, owner));
    const c = await prepareCancel(chain, payer, v.multisig, trusted.publicKey.toBase58(), 1);
    await submit(chain, payer, c.tx, c.signer, phoneSigns(c, trusted));
    advance(DEMO_TIME_LOCK + 1);
    const s = await vaultState(chain, v.multisig, now());
    expect(s.withdrawals[0].status).toBe("cancelled");
    const exec = await prepareExecute(chain, payer, v.multisig, owner.publicKey.toBase58(), 1);
    await expect(submit(chain, payer, exec.tx, exec.signer, phoneSigns(exec, owner))).rejects.toThrow(VaultError);
    expect(await chain.balance(scammer)).toBe(0);
    expect(s.lamports).toBe(DEMO_SAVINGS_LAMPORTS);
  });

  it("reports a settings change made outside reved, and lets the trusted person cancel it", async () => {
    const v = await createVault(chain, payer, owner.publicKey.toBase58(), trusted.publicKey.toBase58());
    const multisigPda = new PublicKey(v.multisig);
    // The owner's wallet, used directly with Squads, tries to drop the trusted person and the wait.
    const ix = (n: bigint) => [
      multisig.instructions.configTransactionCreate({
        multisigPda, transactionIndex: n, creator: owner.publicKey, rentPayer: payer.publicKey,
        actions: [{ __kind: "RemoveMember", oldMember: trusted.publicKey }, { __kind: "SetTimeLock", newTimeLock: 0 }],
      }),
      multisig.instructions.proposalCreate({ multisigPda, transactionIndex: n, creator: owner.publicKey, rentPayer: payer.publicKey }),
      multisig.instructions.proposalApprove({ multisigPda, transactionIndex: n, member: owner.publicKey }),
    ];
    const msg = new TransactionMessage({ payerKey: payer.publicKey, recentBlockhash: await chain.blockhash(), instructions: ix(1n) }).compileToV0Message();
    const tx = new VersionedTransaction(msg);
    tx.sign([payer, owner]);
    await chain.send(tx);

    let s = await vaultState(chain, v.multisig, now());
    expect(s.withdrawals[0]).toMatchObject({
      index: 1, kind: "settings", status: "waiting", lamports: null,
      change: `remove the member ${trusted.publicKey.toBase58().slice(0, 4)}…, shorten the wait to no wait`,
    });
    const c = await prepareCancel(chain, payer, v.multisig, trusted.publicKey.toBase58(), 1);
    await submit(chain, payer, c.tx, c.signer, phoneSigns(c, trusted));
    s = await vaultState(chain, v.multisig, now());
    expect(s.withdrawals[0]).toMatchObject({ kind: "settings", status: "cancelled" });
  });

  it("refuses people who aren't members, and transactions it didn't build", async () => {
    const v = await createVault(chain, payer, owner.publicKey.toBase58(), trusted.publicKey.toBase58());
    await expect(prepareWithdrawal(chain, payer, v.multisig, trusted.publicKey.toBase58(), scammer.toBase58(), 1000)).rejects.toThrow("Only the vault's owner");
    await expect(prepareCancel(chain, payer, v.multisig, stranger.publicKey.toBase58(), 1)).rejects.toThrow("owner or trusted person");
    await expect(prepareWithdrawal(chain, payer, v.multisig, owner.publicKey.toBase58(), scammer.toBase58(), 10 ** 12)).rejects.toThrow("The vault holds");
    const w = await prepareWithdrawal(chain, payer, v.multisig, owner.publicKey.toBase58(), scammer.toBase58(), 1000);
    await expect(submit(chain, payer, w.tx, stranger.publicKey.toBase58(), phoneSigns(w, stranger))).rejects.toThrow("doesn't need to sign");
    await expect(createVault(chain, payer, owner.publicKey.toBase58(), owner.publicKey.toBase58())).rejects.toThrow("their own key");
  });
});

describe("vault signed by the user's wallet (Mobile Wallet Adapter)", () => {
  let svm: LiteSVM;
  let chain: Chain;
  let payer: Keypair;
  const wallet = Keypair.generate();
  const trusted = Keypair.generate();

  beforeEach(async () => {
    svm = new LiteSVM();
    svm.addProgramFromFile(addr(multisig.PROGRAM_ID), fixture("squads_v4.so"));
    const cfg = JSON.parse(readFileSync(fixture("squads_program_config.json"), "utf8"));
    const data = Buffer.from(cfg.data, "base64");
    svm.setAccount({ address: cfg.address, data, executable: false, lamports: BigInt(cfg.lamports), programAddress: cfg.owner, space: BigInt(data.length) } as never);
    chain = liteChain(svm);
    payer = await feePayer("wallet-test");
    svm.airdrop(addr(payer.publicKey), 10_000_000_000n as never);
    svm.airdrop(addr(wallet.publicKey), 2_000_000_000n as never);
  });

  /** What signTransactions does: the wallet adds its signature and hands the whole transaction back. */
  const walletSigns = (txB64: string) => {
    const tx = VersionedTransaction.deserialize(Buffer.from(txB64, "base64"));
    tx.sign([wallet]);
    return Buffer.from(tx.serialize()).toString("base64");
  };

  it("takes a withdrawal the wallet signed, and refuses one it changed or didn't sign", async () => {
    const v = await createVault(chain, payer, wallet.publicKey.toBase58(), trusted.publicKey.toBase58());
    const w = await prepareWithdrawal(chain, payer, v.multisig, wallet.publicKey.toBase58(), Keypair.generate().publicKey.toBase58(), 10_000_000);
    await expect(submitSigned(chain, payer, w.tx)).rejects.toThrow("didn't sign");
    const changed = VersionedTransaction.deserialize(Buffer.from(w.tx, "base64"));
    changed.message.recentBlockhash = Keypair.generate().publicKey.toBase58();
    changed.sign([wallet]);
    await expect(submitSigned(chain, payer, Buffer.from(changed.serialize()).toString("base64"))).rejects.toThrow("changed the transaction");
    await submitSigned(chain, payer, walletSigns(w.tx));
    const s = await vaultState(chain, v.multisig, Number(svm.getClock().unixTimestamp));
    expect(s.withdrawals[0].status).toBe("waiting");
  });

  it("still sends it when the wallet adds a priority fee, but nothing else", async () => {
    const v = await createVault(chain, payer, wallet.publicKey.toBase58(), trusted.publicKey.toBase58());
    const w = await prepareWithdrawal(chain, payer, v.multisig, wallet.publicKey.toBase58(), Keypair.generate().publicKey.toBase58(), 10_000_000);
    // What a wallet that sets priority fees does: rebuild the message with compute budget instructions in front.
    const walletAdds = (extra: TransactionInstruction[]) => {
      const original = VersionedTransaction.deserialize(Buffer.from(w.tx, "base64"));
      const m = TransactionMessage.decompile(original.message);
      const tx = new VersionedTransaction(new TransactionMessage({ ...m, instructions: [...extra, ...m.instructions] }).compileToV0Message());
      tx.sign([wallet]);
      return Buffer.from(tx.serialize()).toString("base64");
    };
    const fee = [ComputeBudgetProgram.setComputeUnitLimit({ units: 300_000 }), ComputeBudgetProgram.setComputeUnitPrice({ microLamports: 5_000 })];
    await expect(submitSigned(chain, payer, walletAdds(fee))).rejects.toThrow("changed the transaction");
    await expect(submitSigned(chain, payer, walletAdds([ComputeBudgetProgram.setComputeUnitPrice({ microLamports: 10_000_000 })]), w.seal)).rejects.toThrow("changed the transaction");
    // The fee counts as price times limit: a modest price with no limit (1.4M units) is still too much.
    await expect(submitSigned(chain, payer, walletAdds([ComputeBudgetProgram.setComputeUnitPrice({ microLamports: 1_000_000 })]), w.seal)).rejects.toThrow("changed the transaction");
    const drain = SystemProgram.transfer({ fromPubkey: payer.publicKey, toPubkey: wallet.publicKey, lamports: 1_000_000 });
    // A Lighthouse instruction may check accounts, but not take reved's fee payer as one.
    const lighthouse = (keys: PublicKey[]) => new TransactionInstruction({ programId: new PublicKey("L2TExMFKdjpN9kozasaurPirfHy9P8sbXoAN1qA3S95"), keys: keys.map((pubkey) => ({ pubkey, isSigner: false, isWritable: true })), data: Buffer.from([0]) });
    await expect(submitSigned(chain, payer, walletAdds([lighthouse([payer.publicKey])]), w.seal)).rejects.toThrow("changed the transaction");
    await expect(submitSigned(chain, payer, walletAdds([drain]), w.seal)).rejects.toThrow("changed the transaction");
    await submitSigned(chain, payer, walletAdds(fee), w.seal);
    const s = await vaultState(chain, v.multisig, Number(svm.getClock().unixTimestamp));
    expect(s.withdrawals[0].status).toBe("waiting");
  });

  it("lets the wallet add SOL to its vault", async () => {
    const v = await createVault(chain, payer, wallet.publicKey.toBase58(), trusted.publicKey.toBase58());
    const before = Number(svm.getBalance(addr(wallet.publicKey)));
    const d = await prepareDeposit(chain, payer, v.multisig, wallet.publicKey.toBase58(), 250_000_000);
    expect(d.signer).toBe(wallet.publicKey.toBase58());
    // The wallet only signs; reved sends it and pays the fee. A wallet that adds a priority fee is fine.
    const original = VersionedTransaction.deserialize(Buffer.from(d.tx, "base64"));
    const m = TransactionMessage.decompile(original.message);
    const withFee = new VersionedTransaction(new TransactionMessage({ ...m, instructions: [ComputeBudgetProgram.setComputeUnitPrice({ microLamports: 5_000 }), ...m.instructions] }).compileToV0Message());
    withFee.sign([wallet]);
    await submitSigned(chain, payer, Buffer.from(withFee.serialize()).toString("base64"), d.seal);
    expect((await vaultState(chain, v.multisig)).lamports).toBe(DEMO_SAVINGS_LAMPORTS + 250_000_000);
    expect(Number(svm.getBalance(addr(wallet.publicKey)))).toBe(before - 250_000_000);
    await expect(prepareDeposit(chain, payer, v.multisig, wallet.publicKey.toBase58(), 9_000_000_000)).rejects.toThrow("faucet.solana.com");
    // A deposit of a few lamports would cost reved more in fees than it moves.
    await expect(prepareDeposit(chain, payer, v.multisig, wallet.publicKey.toBase58(), 1)).rejects.toThrow("at least 0.001 SOL");
  });
});

describe("vault API", () => {
  it("gives test SOL once per wallet, within a daily allowance, and always to a Seeker Genesis holder", async () => {
    const svm = new LiteSVM();
    svm.addProgramFromFile(addr(multisig.PROGRAM_ID), fixture("squads_v4.so"));
    const cfg = JSON.parse(readFileSync(fixture("squads_program_config.json"), "utf8"));
    const data = Buffer.from(cfg.data, "base64");
    svm.setAccount({ address: cfg.address, data, executable: false, lamports: BigInt(cfg.lamports), programAddress: cfg.owner, space: BigInt(data.length) } as never);
    const payer = await feePayer("test-secret");
    svm.airdrop(addr(payer.publicKey), 10_000_000_000n as never);
    const clockMs = () => Number(svm.getClock().unixTimestamp) * 1000;
    const holder = Keypair.generate().publicKey.toBase58();
    const secondHolder = Keypair.generate().publicKey.toBase58();
    const skrHolder = Keypair.generate().publicKey.toBase58();
    const pocketSkr = Keypair.generate().publicKey.toBase58();
    const sgt = "FmGvLp8Z611FkUcYHos4bC6Ze8THaqbzBkL18pRMbvbG";
    const f = mockFetch([]);
    const app = createApp({
      cg: new CoinGecko({ allowPublicFallback: true, fetch: f }),
      fetch: f,
      rpcMainnet: "x",
      rpcDevnet: "x",
      sessionSecret: "test-secret",
      siwsDomains: [],
      now: clockMs,
      vaultChain: liteChain(svm),
      genesisOf: async (o) => (o === holder || o === secondHolder ? { mint: sgt } : null),
      skrOf: async (o) => (o === skrHolder ? 2_500 : o === pocketSkr ? 5 : 0),
    });
    let ips = 0;
    const post = async (wallet: string, ip = `10.0.0.${++ips}`) => {
      const { token } = await issueSession(wallet, "test-secret", clockMs());
      return app.request("/v1/vault", {
        method: "POST",
        headers: { "content-type": "application/json", authorization: `Bearer ${token}`, "x-forwarded-for": ip },
        body: JSON.stringify({ owner: wallet, trusted: Keypair.generate().publicKey.toBase58() }),
      });
    };
    const make = async (wallet: string, ip?: string) => {
      const r = await post(wallet, ip);
      expect(r.status).toBe(200);
      const v = await r.json();
      return { grant: v.grant, lamports: (await vaultState(liteChain(svm), v.multisig)).lamports };
    };

    // One network gets three test SOL grants a day and six vaults, so a loop of new wallets can't drain it.
    const random = () => Keypair.generate().publicKey.toBase58();
    for (let i = 0; i < 3; i++) expect(await make(random(), "192.0.2.1")).toEqual({ grant: "allowance", lamports: DEMO_SAVINGS_LAMPORTS });
    for (let i = 0; i < 3; i++) expect(await make(random(), "192.0.2.1")).toEqual({ grant: "none_left", lamports: 0 });
    expect((await post(random(), "192.0.2.1")).status).toBe(429);
    for (let i = 0; i < 22; i++) expect(await make(random())).toEqual({ grant: "allowance", lamports: DEMO_SAVINGS_LAMPORTS });
    // Today's allowance is gone: the vault is made empty, for the user to fill from their wallet.
    const late = Keypair.generate().publicKey.toBase58();
    expect(await make(late)).toEqual({ grant: "none_left", lamports: 0 });
    // A Genesis Token holder still gets it, once per token.
    expect(await make(holder)).toEqual({ grant: "genesis", lamports: DEMO_SAVINGS_LAMPORTS });
    expect((await make(secondHolder)).grant).toBe("none_left");
    // So does a wallet holding SKR, once, and on a network that has used up its vaults.
    expect(await make(skrHolder, "192.0.2.1")).toEqual({ grant: "skr", lamports: DEMO_SAVINGS_LAMPORTS });
    // A few SKR passed to a fresh wallet doesn't count.
    expect((await post(pocketSkr, "192.0.2.1")).status).toBe(429);
    // And once per wallet: ten minutes later, the same wallet's second vault starts empty.
    svm.warpToSlot(svm.getClock().slot + 2_000n);
    const c = svm.getClock();
    c.unixTimestamp += 700n;
    svm.setClock(c);
    expect(await make(holder)).toEqual({ grant: "used", lamports: 0 });
    // A wallet that came after the allowance ran out still gets its test SOL the next day.
    const d = svm.getClock();
    d.unixTimestamp += 86_400n;
    svm.setClock(d);
    expect(await make(late)).toEqual({ grant: "allowance", lamports: DEMO_SAVINGS_LAMPORTS });

    // The wait is chosen when the vault is made: 24 hours for savings, the 2-minute demo otherwise.
    const chooser = random();
    const { token } = await issueSession(chooser, "test-secret", clockMs());
    const made = async (timeLock: unknown) => {
      const r = await app.request("/v1/vault", {
        method: "POST",
        headers: { "content-type": "application/json", authorization: `Bearer ${token}`, "x-forwarded-for": `10.1.0.${++ips}` },
        body: JSON.stringify({ owner: chooser, trusted: random(), timeLock }),
      });
      return (await vaultState(liteChain(svm), (await r.json()).multisig, 0)).timeLock;
    };
    expect(await made(86_400)).toBe(86_400);
    svm.warpToSlot(svm.getClock().slot + 2_000n);
    const later = svm.getClock();
    later.unixTimestamp += 700n;
    svm.setClock(later);
    expect(await made(5)).toBe(120);
  });

  it("runs a withdrawal and a cancel over HTTP, with the value from CoinGecko", async () => {
    const svm = new LiteSVM();
    svm.addProgramFromFile(addr(multisig.PROGRAM_ID), fixture("squads_v4.so"));
    const cfg = JSON.parse(readFileSync(fixture("squads_program_config.json"), "utf8"));
    const data = Buffer.from(cfg.data, "base64");
    svm.setAccount({ address: cfg.address, data, executable: false, lamports: BigInt(cfg.lamports), programAddress: cfg.owner, space: BigInt(data.length) } as never);
    const payer = await feePayer("test-secret");
    svm.airdrop(addr(payer.publicKey), 10_000_000_000n as never);
    const f = mockFetch([[/simple\/price/, () => ({ solana: { ngn: 100_000 } })]]);
    const clockMs = () => Number(svm.getClock().unixTimestamp) * 1000;
    const app = createApp({
      cg: new CoinGecko({ allowPublicFallback: true, fetch: f }),
      fetch: f,
      rpcMainnet: "x",
      rpcDevnet: "x",
      sessionSecret: "test-secret",
      siwsDomains: [],
      now: clockMs,
      vaultChain: liteChain(svm),
    });
    const owner = Keypair.generate();
    const trusted = Keypair.generate();
    const post = (path: string, body: unknown, headers: Record<string, string> = {}) =>
      app.request(path, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: JSON.stringify(body) });

    const anon = await post("/v1/vault", { owner: owner.publicKey.toBase58(), trusted: trusted.publicKey.toBase58() });
    expect(anon.status).toBe(401);

    const signedIn = Keypair.generate().publicKey.toBase58();
    const { token } = await issueSession(signedIn, "test-secret", clockMs());
    const auth = { authorization: `Bearer ${token}` };
    // A reved key on the phone owns this vault, so it has to agree; someone else's key can't be named owner.
    const ownerKey = owner.publicKey.toBase58();
    const stranger = await post("/v1/vault", { owner: ownerKey, trusted: trusted.publicKey.toBase58() }, auth);
    expect(stranger.status).toBe(403);
    const forged = Buffer.from(ed25519.sign(new TextEncoder().encode(ownerMessage(ownerKey, signedIn)), trusted.secretKey.slice(0, 32))).toString("base64");
    expect((await post("/v1/vault", { owner: ownerKey, trusted: trusted.publicKey.toBase58(), ownerProof: forged }, auth)).status).toBe(403);
    const ownerProof = Buffer.from(ed25519.sign(new TextEncoder().encode(ownerMessage(ownerKey, signedIn)), owner.secretKey.slice(0, 32))).toString("base64");
    const created = await post("/v1/vault", { owner: ownerKey, trusted: trusted.publicKey.toBase58(), ownerProof }, auth);
    expect(created.status).toBe(200);
    const v = await created.json();
    expect((await post("/v1/vault", { owner: ownerKey, trusted: trusted.publicKey.toBase58(), ownerProof }, auth)).status).toBe(429);

    const wBody = { member: owner.publicKey.toBase58(), to: trusted.publicKey.toBase58(), lamports: 10_000_000 };
    expect((await post(`/v1/vault/${v.multisig}/withdraw`, wBody)).status).toBe(401);
    const w = await (await post(`/v1/vault/${v.multisig}/withdraw`, wBody, auth)).json();
    expect((await post("/v1/vault/submit", { tx: w.tx, signer: w.signer, signature: phoneSigns(w, owner) })).status).toBe(200);
    // The trusted person's phone finds the waiting withdrawal on its own, from its reved key.
    const guardUrl = (kp: Keypair, by = kp) => {
      const minute = Math.floor(clockMs() / 60_000);
      const sig = Buffer.from(ed25519.sign(new TextEncoder().encode(guardingMessage(kp.publicKey.toBase58(), minute)), by.secretKey.slice(0, 32))).toString("base64");
      return `/v1/guarding?member=${kp.publicKey.toBase58()}&at=${minute}&sig=${encodeURIComponent(sig)}`;
    };
    expect((await app.request(`/v1/guarding?member=${trusted.publicKey.toBase58()}`)).status).toBe(401);
    expect((await app.request(guardUrl(trusted, owner))).status).toBe(401);
    const guarding = await (await app.request(guardUrl(trusted))).json();
    expect(guarding.vaults.map((x: { multisig: string }) => x.multisig)).toEqual([v.multisig]);
    expect(guarding.vaults[0].waiting.map((x: { index: number }) => x.index)).toEqual([w.index]);
    expect((await (await app.request(guardUrl(owner))).json()).vaults).toEqual([]);
    expect((await app.request("/v1/guarding?member=nope")).status).toBe(400);
    expect((await app.request(`/v1/owned?owner=${ownerKey}`)).status).toBe(401);
    const ownerAuth = { authorization: `Bearer ${(await issueSession(ownerKey, "test-secret", clockMs())).token}` };
    expect((await (await app.request(`/v1/owned?owner=${ownerKey}`, { headers: ownerAuth })).json()).vaults).toEqual([v.multisig]);
    expect((await app.request(`/v1/owned?owner=${trusted.publicKey.toBase58()}`, { headers: auth })).status).toBe(403);
    const c = await (await post(`/v1/vault/${v.multisig}/cancel`, { member: trusted.publicKey.toBase58(), index: w.index })).json();
    expect((await post("/v1/vault/submit", { tx: c.tx, signer: c.signer, signature: phoneSigns(c, trusted) })).status).toBe(200);

    const state = await (await app.request(`/v1/vault/${v.multisig}?currency=ngn`)).json();
    expect(state.withdrawals[0].status).toBe("cancelled");
    expect(state.value).toEqual({ amount: 5_000, currency: "ngn", solPrice: 100_000 });
    expect(state.attribution.text).toBe("Data provided by CoinGecko");
    expect((await app.request("/v1/vault/not-an-address")).status).toBe(400);

    // Sending is what spends the fee payer's SOL, so each network gets 40 sends an hour.
    let limited: Response | null = null;
    for (let i = 0; i < 40 && !limited; i++) {
      const r = await post("/v1/vault/submit", {}, { "cf-connecting-ip": "203.0.113.9" });
      if (r.status === 429) limited = r;
    }
    expect(limited).toBeNull();
    const over = await post("/v1/vault/submit", {}, { "cf-connecting-ip": "203.0.113.9" });
    expect(over.status).toBe(429);
    expect((await over.json()).error).toContain("vault steps from this network");
  });
});

describe("explain", () => {
  it("names the Squads error by its exact code and keeps the rest traceable", () => {
    expect(explain("Program log: AnchorError ... custom program error: 0x1785")).toMatch(/^Solana refused: the wait isn't over yet/);
    expect(explain('Transaction failed: {"InstructionError":[0,{"Custom":6008}]}')).toBe("That withdrawal was already sent or cancelled.");
    // Another Squads error in the old 0x177_ range no longer reads as "already sent".
    expect(explain("custom program error: 0x1779")).toMatch(/^Solana devnet refused the transaction \(custom program error: 0x1779\)/);
    expect(explain("Blockhash not found")).toBe("That took too long. Try again.");
  });
});
