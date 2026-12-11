# Publishing reved on the Solana dApp Store

The listing (name, text, pictures) is made once in the Solana Mobile Publisher Portal. Each release's APK is then uploaded with the `dapp-store` command line tool (`@solana-mobile/dapp-store-cli`, version 1.0.1 when this was written), which signs it with your publisher keypair.

## 1. The listing

Paste these into the portal.

**App name:** reved

**Package:** `app.reved`

**Short description:**
Real-time scam protection for Solana Seeker. A pause before your wallet opens under pressure.

**Long description:**
Real-time scam protection for Solana Seeker. Crypto scams run on speed: someone rushes you on a call or in a chat until you send. reved puts a pause in the way.

Pressure guard. Open your wallet during a phone call, or within an hour of a pushy message in WhatsApp, Telegram, Signal, X, Discord, SMS or email, and reved puts a pause over it. The pause quotes the message, shows CoinGecko's verdict on any coin or link it named, shows what your wallet holds in your currency, and offers three ways out: call your trusted person, check what they sent you, or lock your wallets for 10 minutes.

Reality Check. Links in your chats and email are compared with the exchanges CoinGecko tracks (about 900) and the main Solana wallets and apps, so look-alikes such as binance-support.net or phantom-app.org are flagged. A token pushed in a chat is checked with CoinGecko's onchain data: pool age, liquidity, the largest holders, and whether its creator can mint or freeze it. New screenshots and pictures saved from chats are read on your phone as they land, and each price is compared with what the coin traded at on that date. You don't paste or share anything.

Cool-off Vault. Move the SOL you are saving into a Squads v4 vault that your own wallet owns. Every withdrawal waits before it can go out, and your trusted person can cancel it from their phone. The wait is enforced on Solana, so no app can shorten it.

Breach alerts and your week. After a hack or leak, reved says what happened, what to do and which fake messages to expect. Once a week it shows what it checked and caught.

Made for Seeker. reved checks your Seeker Genesis Token on-chain, prices your SKR with CoinGecko, and marks any token in your wallet that pretends to be SKR. A Genesis Token, or 1,000 SKR or more in your wallet, also gets you a Cool-off Vault with test SOL in it, even on a busy day.

Message text, email text and screenshots stay on your phone. There are no accounts, ads or analytics.

**What's new (1.0):**
First release.

**Website:** https://reved-api.eddyudotong.workers.dev

**Privacy policy:** https://reved-api.eddyudotong.workers.dev/privacy

**Category:** Security (or Tools, if Security isn't offered)

**Testing instructions for reviewers:**
Sign in with any Solana wallet. On the Guard tab, name a trusted person and allow each permission (on Android 13 and later, notification access may first need "Allow restricted settings" from the app info screen; the Guard tab shows how). To see the pause, tap "Simulate a call for 2 minutes" on the Guard tab and open Phantom or Solflare. To check a fake site, go to Check and enter phantom-app.org. To check a profit screenshot, go to Check and tap "Sample" under "Someone showed you their profits?". The vault runs on Solana devnet: in Phantom turn on Testnet mode, then use "Make my vault" on the Vault tab. If your wallet can't use devnet, tap "Use a reved key on this phone instead". When you make the vault, choose the wait: 2 minutes to try it, or 24 hours for savings you mean to keep. Each withdrawal waits that long, and your trusted person can cancel it, or any change to the vault's settings, until then.

## 2. Pictures

All in [media](media):

| File | Use |
|---|---|
| `icon-512.png` | App icon, 512 × 512 |
| `banner-1200x600.png` | Banner, 1200 × 600 |
| `feature-1200x1200.png` | Feature graphic, 1200 × 1200 |
| `screenshot-1-warning.png` … `screenshot-8-coin-on-pause.png` | Screenshots, 1080 × 2402, in this order, each with a short caption |

The screenshots come from `docs/screens`, which the app's screenshot tests regenerate; `python3 dapp-store/make_screenshots.py` adds the captions and frames. The portal checks sizes when you upload: if it asks for different ones, resize from those originals.

## 3. Each release

1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`.
2. Build the signed APK: `./gradlew :app:assembleRelease`. The release key must be one used only for the dApp Store, not a Google Play key. reved's release key is kept outside this repository.
3. Upload it:

```
npx @solana-mobile/dapp-store-cli --apk-file app/build/outputs/apk/release/app-release.apk --whats-new "First release." --keypair <path to your publisher keypair>
```

The tool reads the portal API key from the `DAPP_STORE_API_KEY` environment variable (or from stdin with `--api-key-stdin`) and pays a small fee in SOL from the keypair. If it stops partway, `dapp-store resume` continues the same release. This version of the tool has no `config.yaml`: the listing, its text and its pictures live in the portal, and the command above only sends the APK (its flags are in the tool's `src/CliSetup.ts`).
