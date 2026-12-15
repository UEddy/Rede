# Rede privacy note

Rede reads your notifications so you never have to paste anything. That only works if you can trust it, so this note sets out what Rede reads, what it keeps, and what it sends.

## What never leaves your phone

- **Message and email text.** Rede checks notifications from chat and email apps with rules that run on the phone. The text is never sent anywhere.
- **Screenshots and photos.** Text recognition (Google ML Kit, bundled in the app) runs on the phone. If you allow photo access, it reads new screenshots, pictures saved from chat apps and pictures in the Downloads folder as they land; camera photos are never read. The picture is never uploaded.
- **Your contacts and calls.** Rede can tell whether a call is active. It doesn't read the number, the contact or the conversation.

## What Rede sends to its server

The server is the Rede API, which runs on Cloudflare Workers. It is the only server the app talks to. It forwards some requests to CoinGecko and to Solana. To see how old a site is, it also asks that domain's registry for the date it was registered, using RDAP, the public lookup for domain records. Only the domain name is sent, for example binance-support.net.

| What | When | Why |
|---|---|---|
| A link's address | A link appears in a message or a new screenshot, or you check one | To compare its domain with the exchanges CoinGecko tracks |
| A token's address | A message or a new screenshot pushes a Solana token, or you check one | To read its pools, holders and settings from CoinGecko's onchain data |
| What you report as a scam | You tap "Report as a scam", as a Seeker owner | To show other people's checks how many Genesis Token holders and SKR wallets reported that site or address |
| A wallet address someone gave you | A message pushes a Solana address that isn't a token, or you check one | To read its history from Solana, and its transfers and trading profit from CoinGecko's wallet data |
| The coin, price, date and gain read from a screenshot or a message | A new screenshot or saved chat picture quotes profits, you check one, or a chat message quotes profits | To compare them with CoinGecko's price history |
| The coin a message offers and the price it asks | A chat message or screenshot offers a coin at its own price ("OTC", "presale", "discount"), or you paste one in Check | To compare it with CoinGecko's live price |
| Your currency (USD, EUR and so on) | Any check or value shown in your currency | To price things in your currency |
| Your wallet address | You connect your wallet | To show what your wallet is worth, priced by CoinGecko |
| A signed sign-in message | You sign in with your wallet | To prove the wallet is yours. Rede never sees your keys |
| Public keys (your wallet's, and your and your trusted person's Rede keys) and signed transactions | You use the Cool-off Vault | To build and send the vault's Solana transactions, and to tell a trusted person's phone when a withdrawal is waiting. Private keys never leave the phone |

The server keeps no database of people. It caches CoinGecko answers for between a minute and a day (the list of exchanges for a day). It keeps a few records in a Cloudflare Durable Object: whether a wallet (and a Seeker Genesis Token) already got its test SOL, for a year; how many test vaults were made today, in total, from each network address, by each Seeker Genesis Token and by SKR holders, and whether a wallet made one in the last 10 minutes; how many withdrawals a wallet started in the last hour; how many vault steps each network address sent in the last hour; which sites and Solana addresses Seeker owners reported as scams, for 90 days, with one keyed hash per reporting wallet or Genesis Token, and how many reports each made today; how many site, token, wallet, offer and profit checks came in the last 10 minutes, counted per signed-in wallet (with a shared cap per network address) or per network address when not signed in; and, for a year, which vaults name each trusted person's Rede key, so their phone can be told when a withdrawal is waiting, and which vaults each owner's wallet made, so a new phone can find them again; and, for three weeks, breach headlines picked up from CoinGecko's news (no personal data). Wallet addresses, Rede keys, token addresses and network addresses in those counters are stored as keyed one-way hashes, never in the clear. Vault addresses are public on Solana already. Used sign-in codes are kept for 11 minutes so they can't be reused. There are no analytics, no ads, and no tracking.

## What Rede keeps on your phone

- Your settings, your trusted person's name and number, and your sign-in session. The session token is encrypted with a key held in Android Keystore.
- The last pushy message Rede spotted. It's kept so the warning can quote it, and each new one replaces it.
- For slow scams, which quiet tactics each chat has used (the kind of cue and its time, under a one-way hash of the app and chat name, never the message or the name), kept for a year, for up to 300 chats.
- A message whose check failed because the phone was offline, kept for up to an hour (at most 10) so the check can be tried again.
- The last 12 things checked for you (the app, the site, token or coin, and the result), listed on the Check tab.
- Which withdrawals from vaults you guard Rede already told you about, so it tells you once.
- Which breach alerts it already told you about, when a remote-control app was last open, when your last call started and ended (never the number), and when you agreed to these terms.
- A count of what Rede checked and caught in the last 35 days, used for the weekly summary. Only the kind of event and its time are kept, not the content.
- The key that signs for your vault. It's encrypted with a key held in Android Keystore.

Uninstalling Rede deletes all of it.

## Permissions, and why each is needed

| Permission | Why |
|---|---|
| Notification access | To spot pressure and links in chat and email notifications |
| Usage access | To see when a wallet app comes to the front |
| Phone state (optional) | To notice calls on hold; without it, calls are noticed from the sound mode |
| Display over other apps | To show the warning over your wallet |
| Photos (optional) | To read new screenshots, pictures saved from chat apps and downloaded pictures. Camera folders are skipped |
| Notifications | For warnings, breach alerts and the weekly summary |
| Run in the background and start at boot | To keep the guard running |
| Internet | To reach the Rede API |

The camera and photo picker are Android's own, so sharing or taking a picture needs no extra permission.

## The Cool-off Vault

The vault is a Squads v4 multisig on Solana devnet. The Rede server builds each transaction and pays the network fee, but it isn't a member of your vault and can't move your savings. Only you can start a withdrawal, and only your trusted person or you can cancel one.

## Data from CoinGecko

Prices, exchange lists and price history come from the CoinGecko API. The CoinGecko key stays on the server. It isn't in the app.
