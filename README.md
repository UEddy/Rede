# Rede

**Real-time scam protection for Solana Seeker.**

Rede is crypto scam protection for Solana Seeker. It notices when someone is pressuring you on a call, in your chats or in your email. It steps in before your wallet opens, and checks what the scammer showed you against CoinGecko. Your savings sit behind an on-chain wait that nobody can skip.

Built for the Long Tail hackathon, Seeker Mobile Apps with CoinGecko Data track.

- **Website:** https://reved-api.eddyudotong.workers.dev
- **Download the APK:** https://reved-api.eddyudotong.workers.dev/reved.apk (signed release, 17 MB, arm64, Android 8 or later). In some countries Google Play Protect blocks apps installed from a browser if they can read notifications. If it says "App blocked to protect your device", turn off Play Store → profile → Play Protect → ⚙ → "Scan apps with Play Protect" while you install, then turn it back on, or install with `adb install reved.apk`. Installs through the Solana dApp Store aren't affected.
- **Privacy note:** [PRIVACY.md](PRIVACY.md)
- **Demo script:** [docs/DEMO.md](docs/DEMO.md)

## Judges: try it in 60 seconds

No second phone, no real call and no SOL needed.

1. **Install and sign in (15 s).** Open the APK link above on the phone, then tap **Sign in with your wallet**. Your wallet signs one message on mainnet; nothing is sent and no SOL is spent.
2. **Check a scam site (10 s).** Tap the **Check** tab, paste `binance-support.net` and tap **Check it**. Rede names the exchange it imitates, using CoinGecko's list of exchanges.
3. **See the pause (35 s).** On **Home**, tap the **Pressure guard** card and allow steps 1 and 2 (usage access and display over other apps). If Android greys them out, the screen shows how to turn on "Allow restricted settings". Then tap **Try a sample scam message**, or **Simulate a call for 2 minutes**, and open your wallet. Rede covers it with the pause and quotes the message.

**Two more minutes for the vault:** turn on Testnet mode in Phantom, tap the **Vault** tab, pick **2 min, to try it** and tap **Make my vault**. Rede pays the fees and adds 0.05 test SOL while the day's allowance lasts. Start a withdrawal and tap **Send early**: Solana refuses it until the wait is over. Your wallet asks twice, once for sign-in on mainnet and once for the vault on devnet. Pick the same account both times.

<p>
<img src="docs/screens/07_warning.png" width="200" alt="Warning over a wallet during a call">
<img src="docs/screens/04_check_screenshot.png" width="200" alt="Profit screenshot check">
<img src="docs/screens/11_vault_waiting.png" width="200" alt="Vault withdrawal waiting">
<img src="docs/screens/14_breach_alerts.png" width="200" alt="Breach alerts">
</p>

## The problem

Almost every crypto scam has the same shape. Someone gets you on a call or in a chat, shows you a convincing site or a screenshot of huge profits, and rushes you: "send now", "pay the fee to withdraw", "support needs your phrase". A calm person would check, so the script never lets you get calm.

Wallets can't see any of that. They only see a valid transaction signed by the right key. Warnings inside a wallet get talked past by the person on the phone.

Rede works at the moments that matter: when the pressure arrives, when your wallet opens, and when money leaves your savings.

## What Rede does

### 1. Pressure guard
- **Calls.** Open your wallet while a call is active and a full-screen pause appears over it (F1). A saved contact gets no pass, since a scammer can be saved under any name. On a short call with no other warning sign, you can continue straight away, and Rede won't ask again during that call. A scam message, a remote-control app, or a call that has run for 15 minutes makes it a full pause, with Continue held back for 10 seconds.
- **The coin or link, checked on the pause.** When a message set off the pause and it names a token or a link, the pause itself shows CoinGecko's verdict on it: the token's age and pool liquidity from the onchain data, or whether the site is a real exchange. The person sees "5 minutes old, 170 USD in its pools" at the moment they are about to buy.
- **Chats and email.** Rede reads notifications from WhatsApp, Telegram, Signal, Messenger, Instagram, X, Discord, SMS, Gmail, Outlook, Samsung Email, Yahoo Mail and Proton Mail, on the phone, as each message arrives. A scam message raises a heads-up notification at once, and opening a wallet in the next hour shows the warning and quotes the message (F2). The rules cover the tactics regulators and researchers document: guaranteed returns, fees to withdraw, fake support asking for your phrase or a code, urgent requests to send, remote-access installs, gift cards and crypto ATMs, fake jobs and task scams, recovery scams, fake arrests and parcels, "hi mum, new number", tech support, giveaways and fake SKR airdrops.
- **Slow scams.** Pig-butchering scammers chat for months before money comes up, and each message looks harmless. Rede remembers which quiet tactics each chat has used (a wrong-number opener, affection, a trading mentor, a platform, a request for money), as labels and times only, under a one-way hash of the chat's name, and warns when they line up into a known playbook. The guard screen's "Try a slow scam" shows it with three messages.
- **Measured, not guessed.** The blind runs are the numbers to judge it by, each the first time the rules met a set: 72%, 50% and 58% of scams caught on three sets of chat scams written by an independent agent (with 6.7%, 6.3% and 2% of ordinary messages flagged), and 39.5% of real one-line phishing texts in Scam Shield's untouched test split (0.41% flagged). The higher figures below come after tuning, on messages the rules were fitted to. The rules were tuned by scam family, then tested on sets written by an independent agent that never saw the code. First run on the first blind set: 43 of 60 scams caught, 4 of 60 ordinary messages flagged. On the second, after the first round of fixes: 40 of 80 caught, 5 of 80 flagged; most misses were friendly openers that only count across a conversation. On the third, after the second round: 58 of 100 caught, 2 of 100 flagged; the misses were families with no rule yet, such as wallet-drainer approvals and changed bank details. On an outside labelled set from Hugging Face (8,400 template-written scams and 5,600 ordinary messages, mostly Indian banking and "digital arrest" scams), the first run caught 57.6% and flagged 0.39%; after adding the missing families, 96.5% and 0.02%. That set's license isn't stated, so it isn't in this repository. A second outside set, Scam Shield (real texts, CC BY 4.0), is the weak spot: 948 scam texts, mostly bank, parcel and phone-company phishing, and 489 ordinary ones. The first run caught 15.8% and flagged 0.41%. The set swaps each link for a placeholder, and these rules look for a link in a phishing text; with the placeholders filled back in, 25.0%. After tuning on its separate validation split, the untouched test split reached 39.5% caught (31.4% with the placeholders left alone), still 0.41% flagged. Many of the misses have their link cut off or read like a bank's own alerts. Rules built around pressure tactics see much less in a one-line bank or parcel text than in a chat, and a trained model would do better there. On 4,827 real ordinary texts (the UCI SMS corpus), 6 are flagged (0.12%). Each set was then added to the tests, which now pass on all of them. Apart from Scam Shield's untouched test split, the numbers after tuning are on messages the rules were fitted to, so read them as coverage, not as a blind score.
- **Remote access.** Rede warns if AnyDesk, TeamViewer, RustDesk or a similar app is installed or was recently open (F3).
- **The warning screen** shows what's in the wallet right now, priced by CoinGecko, and why Rede stepped in. It offers three choices: call your trusted person, check what they sent you, or lock your wallets for 10 minutes (F4).

### 2. Reality Check, automatic
- **Fake sites (F5).** Links that arrive in chats and email are checked automatically: you never paste anything, and the Check tab lists what was checked for you. The domain is compared with the exchanges CoinGecko tracks (about 900, fetched live) (official URL, trust score, year founded) and with a short list of wallets and Solana apps CoinGecko doesn't cover (Phantom, Solflare, Backpack, Jupiter, Raydium, Pump.fun, Magic Eden and others). Look-alikes such as `binance-support.net`, `okx-earn.app`, `phantom-app.org` and `solfIare.com` are flagged. Plain words that sit one letter from a brand, like `jump.com`, are left alone. A link such as `binance.com@evil.io`, which really opens evil.io, is caught too.
- **Pushed tokens (F7).** When a chat message pushes a Solana token ("CA: 4tie…pump", a pump.fun link) or you paste one, Rede reads CoinGecko's onchain data for it: when its first pool opened, how much sits in its pools (in your currency), how much the 10 largest wallets hold, whether its creator can still mint or freeze it, and whether it's flagged as a honeypot. A token minutes old with a few hundred dollars of liquidity gets "Risky" and an alert, and opening a wallet in the next hour shows the pause. If the message quotes its own price for the token ("get $GRO at 0.012 USDT") and CoinGecko's live pool price is under half or over double that, the alert says so, with both prices.
- **Fake profits (F6).** Once you allow photo access, new screenshots and pictures saved from WhatsApp, Telegram, Signal, Messenger and Discord are read on the phone as they land, so you don't share anything. Camera photos are left alone. You can still share a screenshot to Rede, or take a photo of one. Text recognition runs on the phone and pulls out coins, entry prices, dates, gains and leverage. Rede compares them with CoinGecko's hourly prices for the date on the screen. With no date, an entry price is checked against the whole period since the trade opened. A gain is checked over the 30 days up to the screenshot's date, or from the entry date when the screen shows one. Dates older than 85 days use the range endpoint, so a screenshot from 2024 still gets an answer. For example, of the demo screenshot the live API says that SOL never traded at $182.40 in that period, gives the real range, and says how many times the real price the screen shows.

### 3. Cool-off Vault (F8)
The same pause as the guard, for your savings, enforced on-chain. Savings sit in a **Squads v4** vault on Solana, and your own wallet owns it. Rede's server makes the vault with your wallet as owner and pays the fees, and your wallet signs each withdrawal, approval and cancel through Seeker Connect. You add SOL from your wallet in the app. The vault holds SOL only for now; tokens such as USDC and SKR stay in your wallet. You choose the wait when you make the vault, 24 hours for savings or 2 minutes to try it, and Squads holds every withdrawal for that long. While it waits, "Send early" asks Solana to run the send as a dry run, with nobody signing, and shows its refusal: the wallet is never asked to sign a transaction that is bound to fail. Your trusted person can cancel it from their own phone: they install Rede and share their Rede key with you once. From then on their phone checks the vault in the background and alerts them when a withdrawal starts, without you sending anything: within about a minute while Rede's guard is on there, and within about 15 minutes otherwise. The "Tell them" link is there too, for a faster heads-up. The vault has no config authority, so even you can only change its settings (the wait, the members) through a Squads proposal that waits just as long. If your wallet starts one in another app, Rede shows it, and alerts your trusted person to it, the same way as a withdrawal, so they can cancel it. The vault's value is shown in your currency using CoinGecko. Rede pays the network fee for each step. If your wallet adds a priority fee, Rede still sends the transaction; any other change to it is refused.

If your wallet can't connect on devnet, Rede can own the vault with a key kept on the phone instead. The screen says which one owns it.

### 4. Breach alerts and a weekly summary
- After a hack or leak, scammers send fake refunds and "move your funds" messages. Rede keeps a short list of recent incidents, written by hand (SafePal, Binance, Ledger, Coldcard, Trust Wallet). Each one has what happened, what to do, which scam messages to expect, and links to the reporting. Alerts that touch an app on your phone are marked and sent as a notification.
- **Your week** shows what Rede checked and caught in the last 7 days, with a weekly notification when something happened.

## How Rede uses CoinGecko

CoinGecko's data decides when Rede steps in, not only what it says afterwards:

1. **It raises the alert.** A link, token, quoted profit or offer in a new chat message is checked against CoinGecko as it arrives. A fake exchange, a risky token or a price that never happened sends a heads-up notification with CoinGecko's verdict in it: "Careful with that message. Risky: $GRO is 11 minutes old and has $170 in its pools."
2. **It arms the pause.** That same verdict counts as pressure for the next hour, so opening a wallet in that time brings up the pause, with the verdict quoted on it.
3. **It says what's at stake.** The pause shows the wallet's value now, priced by CoinGecko, next to the reason, and how much of it is SKR.
4. **It prices the deal.** A message selling a coin at its own price ("OTC", "presale", "discount", "selling SKR at $0.002") is set against CoinGecko's live price. An offer 30% or more under it is flagged: anyone holding real coins could sell them for more on an exchange, so the deal is bait. A presale for a coin CoinGecko doesn't list is flagged too. Pasting the message in the Check tab gives the same answer.
5. **It tells the trusted person what's leaving.** Their alert gives a waiting withdrawal in their own currency ("0.8 SOL (about $152) is set to leave a vault you guard"), so they can tell a top-up from someone's savings.

Every CoinGecko call goes through the Rede API, so the key never ships in the app. Answers are cached and attributed in the app ("Data provided by CoinGecko").

| Endpoint | Used for |
|---|---|
| `/exchanges` (all pages) | Fake-site check: every exchange's official URL, trust score and year founded |
| `/search` | Profit and offer checks: turning "SOL", "Bitcoin", "BONK" or "SKR" into a CoinGecko coin |
| `/coins/{id}/market_chart` | Profit check: the real price range on the day in the screenshot, and the real gain since then |
| `/coins/{id}/market_chart/range` | Profit check for screenshots dated more than 85 days back |
| `/onchain/networks/solana/tokens/{address}/info` | Token check: holders, top 10 share, mint and freeze authority, honeypot flag, CoinGecko listing |
| `/onchain/networks/solana/tokens/{address}/pools` | Token check: when its pools opened, how much liquidity they hold, and the last day of trading (how many wallets traded, sellers against buyers, the price move), which catches a few wallets faking volume |
| `/simple/price` | What a wallet, a vault or a waiting withdrawal is worth in your currency, and the live price an offer is set against |
| `/simple/supported_vs_currencies` | Checking that your currency is one CoinGecko prices in, else USD |
| `/onchain/wallets/{address}/balances` | What a scammer is after: every token in the wallet, priced |
| `/onchain/simple/networks/solana/token_price/{addresses}` | Fallback pricing for Solana tokens by mint |
| `/simple/token_price/solana` | The value of your SKR |
| `/onchain/networks/solana/tokens/multi/{addresses}` | Names and symbols of the tokens in your wallet, to catch fake SKR |

## How Rede uses Solana and Seeker

- **Seeker Connect (Mobile Wallet Adapter)** to connect, with a Phantom deeplink fallback. Vault steps ask the wallet to sign, and Rede sends; a wallet that only supports sign-and-send gets the same transaction, already signed by Rede's fee payer, to sign and send itself.
- **Sign-In With Solana.** The server checks the signed message and issues a session. There are no accounts and no passwords.
- **Seeker Genesis Token.** Home shows your Seeker Genesis Token and its member number when your wallet holds a real one. Rede checks all three things that make one real: the Token-2022 mint authority, the metadata pointer and the token group (`GT22s89n…`). A copy with the right name but the wrong group fails.
- **Seeker owners go first.** A new vault gets 0.05 devnet SOL once per wallet, while a daily allowance of 25 lasts, up to 3 per network address a day (6 vaults), so a room of judges on one Wi-Fi can each try it. A wallet holding a Seeker Genesis Token always gets it, once per token. A Genesis Token is one per phone, so it stops one person from draining the fee payer with fresh wallets. A wallet holding at least 1,000 SKR on mainnet gets it too, once per wallet, and like a Genesis Token holder it skips the shared daily vault limits, so Seeker owners can try the vault on a busy day. SKR can be passed between wallets, unlike a Genesis Token, so SKR vaults and grants have their own cap of 25 a day.
- **Seeker scam messages.** Messages offering an SKR or Seeker airdrop, or asking you to "verify" your Genesis Token, count as pressure. Real rewards arrive in the Seeker's own wallet, not through a chat link.
- **SKR.** Home shows your SKR and its value from CoinGecko, and the pause says how much of the wallet it opened over is SKR. A chat selling SKR under CoinGecko's live price (the "OTC deal" Seeker owners get offered) is flagged with both prices. Any other token in your wallet that calls itself SKR or "Seeker" is flagged as fake. There is one indexed on GeckoTerminal right now (`ExQRYF7h…pump`). Sites that borrow SKR, Seeker or Solana Mobile in their name, such as skr-claim.io or seeker-claim.xyz, are flagged as imitations of Solana Mobile.
- **Squads v4** (`SQDS4ep65T869zMMBKyuUq6aD6EgTu8psMjkvj52pCf`) for the Cool-off Vault:
  - The vault is created with `multisigCreateV2`: threshold 1, a time lock, and no config authority. The owner gets every permission. The trusted person can only vote, which is enough to cancel.
  - A withdrawal is `vaultTransactionCreate`, `proposalCreate` and `proposalApprove` in one transaction. It can only execute once the time lock has passed. `proposalCancel` stops it.
  - The server builds each transaction and pays the fee. Your wallet signs it through Mobile Wallet Adapter, and the server checks that its own fee signature is intact before sending, so a wallet can't change what it pays for. The server is never a vault member.
  - Adding SOL is a plain transfer from your wallet to the vault. Your wallet signs it, and Rede sends it and pays the fee, like every other vault step.

### Proof: a live run on devnet

`npm run vault:live` in `server/` runs the whole flow against the deployed API. The second withdrawal is signed the way a wallet signs through Seeker Connect (the whole transaction, with a priority fee added), so the wallet path runs on devnet too. This is the run from 11 December 2026:

```
03:55:35 signed in AfqibH
03:55:36 vault created 3JmPXUAxvgUtfi5FQYEF9tXrkLTbyAQ7Bf5m3oTVV7fp
03:55:37 balance 0.05 SOL = 2.89 USD; members owner,trusted
03:55:38 withdrawal 1 status waiting ready in 119 s
03:55:38 early send refused: Solana refused: the wait isn't over yet. Squads won't release it before the countdown ends.
03:55:40 after Ada cancel: cancelled
03:55:41 second withdrawal signed the wallet's way, with a priority fee
03:55:41 second withdrawal waiting 122 s
03:57:45 sent XrMuH2Tf…FbRPy7T5sAqG status sent vault left 0.04 SOL
```

[See the vault on Solana Explorer](https://explorer.solana.com/address/3JmPXUAxvgUtfi5FQYEF9tXrkLTbyAQ7Bf5m3oTVV7fp?cluster=devnet)

## Architecture

```
Android app (Kotlin, Jetpack Compose)
 ├─ guard/    foreground service: call state, wallet in the foreground, remote-access apps,
 │            the warning screen, the protection log behind "Your week"
 ├─ chat/     notification listener for chat and email apps, on-device pressure rules,
 │            automatic link and profit checks
 ├─ check/    Reality Check screens; ML Kit text recognition, bundled, on the phone
 ├─ vault/    Cool-off Vault screens; the vault key, kept with Android Keystore
 ├─ safety/   breach alerts, matched to the apps on the phone
 └─ net/      talks to the Rede API only

Rede API (TypeScript, Hono, on Cloudflare Workers; also runs on Node)
 ├─ /v1/platform        fake-site check against CoinGecko's exchanges
 ├─ /v1/claims          profit check against CoinGecko price history
 ├─ /v1/wallet/value    wallet value, priced by CoinGecko
 ├─ /v1/auth/*          Sign-In With Solana
 ├─ /v1/vault/*         Squads v4 vault: create, withdraw, cancel, send (devnet)
 ├─ /v1/guarding        withdrawals waiting on vaults a Rede key guards
 ├─ /v1/owned           vaults the signed-in wallet owns, to find one again on a new phone
 ├─ /v1/alerts          breach alerts feed
 └─ /                   landing page, privacy note, APK download (static)
```

## Keys and security

- The CoinGecko key, the Helius RPC key and the session secret are Cloudflare secrets. None of them is in the app or in this repository.
- The vault is owned by your wallet. When you choose a Rede key instead, it is created on the phone, encrypted with an AES-GCM key held in Android Keystore, and left out of Android backups.
- The fee payer only spends SOL when a vault step is sent, so sending has its own limits: 40 sends an hour per network address and 3,000 a day in all. A wallet may add a priority fee of at most 0.0001 SOL to a transaction Rede pays for, and a deposit has to be at least 0.001 SOL. Starting a withdrawal needs a signed-in session, and each wallet can start 12 an hour. A Genesis Token holder skips the shared daily vault limits but can make 3 vaults a day. New vaults name the fee payer as their rent collector, so rent for finished withdrawals can be reclaimed. Checks (sites, tokens and profit numbers) are limited to 60 every 10 minutes: per wallet for a phone that has signed in, so phones sharing a carrier's or a venue's address don't use up each other's, and per network address otherwise. A check that fails because the phone is offline or the server is busy is tried again for up to an hour. These limits, the test SOL grants and used sign-in codes are kept in one Durable Object, so they hold across every Worker instance.
- Each sign-in message works once.
- The server's devnet fee payer is derived from the session secret. It can pay fees, but it isn't a member of any vault.
- Sign-in nonces are signed by the server, expire after 10 minutes and can be used once. Sessions last 7 days, and the phone stores its session token encrypted with a key held in Android Keystore.

## Privacy

Message text, email text and screenshots never leave the phone. Only a link's address, a token's address, the numbers read from a screenshot, your wallet address and vault transactions reach the Rede API. The server keeps a few abuse counters, with wallet addresses stored as keyed hashes, and no analytics or tracking. See [PRIVACY.md](PRIVACY.md) for the full list, including every permission and why it's needed.

## Build and run

**App** (JDK 17, Android SDK 37):

```
./gradlew :app:assembleDebug                 # debug APK
./gradlew :app:testDebugUnitTest             # unit tests (Robolectric)
./gradlew :app:recordRoborazziDebug          # unit tests, and refreshes docs/screens/
```

The app talks to the deployed API by default. To use another one, pass `-PrevedApiBase=https://…`.

A signed release needs `revedStoreFile`, `revedStorePassword`, `revedKeyAlias` and `revedKeyPassword` in `~/.gradle/gradle.properties`. Then run `./gradlew :app:assembleRelease`.

**API** (Node 22):

```
cd server
npm install
npm test                  # 118 tests, including the real Squads v4 program running in LiteSVM
npm run dev               # local server on Node
npm run vault:live        # live vault run on devnet (about 2.5 minutes)
```

**dApp Store:** the listing text, store graphics and publishing steps are in [dapp-store](dapp-store).

Deploying needs the secrets `COINGECKO_API_KEY`, `SESSION_SECRET` and `HELIUS_API_KEY` (`npx wrangler secret put …`).

## Tests

- **API: 118 tests.**
  - Fake-site scoring, including wallets, Solana apps, short brands and plain words that must not be flagged.
  - Profit-claim checks, including dateless entries, dated gains, old dates and leverage.
  - Seeker Genesis Token checks and fake SKR, from recorded mainnet data.
  - Token checks, from CoinGecko onchain data recorded for a pump.fun token 11 minutes after launch, a new Meteora pool, and BONK, and a copy that wears $SKR's ticker at another address.
  - Sign-in replay, test SOL grants (once per wallet, the daily allowance, Genesis Token and SKR holders), the withdrawal limit, and check limits per wallet and per network.
  - Sign-In With Solana.
  - Wallet pricing.
  - Offer checks: SKR sold under CoinGecko's live price, an offer close to it, and a presale for a coin CoinGecko doesn't list.
  - The breach feed.
  - The vault, run against the real Squads v4 program in LiteSVM: create, wait, early send refused, cancel by the trusted person, send after the wait, refusals for non-members and foreign signers, a wallet-signed vault that refuses changed or unsigned transactions, and deposits.
- **App: 113 tests.**
  - Pressure rules, against tuned, holdout and blind scam sets, real ordinary SMS, and whole conversations.
  - Conversation memory and the slow-scam demo.
  - Screenshot parsing.
  - Chat scanning, including checks that fail offline and are tried again.
  - Reading offers ("selling SKR OTC at $0.002", "$GROK presale 0.004 USDT per token") and leaving ordinary sales alone, the SKR share of a wallet, and the trusted person's alert in their currency.
  - Guard rules.
  - The weekly summary.
  - The NaCl crypto used by the Phantom fallback.
  - Screenshot tests of the main screens (in [docs/screens](docs/screens)), including dark mode, a small screen and large text.

## Tested on a real phone

On 11 December 2026, on an Android 17 phone with Phantom in Testnet mode, installed from the APK link. The whole app works on it:

- The pause came up over Phantom during a simulated call, so Android 15 and later still let the guard show it.
- Phantom connected on devnet and now owns the vault Rede made for it.
- Phantom signed a withdrawal. "Send early" got Solana's refusal ("the wait isn't over yet"), with nothing to sign. After the 2-minute wait, Phantom signed the send and the SOL left the vault.
- Adding SOL from the wallet stalled: Phantom never showed the request to sign and send. Adding SOL now asks the wallet only to sign, like every other step, and Rede sends it. Tested again after that change, it works.
- Both usage access and notification access were greyed out until "Allow restricted settings" was turned on, and Play Protect blocked the first install. The guard screen and the download note above cover both.

## Honest limits

- The vault runs on **devnet**. You pick a 24-hour wait, or 2 minutes to demo it. Mainnet needs only a config change, but it hasn't been audited.
- The trusted person can cancel every withdrawal, and there is no way around them: removing them is a vault change, and they can cancel that too. That is the point (a scammer holding your wallet can't skip them either), but it means someone who refuses forever keeps the SOL in the vault. Nothing is lost, and nobody else can take it out. The app says this where you add them.
- In the demo, the trusted person's key is a stand-in on the same phone, so one person can show the alert and the cancel. In real use, the alert and the cancel happen on the trusted person's own phone. Once their phone has found a vault it guards, it checks every minute while Rede's guard is on, and about every 15 minutes otherwise (Android decides the exact time). A phone that guards no vault asks every half hour and whenever Rede opens, and every minute for a day after its owner taps "Share my key", since that is when someone is about to name it.
- Chat and email scanning sees what apps put in their notifications. A message that only shows "New message" can't be checked. A picture in a chat is read once it's saved to the phone (WhatsApp saves them by default) or once you screenshot it, not straight from the notification.
- On Android 13 and later, an app installed outside a store has to be allowed "restricted settings" before it can read notifications, and on newer versions before it gets usage access too. The guard screen shows how. Installs from an app store usually skip this step.
- The server derives its devnet fee payer from the session secret, so rotating that secret means funding a new fee payer. The devnet faucet no longer serves scripts, so the fee payer is topped up by hand. Below 1 test SOL it stops giving the 0.05 SOL starter and keeps the rest for network fees.
- The guard runs as a foreground service. With the screen on and nothing pushing you, it reads its own stored signals every 2 seconds and doesn't ask Android which app is open. Only during a call, a remote-control session or the hour after a pushy chat does it check the open app every 0.7 seconds, so it catches a wallet before you can type in it. With the screen off it does neither. That costs some battery during those windows, and very little otherwise; it hasn't been measured on a Seeker yet.
- The breach list is written by hand and updated with the app, not pulled from a live source.
- Your wallet has to connect on devnet to own the vault. Phantom does this with Testnet mode on. Sign-in happens on mainnet (it reads your real SKR and Genesis Token) and the vault on devnet, so the wallet asks twice. Pick the same account both times: the vault's owner has to be the wallet you signed in with. Whether the Seeker's built-in wallet connects on devnet hasn't been tested; if it can't, Rede offers its own key on the phone instead.
- A lost phone doesn't lose a wallet-owned vault: sign in with the same wallet on a new phone and Rede finds the vault again. If the wallet couldn't connect and Rede's own key owns the vault instead, that key lives only on the phone, so this fallback is for trying the vault, not for real savings.
- Locking your wallets for 10 minutes keeps the guard switch on, but Android still lets you take Rede's usage or overlay access away in Settings, or force-stop it. The lock is a speed bump against being rushed, not a wall.
- If Seeker Connect can't reach a wallet at sign-in, Rede falls back to Phantom's deeplinks for the rest of that day; signing out, or the next day, tries Seeker Connect first again. The vault needs Seeker Connect, so in that case it offers a Rede key on the phone as the owner instead of your wallet.
- The APK is built for arm64, like Seeker and current phones, which keeps it under the 25 MB the server can host. To try it in an emulator, use an arm64 image (Apple silicon) or an x86_64 image of Android 11 or later, which runs arm64 apps.
- Android only, by design: iOS doesn't let an app read notifications or see which app is open.

## Credits

Data provided by [CoinGecko](https://www.coingecko.com/en/api). Vaults by [Squads](https://squads.so). Fonts: Figtree and Instrument Serif (SIL Open Font License). Breach alerts link to the original reporting for each incident.
