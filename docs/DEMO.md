# Reved demo script (about 3 minutes)

Record on a Seeker, or on any Android phone with Phantom or Solflare installed. Before you start:

- Install the release APK from https://reved-api.eddyudotong.workers.dev/reved.apk and sign in with your wallet.
- On the Guard tab, name a trusted person ("Ada"), then turn on the guard and allow each permission.
- Clear any old demo message (Guard tab, "Forget this message").
- In Phantom, turn on Testnet mode (Settings, Developer settings) so your wallet can own the devnet vault. Get free devnet SOL at faucet.solana.com if you want to show a deposit.
- If the notification access switch is greyed out, follow "Is the switch greyed out?" on the Guard tab.

Each shot gives what to do, then what to say over it.

---

## 1. The hook (0:00 to 0:15)

**Do:** Show the Home screen with "What a scammer is after" and the wallet's value.

**Say:** "Every crypto scam has the same move: rush you. 'Send now.' 'Pay the fee to withdraw.' 'Support needs your phrase.' Reved notices the pressure and gives you the time back."

## 2. A scam message arrives (0:15 to 0:40)

**Do:** Guard tab, then "Try a sample scam message". The message reads: "Binance support: your account is frozen. Pay the 0.5 SOL unlock fee within 30 minutes at binance-support.net/verify". Show the notification Reved raises.

**Say:** "Reved reads chat and email notifications on the phone: WhatsApp, Telegram, Gmail and the rest. You never paste anything. It spotted fake support and a fee to unlock. It also checked the link against every exchange CoinGecko tracks: binance-support.net isn't Binance."

## 3. The wallet opens under pressure (0:40 to 1:10)

**Do:** Open Phantom. The Reved pause appears over it. Point at the quoted message, the wallet's value priced by CoinGecko, and the three buttons.

**Say:** "Now I open my wallet, which is exactly what the scammer wants. Reved steps in first. It quotes the message, shows what's at stake, priced by CoinGecko, and gives me three ways out: call Ada, check what they sent me, or lock my wallets for 10 minutes."

**Do:** Tap "Check what they sent me". The site check opens with the look-alike verdict.

**Optional:** Guard tab, "Simulate a call for 2 minutes", then open the wallet. The same pause appears with "You're on a call".

## 4. Fake profits (1:10 to 1:40)

**Do:** Check tab, then "Sample" under "Someone showed you their profits?". This is a SOLUSDT 20x screenshot showing +695% from an entry at 182.40.

**Say:** "Scammers send screenshots of huge profits. With photo access on, Reved reads new screenshots and saved chat pictures by itself. Here I use the built-in sample. It reads them on the phone, so the picture never leaves it, and checks every number against CoinGecko's price history. SOL never traded at 182.40 on the date in the screenshot: the real range was under 61 dollars. And at 20x leverage, the gain on the screen needs a move SOL never made."

**Optional, 15 seconds:** On geckoterminal.com, open "New pools" for Solana and copy a pump.fun token that's a few minutes old. Paste it in the Check tab ("Website or token").

**Say:** "Or they push a token: 'CA: … buy before it pumps'. Reved reads CoinGecko's onchain data for it. This one started trading minutes ago, with a few hundred dollars in its pools. Rushing someone into a token like that is the scam."

## 5. The Cool-off Vault (1:40 to 2:30)

**Do:** Vault tab, "Make my vault". Approve in your wallet. Show "Owner: Your wallet", the balance and its value from CoinGecko. Optionally add 0.1 SOL with "Add SOL from your wallet".

**Say:** "Even if a scammer talks you past every warning, there's one thing they can't rush: the vault. No app can freeze a wallet, so my savings move into a Squads v4 vault on Solana, and my own wallet owns it. Every withdrawal waits. It's 24 hours for real, 2 minutes in this demo. Ada can cancel it from her own phone."

**Do:** Start a withdrawal and approve it in your wallet. Show the countdown. Tap "Send" early: it's refused. Tap "Tell Ada" to show the share sheet, then "Cancel as Ada".

**Say:** "I try to send early: Solana refuses, because the wait is enforced on-chain, not by the app. Ada gets a link, and one tap cancels it. Not even I can make the wait shorter."

## 6. Staying ahead (2:30 to 2:50)

**Do:** Home: show "Your week", then tap "Breach alerts" and open the SafePal alert with its "On your phone" badge.

**Say:** "After every hack, scammers follow up with fake refunds. Reved tells you what really happened, what to do and what to expect, and flags the ones that touch apps on your phone. Every week it shows what it caught."

## 7. Close (2:50 to 3:00)

**Do:** Back to Home.

**Say:** "Reved. Scammers rush you; Reved gives you the time back. Built for Seeker, with data from CoinGecko."

---

## If something goes wrong while recording

- **No pause over the wallet:** check that usage access and "display over other apps" are allowed on the Guard tab, and that the guard is on.
- **Vault says devnet isn't answering:** wait a minute and try again. The server pays the fee from its devnet balance (`/v1/vault/info` shows it).
- **Vault says your wallet didn't connect on devnet:** turn on Testnet mode in Phantom and try again, or tap "Use a Reved key on this phone instead".
- **Vault creation is refused for 10 minutes:** each wallet can create one vault every 10 minutes. Use the vault you already made.
