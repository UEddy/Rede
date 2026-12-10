# Reved: build plan

Track: Long Tail, Seeker Mobile Apps with CoinGecko Data
Deadline: 15 Dec 2026, 23:59 UTC
Target: an average of 8.7 or more across the rubric, scored by an independent judge at each checkpoint.

## 1. What we are building

**One-liner:** Reved spots when someone is working you over (on a call or in your chats) and steps in before you sign, then uses CoinGecko data to show whether the platform, profits and token you're being shown are fake.

### Features in scope

| # | Feature | What the user sees |
|---|---|---|
| F1 | **Pressure detection: calls** | You open your wallet while a call is active, and a full-screen warning appears over the wallet. |
| F2 | **Pressure detection: chats** | A message in WhatsApp, Telegram, Signal, Messenger, Instagram, X, Discord or SMS matches a scam pattern: guaranteed returns, a fee to withdraw, "support" asking for your phrase, an urgent request to send, a request to install AnyDesk. Reved raises your pressure level, and opening your wallet in the next 60 minutes shows the warning, quoting the message that triggered it. Links, addresses and tokens in that message get a one-tap Reality Check. |
| F3 | **Remote-access check** | Reved warns if AnyDesk, TeamViewer, RustDesk or a similar app is installed. |
| F4 | **Warning screen** | Shows the wallet's value right now, priced by CoinGecko, and the reason for the warning (call, chat, remote access). Three choices: call my trusted person, check what they sent me, start a 10-minute cool-off. |
| F5 | **Reality Check: platform** | Paste or share a link. Reved compares its domain with every exchange CoinGecko tracks (address, trust score, founding year) and flags look-alike domains. |
| F6 | **Reality Check: profits** | Share a screenshot or take a photo. Text recognition runs on the phone and pulls out coin names, prices, dates and percentage gains. Reved compares them with CoinGecko price history for that day. |
| F7 | **Reality Check: token** | Paste a name or address. Reved checks whether it exists, then GT Score, mint and freeze authority, liquidity, pool age and top-holder concentration, with a plain-language verdict. |
| F8 | **Cool-off Vault** | Savings sit in a Squads v4 vault on Solana with a time lock. Every withdrawal waits (24 hours, or 2 minutes in demo mode), and your trusted person can cancel it from their own phone. A scammer's urgency can't beat it, because the wait is enforced on-chain. |
| F10 | **Landing page** | A one-page site at the project's domain: what Reved does, the 3 checks, demo video, APK download, privacy promise, CoinGecko attribution. Same design language as the app. Static (no backend), served by Cloudflare Pages next to the API (it also hosts the Digital Asset Links file wallets use to verify the app). |
| F9 | **Wallet and Seeker** | Connect and sign with Seeker Connect / Mobile Wallet Adapter, Sign-In With Solana, SKR priced and sendable, Seeker Genesis Token badge. |

### Out of scope (and why)
- Look-alike token search as a headline feature: Sniff already does it well. We use the same data only inside F7.
- Screen-recording detection (Android 15 API): it isn't confirmed on Seeker, so F3 replaces it.
- Reading other wallets' transactions: no app can do that safely. We act at the moment the wallet opens.
- AI or LLM classification: scam detection uses deterministic rules that we can explain and unit-test. No model calls, and no message text leaves the phone.

### How we avoid copying the top Seeker entries
- **Sniff** reads chat notifications to check token addresses. We read them to detect **pressure** (who is pushing you and how), and we check **platforms and profit claims**, which nobody else does.
- **Owlbrake** reads phone usage to coach your trading habits. We detect a third party working on you, in real time.
- **TailSweep and Airdrop Inbox** clean up wallets. **Chênh** reads price boards. No overlap.

### Prior art (checked 10 Dec 2026)
- **Past Solana Mobile hackathons** (Solana Mobile Hackathon, MONOLITH, CLOCK IN): none of the 37 winners and honourable mentions is a scam-protection app. Only winners are published, not every submission.
- **Solana dApp Store:** no public catalogue to search. Press coverage shows no scam-protection app; the store's Guardians (Helius, Jito) review apps, not users' scams. To be confirmed by searching the store on a Seeker.
- **Long Tail hackathon (2,854 repos):** no repo detects calls or coercion, and none checks platforms against CoinGecko's exchange list.
- **Closest outside Solana:**
  - Google's Android in-call scam protection: unknown caller + screen sharing + opening a participating bank or fintech app → full-screen warning, "End call", 30-second pause. UK pilot, US since Dec 2025.
  - Crypto.com's in-app banner (iOS) that says whether Crypto.com is really the one calling.
- **What that means for us:** F1 on its own is a known pattern; Google's pilot shows it works. Nobody covers self-custody wallets, chats, fake platforms, fake profits, or an on-chain time lock. The pitch says this openly: "Google built this for banks. Nobody built it for your wallet."

## Design
The visual direction is chosen by you from three reference designs (see the design review). Once chosen it becomes a Compose theme (colour, type, shape, motion tokens) shared with the landing page.

## 2. Architecture

```
Android app (Kotlin, Jetpack Compose; official kotlin-compose-minimal template)
 ├─ guard/      foreground service: call state, wallet-in-foreground, chat signals, remote-access apps
 ├─ chat/       NotificationListenerService + on-device scam-pattern rules (no text leaves the phone)
 ├─ check/      Reality Check screens; ML Kit on-device text recognition for screenshots
 ├─ vault/      Squads vault screens; signs transactions with Seeker Connect / MWA
 ├─ wallet/     connect, Sign-In With Solana, balances via Solana RPC, SKR, Seeker Genesis Token
 └─ net/        calls OUR backend only (no CoinGecko key in the APK)

Backend (TypeScript, Hono; deploys to Cloudflare Workers, also runs on Node for tests)
 ├─ /v1/platform?url=       CoinGecko exchanges registry + look-alike domain scoring
 ├─ /v1/claims              checks OCR'd {coin, price, date, %} claims against CoinGecko history
 ├─ /v1/token?q=            search + onchain info, pools, top holders → verdict
 ├─ /v1/wallet/value?owner= Solana RPC token accounts, priced with CoinGecko onchain prices
 ├─ /v1/vault/*             builds unsigned/partially signed Squads v4 transactions for the phone to sign
 └─ caches responses; CoinGecko key is a server secret; never logged
```

### CoinGecko endpoints (Analyst plan) and the feature each one drives

| Endpoint | Used for |
|---|---|
| `/exchanges` (all pages, cached daily) | F5: official domains, trust score, founding year |
| `/exchanges/{id}` | F5: detail for the closest match |
| `/search` | F6, F7: does this coin or token exist at all |
| `/coins/{id}/market_chart/range` | F6: real price range on the claimed date |
| `/coins/{id}/history` | F6: a single-day check |
| `/simple/price` (vs_currencies = the phone's local currency) | F4, F8: amounts in your currency |
| `/onchain/simple/networks/solana/token_price/{addresses}` | F4: values every token in the wallet, long-tail included |
| `/onchain/networks/solana/tokens/{address}/info` | F7: GT Score, mint and freeze authority, holders |
| `/onchain/networks/solana/tokens/{address}/pools` | F7: liquidity, pool age |
| `/onchain/networks/solana/tokens/{address}/top_holders` | F7: supply concentration |
| `/onchain/search/pools` | F7: impostors that share the symbol |
| `/coins/{id}` (platforms.solana) | F7, F9: canonical mint for named coins and for SKR |

Attribution "Data by CoinGecko" with a link appears on every screen that shows CoinGecko data, following the attribution guide.

### Solana integration

| What | How |
|---|---|
| Connect, sign | Seeker Connect (`com.solanamobile:seeker-connect`), chain `solana:devnet` by default, mainnet selectable |
| Sign-In With Solana | Signed when the trusted person is set up, so the guardian link is tied to the wallet |
| Cool-off Vault | Squads v4 (`SQDS4ep65T869zMMBKyuUq6aD6EgTu8psMjkvj52pCf`, confirmed live on devnet). Threshold 1. Owner has all permissions; trusted person has Vote only, which lets them cancel. `timeLock` set to 86,400 s, or 120 s in demo mode. Every step (create, deposit, request, cancel, execute) is a real transaction signed on the phone. |
| SKR | Mint looked up through CoinGecko; price shown; SKR can be sent from the vault |
| Seeker Genesis Token | Read from the wallet's token accounts; shows a "Seeker verified" badge |

### Permissions (all explained in onboarding, all optional except notifications)

| Permission | For |
|---|---|
| `READ_PHONE_STATE` | Know whether a call is active (F1) |
| Usage access (`PACKAGE_USAGE_STATS`, granted in settings) | See when a wallet app comes to the front (F1, F2) |
| Notification access (NotificationListenerService) | Read chat notifications from the allow-listed apps only (F2) |
| Display over other apps | Show the warning over the wallet (F4) |
| `POST_NOTIFICATIONS`, foreground service | Keep the guard running |
| `<queries>` for the wallet and remote-access package lists | F1, F3 |
| Camera (only when used) | Photograph a screen for F6 |

### Privacy rules (in the README and in onboarding)
- Message text, call state, contacts and screenshots never leave the phone.
- Only the specific link, coin name, token address or wallet address being checked goes to our backend.
- The chat pressure log keeps 24 hours on the device and can be wiped with one button.

## 3. Judge path (no second phone needed)

Judges install the APK and should see every feature in about 3 minutes:
1. Connect the wallet (Fake Wallet or a real one) and sign in. This is the required connect-and-sign flow.
2. **"Try it"** panel, clearly labelled as a demo. It fires the same code paths as the real triggers:
   - "Simulate a call", or call the phone for real.
   - "Paste a sample scam chat": shows real pattern matching on a real sample message.
   - Then open any wallet to see the warning.
3. Reality Check with ready-made samples: a fake exchange link, a fake-profit screenshot bundled in the app, and a real devnet or mainnet token. All results come from live CoinGecko data.
4. Vault on devnet with a 2-minute lock: create, deposit 0.1 SOL (devnet airdrop button), request a withdrawal, watch the countdown, execute.

Demo mode never fakes results. Only the trigger is simulated, and it's labelled.

## 4. Independent judge

- A separate agent that sees only: the verbatim track rubric (from the Superteam listing), the repo, build and test output, and screenshots. It never sees our own score estimates or this plan's targets.
- It scores 1–10 per criterion: Usefulness, CoinGecko data at work, Execution, Completeness (submission checklist), Solana integration, Design and demo, Seeker lens, plus the bonus items. It lists the top 3 fixes and any disqualifiers (leaked key, claimed but missing integration, broken wallet flow).
- Runs at every checkpoint below. Anything under 8, and any disqualifier, gets fixed before the next checkpoint.
- Device checks it can't run itself (no emulator here) are listed for you to run on a phone, and it scores Execution as unverified until you report back.

## 5. Schedule

| When (UTC) | Work | Checkpoint |
|---|---|---|
| Dec 10 | Toolchain, template build, backend skeleton with CoinGecko proxy + tests, app shell: connect, sign, Sign-In With Solana, wallet value | **C1** judge: baseline |
| Dec 11 | F1, F3, F4 (call guard, remote-access, warning over wallet); F2 chat listener + pattern rules + unit tests | — |
| Dec 12 | F5, F6, F7 Reality Check (backend + screens + OCR); share-sheet entry | **C2** judge: core features |
| Dec 13 | F8 Cool-off Vault on Squads devnet; SKR, Seeker Genesis Token; demo panel | — |
| Dec 14 | Landing page; polish, onboarding, attribution everywhere, release signing, GitHub release APK, README, screenshots, dApp Store prep | **C3** judge: full submission |
| Dec 15 | Fix list from C3, demo video (you record), final judge pass, submit by 18:00 UTC with 6 h margin | **C4** judge: final |

## 6. What you need to do

| When | What |
|---|---|
| Dec 10 | Approve this plan. Give the CoinGecko key to the backend: I'll show a secure form (it never goes in chat or in the repo). |
| Dec 11 | Install each test APK on your Android phone and run the checklist I send (call, chat, wallet warning). |
| Dec 13 | Create a free Cloudflare account and run `wrangler deploy` (I'll give one copy-ready command block), or pick another host. |
| Dec 14 | Make the GitHub repo public. |
| Dec 15 | Record the 3-minute demo from the script I write. Submit on Superteam Earn. |

## 7. Risks

| Risk | Mitigation |
|---|---|
| No emulator in the build environment, so live flows can't be tested here | Unit tests for all logic; you test each daily APK on a phone; judge marks anything unverified |
| Android blocks starting an activity from the background | "Display over other apps" permission plus a full-screen-intent notification as fallback |
| OEM battery killers stop the guard service | Foreground service, battery-optimisation prompt; the Seeker doesn't have aggressive killers |
| Squads transactions are complex to build on Android | Backend builds them with the official `@sqds/multisig` SDK (2.1.4); the phone only signs |
| Notification text differs per app | Rules run on title + text + big text; per-app fixtures in unit tests |
| Scope too big for 5 days | Cut order if behind: F6 photo capture (keep screenshot share) → mainnet toggle → SKR send (keep price) |
| CoinGecko rate limits | Server cache: exchanges 24 h, prices 60 s, onchain 60 s |
