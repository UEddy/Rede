# Reved privacy note

Reved reads your notifications so you never have to paste anything. That only works if you can trust it, so this note sets out what Reved reads, what it keeps, and what it sends.

## What never leaves your phone

- **Message and email text.** Reved checks notifications from chat and email apps with rules that run on the phone. The text is never sent anywhere.
- **Screenshots and photos.** Text recognition (Google ML Kit, bundled in the app) runs on the phone. If you allow photo access, it reads new screenshots and pictures saved from chat apps as they land; camera photos are never read. The picture is never uploaded.
- **Your contacts and calls.** Reved can tell whether a call is active. It doesn't read the number, the contact or the conversation.

## What Reved sends to its server

The server is the Reved API, which runs on Cloudflare Workers. It is the only server the app talks to. It forwards some requests to CoinGecko and to Solana.

| What | When | Why |
|---|---|---|
| A link's address | A link appears in a message or a new screenshot, or you check one | To compare its domain with the exchanges CoinGecko tracks |
| A token's address | A message or a new screenshot pushes a Solana token, or you check one | To read its pools, holders and settings from CoinGecko's onchain data |
| The coin, price, date and gain read from a screenshot or a message | A new screenshot or saved chat picture quotes profits, you check one, or a chat message quotes profits | To compare them with CoinGecko's price history |
| Your wallet address | You connect your wallet | To show what your wallet is worth, priced by CoinGecko |
| A signed sign-in message | You sign in with your wallet | To prove the wallet is yours. Reved never sees your keys |
| Vault keys and signed transactions | You use the Cool-off Vault | To build and send the vault's Solana transactions |

The server keeps no database of people. It caches CoinGecko answers for a few minutes. To stop abuse of the free test SOL, it keeps a few counters: whether a wallet (and a Seeker Genesis Token) already got its test SOL, for a year, and how many withdrawals a wallet started in the last hour. Wallet and token addresses in those counters are stored as keyed one-way hashes, never as addresses. Used sign-in codes are kept for 11 minutes so they can't be reused. There are no analytics, no ads, and no tracking.

## What Reved keeps on your phone

- Your settings, your trusted person's name and number, and your sign-in session.
- The last pushy message Reved spotted. It's kept so the warning can quote it, and each new one replaces it.
- The last 12 things checked for you (the app, the site, token or coin, and the result), listed on the Check tab.
- A count of what Reved checked and caught in the last 35 days, used for the weekly summary. Only the kind of event and its time are kept, not the content.
- The key that signs for your vault. It's encrypted with a key held in Android Keystore.

Uninstalling Reved deletes all of it.

## Permissions, and why each is needed

| Permission | Why |
|---|---|
| Notification access | To spot pressure and links in chat and email notifications |
| Usage access | To see when a wallet app comes to the front |
| Phone state | To tell whether a call is active |
| Display over other apps | To show the warning over your wallet |
| Photos (optional) | To read new screenshots and pictures saved from chat apps. Camera folders are skipped |
| Notifications | For warnings, breach alerts and the weekly summary |
| Run in the background and start at boot | To keep the guard running |
| Internet | To reach the Reved API |

The camera and photo picker are Android's own, so sharing or taking a picture needs no extra permission.

## The Cool-off Vault

The vault is a Squads v4 multisig on Solana devnet. The Reved server builds each transaction and pays the network fee, but it isn't a member of your vault and can't move your savings. Only you can start a withdrawal, and only your trusted person or you can cancel one.

## Data from CoinGecko

Prices, exchange lists and price history come from the CoinGecko API. The CoinGecko key stays on the server. It isn't in the app.
