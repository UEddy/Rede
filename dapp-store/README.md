# Publishing Rede on the Solana dApp Store

The listing (name, text, pictures) is made once in the Solana Mobile Publisher Portal. Each release's APK is then uploaded with the `dapp-store` command line tool (`@solana-mobile/dapp-store-cli`, version 1.0.1 when this was written), which signs it with your publisher keypair.

## 1. The listing

Paste these into the portal.

**App name:** Rede

**Package:** `app.reved`

**Short description:**
Real-time scam protection for Solana Seeker. A pause before your wallet opens under pressure.

**Long description:**
Real-time scam protection for Solana Seeker. Crypto scams run on speed: someone rushes you on a call or in a chat until you send. Rede puts a pause in the way.

Pressure guard. Open your wallet within an hour of a pushy message in WhatsApp, Telegram, Signal, X, Discord, SMS or email, or within 30 minutes of using a remote-control app, and Rede puts a pause over it. A phone call gets a lighter check, and the full pause once it passes 15 minutes. The pause quotes the message, shows CoinGecko's verdict on any coin or link it named, shows what your wallet holds in your currency, and offers three ways out: call your trusted person, check what they sent you, or lock your wallets for 10 minutes.

Reality Check. Links in your chats and email are compared with the exchanges CoinGecko tracks (about 900) and the main Solana wallets and apps, so look-alikes such as binance-support.net or phantom-app.org are flagged. A token pushed in a chat is checked with CoinGecko's onchain data: pool age, liquidity, the largest holders, and whether its creator can mint or freeze it. A wallet address someone wants paid is checked with Solana and CoinGecko's wallet data: a new wallet that many strangers have paid looks like a scam's collection wallet. New screenshots, pictures saved from chats and downloaded pictures are read on your phone as they land, and each price is compared with what the coin traded at on that date. You don't paste or share anything.

Cool-off Vault. Move the SOL you are saving into a Squads v4 vault that your own wallet owns. Every withdrawal waits before it can go out, and your trusted person can cancel it from their phone. The wait is enforced on Solana, so no app can shorten it.

Breach alerts and your week. After a hack or leak, Rede says what happened, what to do and which fake messages to expect. New incidents are picked up from CoinGecko's news within the hour, and a big one on Solana, or one in an app on your phone, arrives as a notification. Once a week it shows what it checked and caught.

Made for Seeker. Rede checks your Seeker Genesis Token on-chain, prices your SKR with CoinGecko, and marks any token in your wallet that pretends to be SKR. A Genesis Token or 1,000 SKR lets you report a scam site or wallet, and other people's checks then show the reports, Genesis Token holders and SKR wallets counted apart. A Genesis Token also gets you a Cool-off Vault with test SOL in it, even on a busy day, and 1,000 SKR or more in your wallet moves you ahead of the shared daily limit.

Message text, email text and screenshots stay on your phone. There are no accounts, ads or analytics.

**What's new (1.0):**
First release.

**Website:** https://tryrede.vercel.app

**Privacy policy:** https://tryrede.vercel.app/privacy

**Category:** Security (or Tools, if Security isn't offered)

**Testing instructions for reviewers:**
Sign in with any Solana wallet. On the guard screen (tap the Pressure guard card on Home), name a trusted person and allow each permission (on Android 13 and later, notification access may first need "Allow restricted settings" from the app info screen; the guard screen shows how). To see the pause, tap "Try a sample scam message" on the guard screen and open Phantom or Solflare. "Simulate a call for 2 minutes" (or "Switch the guard on and simulate a call", if the guard is off) shows the lighter check a call on its own gets. To check a fake site, go to Check and enter phantom-app.org. To check a profit screenshot, go to Check, tap "Profits screenshot", then "Sample" under "Shown someone’s profits?". The vault runs on Solana devnet: in Phantom turn on Testnet mode, then use "Make my vault" on the Vault tab. If your wallet can't use devnet, tap "Use a Rede key on this phone instead". When you make the vault, choose the wait: 2 minutes to try it, or 24 hours for savings you mean to keep. Each withdrawal waits that long, and your trusted person can cancel it, or any change to the vault's settings, until then.


**Sensitive permissions, and why Rede needs each one** (for the review form):

- **Usage access (PACKAGE_USAGE_STATS):** tells Rede which app is in front, so it can step in at the moment a wallet app opens. It reads app names only, never the screen, and only to match them against a list of wallet apps.
- **Display over other apps (SYSTEM_ALERT_WINDOW):** shows the pause on top of the wallet that just opened. Without it, the warning would land after the payment.
- **Notification access (notification listener):** reads new notifications from chat and email apps, on the phone, to spot pressure ("pay within 30 minutes", "support needs your recovery phrase") and to check links, tokens and quoted profits. Only a site's name, a token or wallet address, or a coin with its quoted price leaves the phone. Message text never does.
- **Phone state (READ_PHONE_STATE, optional):** notices a call on hold, since scammers keep people on the line while they pay. Rede never reads numbers or call logs.
- **Photos (READ_MEDIA_IMAGES, optional):** reads new screenshots, and pictures saved from chats or downloaded, on the phone to check quoted profits against CoinGecko's price history. Camera photos are skipped, and pictures never leave the phone.
- **Foreground service (special use):** keeps the guard running, with a visible notification while it's on, so the pause can appear the moment a wallet opens.

## 2. Pictures

All in [media](media):

| File | Use |
|---|---|
| `icon-512.png` | App icon, 512 × 512 |
| `banner-1200x600.png` | Banner, 1200 × 600 |
| `feature-1200x1200.png` | Feature graphic, 1200 × 1200 |
| `screenshot-1-warning.png` … `screenshot-8-home.png` | Screenshots, 1080 × 2402, in this order, each with a short caption |

The screenshots come from `docs/screens`, which the app's screenshot tests regenerate; `python3 dapp-store/make_screenshots.py` adds the captions and frames. The portal checks sizes when you upload: if it asks for different ones, resize from those originals.

## 3. Each release

1. Raise `versionCode` (and `versionName`) in `app/build.gradle.kts`.
2. Build the signed APK: `./gradlew :app:assembleRelease`. The release key must be one used only for the dApp Store, not a Google Play key. Rede's release key is kept outside this repository.
3. Upload it:

```
npx @solana-mobile/dapp-store-cli --apk-file app/build/outputs/apk/release/app-release.apk --whats-new "First release." --keypair <path to your publisher keypair>
```

The tool reads the portal API key from the `DAPP_STORE_API_KEY` environment variable (or from stdin with `--api-key-stdin`) and pays a small fee in SOL from the keypair. If it stops partway, `dapp-store resume` continues the same release. This version of the tool has no `config.yaml`: the listing, its text and its pictures live in the portal, and the command above only sends the APK (its flags are in the tool's `src/CliSetup.ts`).
