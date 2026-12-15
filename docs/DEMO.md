# Rede demo script (about 3 minutes)

Record on a Seeker, or on any Android phone with Phantom or Solflare installed. The app has been tested end to end on an Android 17 phone with Phantom (see "Tested on a real phone" in the README). Four beats: a scam reaches the wallet, fake profits, savings that can't be rushed, and breach alerts. Spoken words are kept short on purpose: let the screens do the talking.

Before you start:

- Install the release APK from https://tryrede.vercel.app/reved.apk. If Play Protect says "App blocked to protect your device", turn off "Scan apps with Play Protect" in the Play Store (profile → Play Protect → ⚙) while you install, then turn it back on.
- In Phantom, turn on Testnet mode (Settings, Developer settings) so your wallet can own the devnet vault.
- If the usage access or notification access switch is greyed out, follow "Is the switch greyed out?" on the guard screen (tap the Pressure guard card on Home).
- Set up before you record, so the video skips Android's permission screens: sign in, name a trusted person ("Ada") on the guard screen, turn on the guard and allow each permission.
- Then, on the You tab, tap "Sign out", so the sign-in happens on camera. The permissions stay.
- If you have a second phone, install Rede there too and keep its guard on. Copy its Rede key from the bottom of its Vault tab ("Share my key"): you'll paste it as Ada's key in beat 3. The second phone also sends the scam message in beat 1.

Each shot gives what to do, then what to say over it.

---

## 1. A scam reaches the wallet (0:00 to 1:10)

**Do:** Open Rede and tap "Sign in". Pick your wallet and approve "Sign in with Solana" in it. Home shows the wallet's value, priced by CoinGecko, and, on a Seeker wallet that holds them, the Genesis Token and SKR (2 seconds). Record with that wallet if you can.

**Say:** "Crypto scams don't hack your wallet. They rush you into opening it yourself. This is Rede, real-time scam protection for Solana Seeker. I sign in with my wallet: one signature through Seeker Connect, no password."

**Do:** From the second phone, send this over WhatsApp or SMS: `Binance support: your account is frozen. Pay the 0.5 SOL unlock fee within 30 minutes at binance-support.net/verify`. With no second phone, tap "Try a sample scam message" on the guard screen instead. Show Rede's alert as it lands.

**Say:** "A message arrives: fake Binance support, a fee, a deadline. Rede read it as it landed, on the phone."

**Do:** Open Phantom. The Rede pause appears over it. Point at the quoted message, then "The link in that message" with CoinGecko's verdict, then the wallet's value and the three buttons.

**Say:** "I open my wallet, which is what the scammer wants. Rede steps in first. CoinGecko's list of exchanges says that link only imitates Binance. Here's what's at stake, and three ways out: call Ada, check what they sent, or lock my wallets for 10 minutes."

**Optional, if time allows:** Guard screen, "Try a slow scam, three messages": none of the three is a scam alone, and the third completes the opening of a pig-butchering scam.

## 2. Fake profits (1:10 to 1:40)

**Do:** Check tab, then **Profits screenshot**, then "Sample" under "Shown someone’s profits?". The screenshot shows SOLUSDT 20x, +696% from an entry at 182.40.

**Say:** "Scammers show off profits. Rede reads new screenshots on the phone and checks them against CoinGecko's price history. SOL never traded at 182.40 that day. And next to the gain it claims, Rede shows how far SOL really moved since then."

## 3. Savings that can't be rushed (1:40 to 2:35)

**Do:** Vault tab. Pick "2 min, to try it". Paste the second phone's Rede key as Ada's key, or leave it empty for a stand-in on this phone. Tap "Make my vault" and approve in your wallet. Show "Owner: Your wallet" and the value priced by CoinGecko.

**Say:** "One thing a scammer still can't rush: my savings. They sit in a Squads vault on Solana that my wallet owns. Every withdrawal waits, on-chain, and Ada can cancel it."

**Do:** Under "Take some out", tap "Start the wait" and approve it in your wallet. Tap "Send early": Solana runs the send as a dry run, with nothing to sign, and refuses. Then show Ada's phone (or the stand-in alert on this one): "A withdrawal is waiting". Cancel it there.

**Say:** "I start a withdrawal. Sending it early? Solana refuses. Ada's phone was told by itself, and one tap from her cancels it."

## 4. Breach alerts (2:35 to 2:50)

**Do:** Home, then the Breach alerts card. Scroll past the newest alert, marked "On Solana", to SafePal, marked "On your phone" if SafePal is installed. Open it: what happened, what to do, the scam messages to expect.

**Say:** "After a hack or a leak, the scam messages come next. Rede picks up new breaches from CoinGecko's news, tells me which ones touch my phone, and which fake messages to expect."

## Close (2:50 to 3:00)

**Say:** "Rede. Real-time scam protection for Solana Seeker, with data from CoinGecko."

---

## If something goes wrong while recording

- **No pause over the wallet:** check that usage access and "display over other apps" are allowed on the guard screen, and that the guard is on.
- **No alert for the sample message:** notifications for Rede must be allowed.
- **No "withdrawal is waiting" alert:** devnet can take a few seconds to confirm. Rede checks again for about 20 seconds, and the guard checks once a minute after that.
- **Vault says devnet isn't answering:** wait a minute and try again. The server pays the fee from its devnet balance (`/v1/vault/info` shows it).
- **Vault says your wallet didn't connect on devnet:** turn on Testnet mode in Phantom and try again, or tap "Use a Rede key on this phone instead".
- **Vault creation is refused for 10 minutes:** each wallet can create one vault every 10 minutes. Use the vault you already made.
