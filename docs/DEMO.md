# reved demo script (about 3 minutes)

Record on a Seeker, or on any Android phone with Phantom or Solflare installed. Four beats: sign in, a scam arrives, fake profits, and savings that can't be rushed.

Before you start:

- Install the release APK from https://reved-api.eddyudotong.workers.dev/reved.apk. Don't sign in yet: the sign-in is part of the video.
- In Phantom, turn on Testnet mode (Settings, Developer settings) so your wallet can own the devnet vault.
- If the notification access switch is greyed out, follow "Is the switch greyed out?" on the Guard tab.
- Set up the guard before you record, so the video doesn't spend time on Android permission screens: sign in once, name a trusted person ("Ada") on the Guard tab, turn on the guard and allow each permission. Then clear reved's storage, or reinstall and allow the permissions again, so the video starts at sign-in. If that is too fiddly, keep the setup and start the video at Home, with a five-second shot of the Guard tab showing each permission ticked.

Each shot gives what to do, then what to say over it.

---

## 0. Sign in with the Seeker wallet (0:00 to 0:25)

**Do:** Open reved. Tick the box on "Before you start" and tap "Agree and continue". On Welcome, tap "Sign in with your wallet" and approve in the wallet. Home shows the wallet's value, the Seeker Genesis Token and SKR in your currency.

**Say:** "Crypto scams don't hack your wallet. They rush you into opening it yourself. reved is real-time scam protection for Solana Seeker. I sign in with my wallet through Sign-In With Solana, and reved sees my Seeker Genesis Token and my SKR, priced by CoinGecko. If someone airdrops me a fake SKR, it says so right here."

## 1. A scam arrives (0:25 to 1:15)

**Do:** Guard tab, "Try a slow scam, three messages". Let the three messages arrive. The notification comes with the third.

**Say:** "Most scams don't start with a demand. A wrong number. Then warmth. Then an uncle who trades crypto. None of these messages is a scam alone, so a filter that reads one message at a time misses it. reved remembers which tactics each chat has used, only as labels, never the text, and the third message completes the opening of a pig-butchering scam. It warns me now, weeks before the ask for money."

**Do:** Tap "Try a sample scam message". Show the notification: fake support, a fee to unlock, and a link.

**Say:** "And the loud kind: fake Binance support, a fee, a deadline. reved also checked the link against the exchanges CoinGecko tracks: binance-support.net isn't Binance."

**Do:** Open Phantom. The reved pause appears over it. Point at the quoted message, then the card under it, "The link in that message", with CoinGecko's verdict and credit, then the wallet's value and the three buttons. (A message that pushes a token gets "The coin in that message" instead, with the coin's age and pool liquidity from CoinGecko's onchain data.)

**Say:** "Now I open my wallet, which is what the scammer wants. reved steps in first: it quotes the message, and right here, CoinGecko says that link isn't any exchange it tracks. It shows what's at stake, and gives me three ways out. Call Ada, check what they sent me, or lock my wallets for 10 minutes."

**Optional:** Guard tab, "Simulate a call for 2 minutes", then open the wallet. The same pause appears with "You're on a call".

## 2. Fake profits (1:15 to 1:45)

**Do:** Check tab, then "Sample" under "Someone showed you their profits?". The screenshot shows SOLUSDT 20x, +695% from an entry at 182.40.

**Say:** "Scammers send screenshots of huge profits. With photo access on, reved reads new screenshots and saved chat pictures by itself, on the phone, so the picture never leaves it. Then it checks the numbers against CoinGecko's price history. SOL never traded at 182.40 on that date. And at 20x, that gain needs a move SOL never made."

## 3. Savings that can't be rushed (1:45 to 2:45)

**Do:** Vault tab. Pick "2 min, to try it" and tap "Make my vault". Approve in your wallet. Show "Owner: Your wallet" and the balance priced by CoinGecko. A Seeker Genesis Token, or 1,000 SKR or more in the wallet, gets 0.05 test SOL.

**Say:** "If a scammer talks me past the warnings, there's one thing they still can't rush. My savings sit in a Squads v4 vault on Solana that my own wallet owns. Withdrawals wait: 24 hours for real savings, 2 minutes for this video. The wait is on-chain, so nobody can skip it, reved included."

**Better, with a second phone:** install reved on it, copy its reved key from the bottom of its Vault tab, and paste it as Ada's key before "Make my vault". Keep reved's guard on there so it checks every minute. Then film both phones: the alert lands on Ada's phone and she cancels there.

**Do:** Start a withdrawal and approve it in your wallet. Within a few seconds, the "A withdrawal is waiting" alert arrives. Tap "Try to send it now": Solana refuses, and the app shows why. Then tap "Cancel as Ada".

**Say:** "I start a withdrawal, and Ada's phone is told by itself. Here the stand-in for Ada lives on my phone so I can show it, but on her own phone she gets the same alert without me sending anything. I try to send early, and Solana refuses. One tap from Ada and it's cancelled. If I lose this phone, my wallet still owns the vault, and signing in on a new phone finds it again."

## Close (2:45 to 3:00)

**Do:** Home: show "Your week", then back to the top.

**Say:** "reved. Real-time scam protection for Solana Seeker, with data from CoinGecko."

---

## If something goes wrong while recording

- **No pause over the wallet:** check that usage access and "display over other apps" are allowed on the Guard tab, and that the guard is on.
- **No slow-scam alert:** notifications for reved must be allowed. Tap "Try a slow scam" again; it starts over.
- **No "withdrawal is waiting" alert:** devnet can take a few seconds to confirm. reved checks again for about 20 seconds, and the guard checks once a minute after that.
- **Vault says devnet isn't answering:** wait a minute and try again. The server pays the fee from its devnet balance (`/v1/vault/info` shows it).
- **Vault says your wallet didn't connect on devnet:** turn on Testnet mode in Phantom and try again, or tap "Use a reved key on this phone instead".
- **Vault creation is refused for 10 minutes:** each wallet can create one vault every 10 minutes. Use the vault you already made.
