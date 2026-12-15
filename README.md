# Rede

**Real-time scam protection for Solana Seeker.**

Rede is crypto scam protection for Solana Seeker. It notices when someone is pressuring you on a call, in your chats or in your email. It steps in before your wallet opens, and checks what the scammer showed you against CoinGecko. Your savings sit behind an on-chain wait that nobody can skip.

Built for the Long Tail hackathon, Seeker Mobile Apps with CoinGecko Data track.

- **Website:** https://tryrede.vercel.app
- **Download the APK:** https://tryrede.vercel.app/reved.apk (signed release, 17 MB, arm64, Android 8 or later). It's made for a phone: an Android emulator on a PC may not install or run it. In some countries Google Play Protect blocks apps installed from a browser if they can read notifications. If it says "App blocked to protect your device", turn off Play Store → profile → Play Protect → ⚙ → "Scan apps with Play Protect" while you install, then turn it back on, or install the downloaded file with `adb install Rede.apk`. Installs through the Solana dApp Store aren't affected.
- **Privacy note:** [PRIVACY.md](PRIVACY.md)
- **Live API:** https://reved-api.eddyudotong.workers.dev (it serves the same page and APK too)
- **Demo script:** [docs/DEMO.md](docs/DEMO.md)

## Judges: try it in 60 seconds

No second phone, no real call and no SOL needed.

1. **Install and sign in (15 s).** Open the APK link above on the phone. If Play Protect blocks the install, the download line above says how to get past it. Then tap **Sign in with your wallet**. Your wallet signs one message on mainnet; nothing is sent and no SOL is spent.
2. **Check a scam site (10 s).** Tap the **Check** tab, paste `binance-support.net` and tap the arrow. Rede names the exchange it imitates, using CoinGecko's list of exchanges.
3. **See the pause (35 s).** On **Home**, tap the **Pressure guard** card and allow steps 1 and 2 (usage access and display over other apps). If step 1 is greyed out, the screen shows how to turn on "Allow restricted settings". Tap **Switch the guard on and simulate a call** and open your wallet: a call on its own gets a light check you can pass at once. Back in Rede, tap **Try a sample scam message** and open the wallet again. This time Rede covers it with the full pause, quotes the message and names the exchange its link imitates, from CoinGecko's list. Each warning sign gets its own pause: a **Continue** for the call doesn't cover the message.

**Wallet addresses:** paste any Solana wallet address in the Check tab, your own for example. Rede says whether it is a wallet at all (a program or a token's own address is called out), when it first moved, how many wallets paid it $1 or more lately, and its all-time trading profit from CoinGecko's wallet data.

**Two more minutes for the vault:** turn on Testnet mode in Phantom, tap the **Vault** tab, pick **2 min, to try it** and tap **Make my vault**. Rede pays the fees and adds 0.05 test SOL while the day's allowance lasts. Under **Take some out**, tap **Start the wait**, then **Send early**: Solana refuses it until the wait is over. Your wallet asks twice, once for sign-in on mainnet and once for the vault on devnet. Pick the same account both times. Sign-in is on mainnet because that's where your SKR and Seeker Genesis Token are. The vault is on devnet so anyone can try it with free test SOL, and no real money sits behind code that hasn't been audited yet.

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
- **Calls.** Open your wallet during a call, or in the 10 minutes after one ("hang up and send it now"), and Rede steps in. "Your wallet" means any app that answers Seeker Connect, plus Phantom, Solflare, Backpack, Ledger Live, SafePal, Trust Wallet, MetaMask, Exodus and the exchange apps scammers tell people to send from: Coinbase, Binance, Kraken, Crypto.com, KuCoin, OKX, Bybit, Bitget, Revolut, Cash App and Robinhood. A saved contact gets no pass, since a scammer can be saved under any name. A call with no other warning sign gets a light, amber check: Continue works at once, and Rede doesn't ask again during that call. The 10 minutes after it get their own check. A scam message or a remote-control app makes it the full pause, with Continue held back for 10 seconds. A call that runs past 15 minutes gets the full pause once, then is left alone, and so do the 10 minutes after it.
- **The coin or link, checked on the pause.** When a message set off the pause and it names a token or a link, the pause itself shows CoinGecko's verdict on it: the token's age and pool liquidity from the onchain data, or whether the site is a real exchange. The person sees "$GRO is 11 minutes old and has $170 in its pools" at the moment they are about to buy.
- **Chats and email.** Rede reads notifications from WhatsApp, Telegram, Signal, Messenger, Instagram, X, Discord, SMS, Gmail, Outlook, Samsung Email, Yahoo Mail and Proton Mail, on the phone, as each message arrives. A scam message raises a heads-up notification at once, and opening a wallet in the next hour shows the warning and quotes the message. The rules cover the tactics regulators and researchers document: guaranteed returns, fees to withdraw, fake support asking for your phrase or a code, urgent requests to send, remote-access installs, gift cards and crypto ATMs, fake jobs and task scams, recovery scams, fake arrests and parcels, "hi mum, new number", tech support, giveaways and fake SKR airdrops.
- **Slow scams.** Pig-butchering scammers chat for months before money comes up, and each message looks harmless. Rede remembers which quiet tactics each chat has used (a wrong-number opener, affection, a trading mentor, a platform, a request for money), as labels and times only, under a one-way hash of the chat's name, and warns when they line up into a known playbook. The guard screen's "Try a slow scam" shows it with three messages.
- **Measured, not guessed.** On chat scams written by an independent agent, never seen before the run, the rules caught 72%, 50% and 58% of scams across three sets, and flagged 6.7%, 6.3% and 2% of ordinary messages. On 4,827 real everyday texts (the UCI SMS corpus), 6 are flagged (0.12%). One-line bank and parcel phishing texts are the weak spot. Every run, and what changed after it, is in [docs/DETECTION.md](docs/DETECTION.md).
- **Remote access.** Rede warns if AnyDesk, TeamViewer, RustDesk or a similar app is installed or was recently open.
- **The warning screen** shows what's in the wallet right now, priced by CoinGecko, and why Rede stepped in. It offers three choices: call your trusted person, check what they sent you, or lock your wallets for 10 minutes.

### 2. Reality Check, automatic
- **Fake sites.** Links that arrive in chats and email are checked automatically: you never paste anything, and the Check tab lists what was checked for you. The domain is compared with the exchanges CoinGecko tracks (about 900, fetched live) (official URL, trust score, year founded) and with a short list of wallets and Solana apps CoinGecko doesn't cover (Phantom, Solflare, Backpack, Jupiter, Raydium, Pump.fun, Magic Eden and others). Look-alikes such as `binance-support.net`, `okx-earn.app`, `phantom-app.org`, `solfIare.com`, `sol-airdrop.com` and `circle.com-claim.xyz` are flagged, and so are copies of Solana's own names: `solana-foundation-grant.org`, `superteam-earn.xyz`, `bonk-airdrop.io`, `wif-claim.com`. A brand's name on another address that might still be the brand's own (`binance.co.jp`, `phantom.co`) gets an amber "Look-alike: uses Binance's name, but isn't binance.com", unless the address was registered years ago. Plain words that sit one letter from a brand, like `jump.com`, are left alone. A link such as `binance.com@evil.io`, which really opens evil.io, is caught too.
- **Pushed tokens.** When a chat message pushes a Solana token ("CA: 4tie…pump", a pump.fun link) or you paste one, Rede reads CoinGecko's onchain data for it: when its first pool opened, how much sits in its pools (in your currency), how much the 10 largest wallets hold, whether its creator can still mint or freeze it, and whether it's flagged as a honeypot. A token minutes old with a few hundred dollars of liquidity gets "Risky" and an alert, and opening a wallet in the next hour shows the pause. If the message quotes its own price for the token ("get $GRO at 0.012 USDT") and CoinGecko's live pool price is under half or over double that, the alert says so, with both prices.
- **Wallet addresses.** An address that isn't a token, as in "send your deposit here" or "copy my wallet, I'm up 400%", is checked as a wallet. Solana says whether the address is a program or a token rather than a wallet, and gives its first transaction (read back through up to 4,000, so a few hundred dust transactions can't hide a wallet's age). CoinGecko's wallet data gives who sent it tokens in the last 30 days, whether that money left again within the hour, and its all-time trading profit. CoinGecko's transfers leave out plain SOL, so Rede also reads up to 25 of the wallet's latest transactions for SOL payments. Only token payments worth $1 or more count, priced by CoinGecko, and SOL payments of 0.01 SOL or more, so spam airdrops of worthless tokens don't. A wallet under 30 days old that five or more different wallets have paid gets "Risky", since that is how a scam's collection wallet looks, and an alert when it turns up in a chat. One under 90 days old that passes most of what it gets straight on, with no trading of its own, gets "Be careful"; an exchange's long-busy hot wallet does the same all day, so it is left alone. A wallet sold as a winning trader that CoinGecko shows no trading from is called out. The limits: a wallet with more than 4,000 transactions has no age Rede can find, so it is never "Risky", and a new shop that five customers paid looks like a collection wallet too.
- **Fake profits.** Once you allow photo access, new screenshots, pictures saved from WhatsApp, Telegram, Signal, Messenger and Discord, and pictures in the Downloads folder are read on the phone as they land, so you don't share anything. Camera photos are left alone. You can still share a screenshot to Rede, or take a photo of one. Text recognition runs on the phone and pulls out coins, entry prices, dates, gains and leverage. Rede compares them with CoinGecko's hourly prices for the date on the screen. With no date, an entry price is checked against the whole period since the trade opened. A gain is checked over the 30 days up to the screenshot's date, or from the entry date when the screen shows one. Dates older than 85 days use the range endpoint, so a screenshot from 2024 still gets an answer. For example, of the demo screenshot the live API says that SOL never traded at $182.40 in that period, gives the real range, and says how many times the real price the screen shows.

### 3. Cool-off Vault
The same pause as the guard, for your savings, enforced on-chain. Savings sit in a **Squads v4** vault on Solana, and your own wallet owns it. Rede's server makes the vault with your wallet as owner and pays the fees, and your wallet signs each withdrawal, approval and cancel through Seeker Connect. You add SOL from your wallet in the app. The vault holds SOL only for now; tokens such as USDC and SKR stay in your wallet. You choose the wait when you make the vault, 24 hours for savings or 2 minutes to try it, and Squads holds every withdrawal for that long. While it waits, "Send early" asks Solana to run the send as a dry run, with nobody signing, and shows its refusal: the wallet is never asked to sign a transaction that is bound to fail. Your trusted person can cancel it from their own phone: they install Rede and share their Rede key with you once. From then on their phone checks the vault in the background and alerts them when a withdrawal starts, without you sending anything: within about a minute while Rede's guard is on there, and within about 15 minutes otherwise. The "Tell" button (with their name) is there too, for a faster heads-up. The vault has no config authority, so even you can only change its settings (the wait, the members) through a Squads proposal that waits just as long. If your wallet starts one in another app, Rede shows it, and alerts your trusted person to it, the same way as a withdrawal, so they can cancel it. The vault's value is shown in your currency using CoinGecko. Rede pays the network fee for each step. If your wallet adds a priority fee or Lighthouse safety checks, Rede still sends the transaction; any other change to it is refused.

If your wallet can't connect on devnet, Rede can own the vault with a key kept on the phone instead. The screen says which one owns it.

### 4. Breach alerts and a weekly summary
- After a hack or leak, scammers send fake refunds and "move your funds" messages. The server reads CoinGecko's news every 15 minutes, keeps the headlines about a hack, exploit or breach at a named crypto company or project, and makes one alert per incident, with each outlet that reported it as a source. Tallies, arrests, market news and breaches outside crypto are left out. On top of that, a few alerts are written by hand with more detail (Hylo, SafePal, Binance, Ledger, Coldcard, Trust Wallet). Each one has what happened, what to do, which scam messages to expect, and links to the reporting. The phone asks for new alerts every half hour while the guard is on. An incident is sent as a notification when the app it hit is on your phone, or when it's a big one on Solana (written up by hand, or with headlines naming $1 million or more lost). A small exploit at a protocol most people never used waits on the Breach alerts screen, opened from Home. Two incidents at the same company more than three days apart are two alerts.
- **Your week** shows what Rede checked and caught in the last 7 days, with a weekly notification when something happened.

## How Rede uses CoinGecko

CoinGecko's data decides when Rede steps in, not only what it says afterwards:

1. **It raises the alert.** A link, token, quoted profit or offer in a new chat message is checked against CoinGecko as it arrives. A fake exchange, a risky token or a price that never happened sends a heads-up notification with CoinGecko's verdict in it: "Careful with that message. Risky: $GRO is 11 minutes old and has $170 in its pools."
2. **It arms the pause.** That same verdict counts as pressure for the next hour, so opening a wallet in that time brings up the pause, with the verdict quoted on it.
3. **It says what's at stake.** The pause shows the wallet's value now, priced by CoinGecko, next to the reason, and how much of it is SKR.
4. **It prices the deal.** A message selling a coin at its own price ("OTC", "presale", "discount", "selling SKR at $0.002") is set against CoinGecko's live price. An offer 20% or more under it is flagged: anyone holding real coins could sell them for more on an exchange, so the deal is bait. So is one a quarter or more over it, which only makes sense if the coin isn't real. A presale for a coin CoinGecko doesn't list is flagged too. Pasting the message in the Check tab gives the same answer.
5. **It tells the trusted person what's leaving.** Their alert gives a waiting withdrawal in their own currency ("0.8 SOL (about $152) is set to leave a vault you guard"), so they can tell a top-up from someone's savings.

Every CoinGecko call goes through the Rede API, so the key never ships in the app. Answers are cached and attributed in the app ("Data provided by CoinGecko").

| Endpoint | Used for |
|---|---|
| `/exchanges` (all pages) | Fake-site check: every exchange's official URL, trust score and year founded |
| `/search` | Profit and offer checks: turning "SOL", "Bitcoin", "BONK" or "SKR" into a CoinGecko coin |
| `/coins/{id}` | Token check: the real Solana address of a coin whose ticker a token copies |
| `/coins/{id}/market_chart` | Profit check: the real price range on the day in the screenshot, and the real gain since then |
| `/coins/{id}/market_chart/range` | Profit check for screenshots dated more than 85 days back |
| `/onchain/networks/solana/tokens/{address}/info` | Token check: holders, top 10 share, mint and freeze authority, honeypot flag, CoinGecko listing |
| `/onchain/networks/solana/tokens/{address}/pools` | Token check: when its pools opened, how much liquidity they hold, and the last day of trading (how many wallets traded, sellers against buyers, the price move), which catches a few wallets faking volume |
| `/simple/price` | What a wallet, a vault or a waiting withdrawal is worth in your currency, and the live price an offer is set against |
| `/simple/supported_vs_currencies` | Checking that your currency is one CoinGecko prices in, else USD |
| `/onchain/wallets/{address}/balances` | What a scammer is after: every token in the wallet, priced |
| `/onchain/networks/solana/wallets/{address}/transfers` | Wallet check: who sent a handed-over address tokens in the last 30 days, and what it moved on within the hour |
| `/onchain/wallets/{address}/pnl` | Wallet check: a wallet's all-time trading profit, against the profits it's said to make |
| `/onchain/simple/networks/solana/token_price/{addresses}` | Fallback pricing for Solana tokens by mint, and what each payment to a checked wallet was worth, so spam airdrops don't count |
| `/simple/token_price/solana` | The value of your SKR |
| `/onchain/networks/solana/tokens/multi/{addresses}` | Names and symbols of the tokens in your wallet, to catch fake SKR |
| `/news` | Breach alerts: hack, exploit and breach headlines, read every 15 minutes |

## How Rede uses Solana and Seeker

- **Seeker Connect (Mobile Wallet Adapter)** to connect, with a Phantom deeplink fallback. Vault steps ask the wallet to sign, and Rede sends; a wallet that only supports sign-and-send gets the same transaction, already signed by Rede's fee payer, to sign and send itself.
- **Sign-In With Solana.** The server checks the signed message and issues a session. There are no accounts and no passwords.
- **Seeker Genesis Token.** Home shows your Seeker Genesis Token and its member number when your wallet holds a real one. Rede checks all three things that make one real: the Token-2022 mint authority, the metadata pointer and the token group (`GT22s89n…`). A copy with the right name but the wrong group fails.
- **Seeker owners go first.** A new vault gets 0.05 devnet SOL once per wallet, while a daily allowance of 25 lasts, up to 3 grants and 6 vaults per network address a day, so a room of judges on one Wi-Fi can each try it. A wallet holding a Seeker Genesis Token gets it once per token, whatever the day's allowance, as long as the fee payer has test SOL to give. A Genesis Token is one per phone, so it stops one person from draining the fee payer with fresh wallets. A wallet holding at least 1,000 SKR on mainnet gets it too, once per wallet, and like a Genesis Token holder it skips the shared daily vault limits, so Seeker owners can try the vault on a busy day. SKR can be passed between wallets, unlike a Genesis Token, so SKR vaults and grants have their own cap of 25 a day.
- **Seeker owners' reports.** A wallet holding a Seeker Genesis Token or 1,000 SKR can report a scam site or a Solana address from its check ("Report as a scam, as a Seeker owner"). From then on, anyone who checks it sees the count next to CoinGecko's verdict, and so does the pause when that link or address arrives in a chat: "Reported as a scam by 2 Seeker owners with a Genesis Token and 1 wallet holding 1,000 SKR." The two are counted apart on purpose. A Genesis Token is one per phone, so those reports are one per Seeker. SKR can be passed from wallet to wallet, so one person can make several SKR reports, and the line says so. A report adds an amber line, never the verdict: it doesn't make anything Fake on its own. Only a site Rede already calls fake, or an unknown site that uses no brand's name, can be reported. A site that uses a brand's name but may be the brand's own (binance.co.jp) can't, and neither can real exchanges, apps and listed coins, Solana programs, or a wallet that nothing stands out about, so a busy exchange wallet can't be smeared. Reports last 90 days, and each Seeker owner can make 20 a day.
- **Seeker scam messages.** Messages offering an SKR or Seeker airdrop, or asking you to "verify" your Genesis Token, count as pressure. Real rewards arrive in the Seeker's own wallet, not through a chat link.
- **SKR.** Home shows your SKR and its value from CoinGecko, and the pause says how much of the wallet it opened over is SKR. A chat selling SKR under CoinGecko's live price (the "OTC deal" Seeker owners get offered) is flagged with both prices. Any other token in your wallet that calls itself SKR or "Seeker" is flagged as fake. There is one indexed on GeckoTerminal right now (`ExQRYF7h…pump`). Sites that borrow SKR, Seeker or Solana Mobile in their name, such as skr-claim.io or seeker-claim.xyz, are flagged as imitations of Solana Mobile.
- **Wallet history.** The wallet check asks Solana what the address is (`getAccountInfo`: a program, a token's mint, a token account or a wallet), when it first moved (`getSignaturesForAddress`, paged back through up to 4,000) and who paid it SOL (`getTransaction` on up to 25 of its latest, in one batch, or 10 one by one where the node takes no batches). A wallet Solana has no transaction for gets "This wallet has never been used."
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
 ├─ /v1/token           token check from CoinGecko onchain data; an address that isn't a
 │                      token gets the wallet check instead
 ├─ /v1/address         wallet check on its own (the app reaches it through /v1/token)
 ├─ /v1/report          a Seeker owner's report of a scam site or address (Genesis Token or 1,000 SKR)
 ├─ /v1/offer           an offer's price against CoinGecko's live price
 ├─ /v1/claims          profit check against CoinGecko price history
 ├─ /v1/seeker          Genesis Token, SKR value and fake SKR in the signed-in wallet
 ├─ /v1/wallet/value    wallet value, priced by CoinGecko
 ├─ /v1/auth/*          Sign-In With Solana
 ├─ /v1/vault/*         Squads v4 vault: create, withdraw, cancel, send (devnet)
 ├─ /v1/guarding        withdrawals waiting on the newest five vaults a Rede key guards
 ├─ /v1/owned           the newest five vaults the signed-in wallet owns, to find one again on a new phone
 ├─ /v1/alerts          breach alerts feed
 └─ /                   landing page, privacy note, APK download (static)
```

## Keys and security

- The CoinGecko key, the Helius RPC key and the session secret are Cloudflare secrets. None of them is in the app or in this repository.
- The vault is owned by your wallet. When you choose a Rede key instead, it is created on the phone, encrypted with an AES-GCM key held in Android Keystore, and left out of Android backups.
- The fee payer only spends SOL when a vault step is sent, so sending has its own limits: 40 sends an hour per network address and 3,000 a day in all. A wallet may add a priority fee of at most 0.0001 SOL to a transaction Rede pays for, and a deposit has to be at least 0.001 SOL. Starting a withdrawal needs a signed-in session, and each wallet can start 12 an hour. A Genesis Token holder skips the shared daily vault limits but can make 3 vaults a day. New vaults name the fee payer as their rent collector, so rent for finished withdrawals can be reclaimed. Checks (sites, tokens and profit numbers) are limited to 60 every 10 minutes: per wallet for a phone that has signed in, so phones sharing a carrier's or a venue's address don't use up each other's, and per network address otherwise. A check that fails because the phone is offline or the server is busy is tried again for up to an hour. These limits, the test SOL grants, used sign-in codes, Seeker owners' reports, the lookups that find a vault for its trusted person and its owner, and breach headlines from the news are kept in one Durable Object, so they hold across every Worker instance.
- Each sign-in message works once.
- The server's devnet fee payer is derived from the session secret. It can pay fees, but it isn't a member of any vault.
- Sign-in nonces are signed by the server, expire after 10 minutes and can be used once. Sessions last 7 days, and the phone stores its session token encrypted with a key held in Android Keystore.

## Privacy

Message text, email text and screenshots never leave the phone. What reaches the Rede API is a link's address, a token's address, the coin and price quoted in a screenshot or a chat offer, your currency, your wallet address and signed sign-in message, the Rede keys of a vault's members, and vault transactions. The server keeps abuse counters, Seeker owners' reports, which vaults each key guards or owns, and breach headlines from the news, with wallet addresses and keys stored as keyed hashes, and no analytics or tracking. See [PRIVACY.md](PRIVACY.md) for the full list, including every permission and why it's needed.

## Build and run

**App** (JDK 21, Android SDK 37):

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
npm test                  # 174 tests, including the real Squads v4 program running in LiteSVM
npm run dev               # local server on Node
npm run vault:live        # live vault run on devnet (about 2.5 minutes)
```

**dApp Store:** the listing text, store graphics and publishing steps are in [dapp-store](dapp-store).

Deploying needs the secrets `COINGECKO_API_KEY`, `SESSION_SECRET` and `HELIUS_API_KEY` (`npx wrangler secret put …`).

## Tests

- **API: 174 tests.**
  - Fake-site scoring, including wallets, Solana apps, short brands, brand names with words added (phantomwallet.app, seekerdrop.com), links to pages anyone can make (t.me, bit.ly, sites.google.com), a brand's own older domains, 89 look-alike scam addresses and 197 real sites kept in server/test/sites, and ordinary words and busy sites that must not be flagged, found by running 274,804 English words and the 100,000 most visited domains through the check ([numbers](docs/DETECTION.md#how-often-the-site-check-cries-wolf)).
  - Profit-claim checks, including dateless entries, dated gains, old dates and leverage.
  - Seeker Genesis Token checks and fake SKR, from recorded mainnet data.
  - Token checks, from CoinGecko onchain data recorded for a pump.fun token 11 minutes after launch, a new Meteora pool, and BONK, and a copy that wears $SKR's ticker at another address.
  - Sign-in replay, test SOL grants (once per wallet, the daily allowance, Genesis Token and SKR holders), the withdrawal limit, and check limits per wallet and per network.
  - Sign-In With Solana.
  - Seeker owners' reports: who may report (a Genesis Token or 1,000 SKR), Genesis Token and SKR reports counted apart, what can't be reported (real exchanges, look-alikes that may be the brand's own, busy wallets, programs), and the report line in site and wallet checks.
  - Breach alerts from the news: real headlines from CoinGecko's feed that must become alerts (Etherscan, Ledger, Lavarage, OmniPair, and billion-dollar hacks such as Bybit's) and ones that must not (yearly tallies, arrests, rug pulls, a thief moving funds stolen earlier, a bookshop's breach, headlines in other languages), one alert per incident, a second incident at the same company kept apart, the loss each headline names, a hand-written alert winning over the same incident from the news, and the /v1/alerts feed serving both.
  - Wallet pricing.
  - Wallet address checks: a wallet that was never used, a young one many strangers pay in tokens or in plain SOL, spam airdrops that don't count, a young wallet that passes money straight on and a long-busy one that is left alone, an age found behind a padded first page, a program address, and a busy trader's transfers and profit recorded from CoinGecko, plus the fallbacks when Solana or CoinGecko don't answer.
  - Offer checks: SKR sold under or over CoinGecko's live price, an offer close to it, a dollar coin sold at a discount, a ticker several small coins share, and a presale for a coin CoinGecko doesn't list.
  - The vault, run against the real Squads v4 program in LiteSVM: create, wait, early send refused, cancel by the trusted person, send after the wait, refusals for non-members and foreign signers, a wallet-signed vault that refuses changed or unsigned transactions, and deposits.
- **App: 128 tests** (one needs an outside data set that isn't in the repo, so it's skipped without it).
  - Pressure rules, against tuned, holdout and blind scam sets, real ordinary SMS, and whole conversations.
  - Conversation memory and the slow-scam demo.
  - Screenshot parsing.
  - Chat scanning, including checks that fail offline and are tried again.
  - Reading offers ("selling SKR OTC at $0.002", "$GROK presale 0.004 USDT per token") and leaving ordinary sales alone, the SKR share of a wallet, and the trusted person's alert in their currency.
  - Guard rules: what Continue covers, new warning signs after it, calls, long calls and the minutes after a call.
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
- The trusted person can cancel every withdrawal, and there is no way around them: removing them is a vault change, and they can cancel that too. That is the point (a scammer holding your wallet can't skip them either), but it means someone who refuses forever keeps the SOL in the vault. Nothing is lost, and nobody else can take it out. The app says this where you add them ("They can stop any withdrawal, and nobody can remove them without their say").
- In the demo, the trusted person's key is a stand-in on the same phone, so one person can show the alert and the cancel. In real use, the alert and the cancel happen on the trusted person's own phone. Once their phone has found a vault it guards, it checks every minute while Rede's guard is on, and about every 15 minutes otherwise (Android decides the exact time). A phone that guards no vault asks every half hour and whenever Rede opens, and every minute for a day after its owner taps "Share my key", since that is when someone is about to name it.
- Chat and email scanning sees what apps put in their notifications. A message that only shows "New message" can't be checked. A picture in a chat is read once it's saved to the phone (WhatsApp saves them by default) or once you screenshot it, not straight from the notification.
- On Android 13 and later, an app installed outside a store has to be allowed "restricted settings" before it can read notifications, and on newer versions before it gets usage access too. The guard screen shows how. Installs from an app store usually skip this step.
- The server derives its devnet fee payer from the session secret, so rotating that secret means funding a new fee payer. The devnet faucet no longer serves scripts, so the fee payer is topped up by hand. Below 1 test SOL it stops giving the 0.05 SOL starter and keeps the rest for network fees.
- The guard runs as a foreground service. With the screen on and nothing pushing you, it reads its own stored signals every 2 seconds and doesn't ask Android which app is open. Only while there's a reason to step in (a call or the 10 minutes after one, a remote-control app used in the last 30 minutes, the hour after a pushy chat, a simulated call or a cool-off) does it check the open app every 0.7 seconds, so it catches a wallet before you can type in it. With the screen off it only follows call state every 2 seconds and doesn't check which app is open. That costs some battery during those windows, and very little otherwise; it hasn't been measured on a Seeker yet.
- Breach alerts from the news are headlines, not checked by hand, and each one says so. They rely on the headline's words: a hack reported in words the rules don't read ("loses $2M", "paused after an incident"), in another language, or without the project's name, is missed until another outlet names it. CoinGecko keeps a few hours of news, so if the server misses its 15-minute read for longer than that, stories from the gap are lost. The phone's half-hour check runs while the guard is on.
- The site check can't name every scam site, and it says less than "Fake" when it can't be sure. It calls a site fake only from the shape of its name (a brand in look-alike letters, a brand with a scammer's word, a brand's address inside another one) and from how new the domain is. A brand's name on a country domain or another ending (binance.co.jp, phantom.co) may be the brand's own: CoinGecko records one address per exchange, so Rede can't confirm the others and answers amber "Look-alike" instead. Some registries (.io among them) don't give a domain's age, and then the answer leans on the name alone. A scam site whose name borrows no brand (a "staking" site with a made-up name) isn't recognised by name; if it's new and arrives in a crypto chat, it gets a caution, and Seeker owners' reports add to it. New scam patterns turn up every week, and the rules are updated as they're found.
- Reports are what Seeker owners saw, not proof. A Genesis Token report is one per phone, but SKR moves between wallets, so SKR reports are shown apart and called wallets, not owners.
- Your wallet has to connect on devnet to own the vault. Phantom does this with Testnet mode on. Sign-in happens on mainnet (it reads your real SKR and Genesis Token) and the vault on devnet, so the wallet asks twice. Pick the same account both times: the vault's owner has to be the wallet you signed in with. Whether the Seeker's built-in wallet connects on devnet hasn't been tested; if it can't, Rede offers its own key on the phone instead.
- A lost phone doesn't lose a wallet-owned vault: sign in with the same wallet on a new phone and Rede finds the vault again. If the wallet couldn't connect and Rede's own key owns the vault instead, that key lives only on the phone, so this fallback is for trying the vault, not for real savings.
- Locking your wallets for 10 minutes keeps the guard switch on, but Android still lets you take Rede's usage or overlay access away in Settings, or force-stop it. The lock is a speed bump against being rushed, not a wall.
- If Seeker Connect can't reach a wallet at sign-in, Rede falls back to Phantom's deeplinks for the rest of that day; signing out, or the next day, tries Seeker Connect first again. The vault needs Seeker Connect, so in that case it offers a Rede key on the phone as the owner instead of your wallet.
- The APK is built for arm64, like Seeker and current phones, which keeps it under the 25 MB the server can host. To try it in an emulator, use an arm64 image (Apple silicon) or an x86_64 image of Android 11 or later, which runs arm64 apps.
- Android only, by design: iOS doesn't let an app read notifications or see which app is open.

## Credits

Data provided by [CoinGecko](https://www.coingecko.com/en/api). Vaults by [Squads](https://squads.so). Fonts: Figtree and Instrument Serif (SIL Open Font License). Breach alerts link to the original reporting for each incident.
