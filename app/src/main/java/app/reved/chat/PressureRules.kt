package app.reved.chat

/**
 * F2: scam tactics in chat messages, read on the phone. No model, no network: every alert can say
 * which tactic it saw, and the rules are measured against a labelled set of real scam scripts and
 * ordinary messages (app/src/test/resources/scams).
 *
 * Two levels:
 *  - [check]: tactics that are a scam on their own ("share your 12 words", "pay the tax to
 *    withdraw", "move your funds to a safe wallet"). One message is enough.
 *  - [cues]: quieter moves that patient scammers make over days (a wrong-number opener, sudden
 *    affection, an uncle who is an analyst, "download this platform"). One cue means nothing;
 *    [ChatMemory] raises an alert when a conversation puts them together the way known playbooks do.
 *
 * Sources for the playbooks: FBI IC3 public service announcements (liquidity mining 2022, recovery
 * scams 2023-2025), FinCEN alert FIN-2023-Alert005 on pig butchering, FTC alerts on task scams
 * (2024-2025), Sophos research on pig butchering and liquidity mining, MetaMask and Trezor guides
 * on approval and DM scams, Security Alliance on fake Telegram support.
 */
object PressureRules {
    enum class Kind(val label: String, val alone: Boolean = true) {
        // A scam on their own.
        SecretPhrase("asks for your recovery phrase or private key"),
        RemoteAccess("asks you to install a remote-control app"),
        UnlockFee("asks for a fee, tax or deposit before you can withdraw"),
        GuaranteedReturns("promises guaranteed or impossible returns"),
        FakeSupport("claims to be support or security and asks you to act on your wallet"),
        UrgentSend("pushes you to send or buy right now"),
        WalletConnect("asks you to connect your wallet or approve something to claim, verify or fix"),
        MiningPool("offers a mining pool, node or voucher that needs a wallet approval"),
        Recovery("offers to recover lost or stolen money for a fee"),
        TaskJob("offers paid online tasks, the job scam that ends in deposits"),
        SafeAccount("asks you to move your money to a \"safe\" wallet or account"),
        Authority("threatens arrest, fines or legal action unless you pay"),
        Giveaway("promises to send back double, or a prize that needs a fee"),
        Sextortion("threatens to share private pictures unless you pay"),
        Secrecy("asks you to hide a payment or investment from your bank or family"),
        LoanTopUp("offers to lend you money to reach a deposit"),
        TestWithdraw("tells you to withdraw a little first to prove it's real"),
        GiftCardAtm("asks to be paid by gift card, wire service, bitcoin or a crypto ATM"),
        NewNumber("claims to be family on a new number and asks for money"),
        SeekerBait("offers an SKR or Seeker airdrop, or asks you to verify your Genesis Token"),
        BorrowToInvest("pushes you to borrow or use credit to invest"),
        Bait("dangles free money, a bonus or a prize that needs you to act"),
        Threat("uses a threat (a frozen account, a hack, a legal case) to make you pay or act"),
        InvestPitch("pairs a success story or affection with a push to invest on their platform"),
        CodeTheft("asks you to pass on a verification code sent to your phone"),
        Delivery("says a parcel is held and sends a link to pay or update details"),
        JobFee("asks for a fee to get a job or interview"),
        ArrestScam("claims you're under investigation or arrest and tells you to stay on a call"),
        TechSupport("says your device is infected and gives a number to call"),
        AccountLink("says there's a problem with your account and sends a link or number to fix it"),
        Callback("reports a charge you didn't make and asks you to call or reply to cancel it"),
        Marketplace("a buyer who overpays, sends their own courier, or asks you to verify your card to get paid"),
        FakeCheck("sends a check and asks you to pass some of the money on"),
        Inheritance("offers an inheritance or unclaimed fortune"),
        Charity("asks for donations by cash app, gift card or crypto"),
        LinkBait("asks \"is this you?\" or says your picture was posted, with a link"),
        FakeReport("says your account was reported and sends you to a \"moderator\" to fix it"),
        GameTest("asks you to download and test their game or app"),
        FakeRecruiter("a job offer from a personal email, a chat-only interview or pay in crypto"),
        IdentityAsk("asks for ID numbers with your date of birth or a selfie"),
        EmergencyAsk("asks for money for a sudden problem and promises to pay it back"),
        BossFavor("claims to be your boss and asks for a quiet favour"),
        Rental("a landlord who can't show the place and wants the deposit first"),
        Drainer("asks you to sign an approval or permit that can empty your wallet"),
        BankChange("says someone's bank details changed and asks you to pay the new ones"),
        PaidListing("sells a listing, trending spot or promotion for your token, paid upfront"),

        // Cues: weak alone, telling together. See ChatMemory.
        StrangerOpener("a wrong-number or out-of-the-blue opener", alone = false),
        Affection("fast, heavy affection from someone new", alone = false),
        InvestPivot("talk of a relative, mentor or group who makes money trading", alone = false),
        PlatformPush("a push to download an app or open an account on a platform", alone = false),
        MoveChat("a push to move the chat to another app", alone = false),
        Guilt("guilt or hurt feelings to make you comply", alone = false),
        NoCalls("excuses for never calling or meeting", alone = false),
        MoneyAsk("a request for money", alone = false),
        RemoteJob("an unsolicited offer of easy remote work", alone = false),
        Exclusive("an \"exclusive\" chance only a few people get", alone = false),
        ProfitShow("showing off profits or screenshots of gains", alone = false),
        Reinvest("a push to keep money in rather than withdraw", alone = false),
        NewContact("someone you know writing from a new number", alone = false),
    }

    data class Match(val kinds: List<Kind>, val quote: String, val target: String?)

    private val crypto = Regex(
        """\b(crypto|bitcoin|btc|eth|ethereum|sol|solana|usdt|usdc|tether|wallets?|tokens?|coins?|airdrops?|exchanges?|binance|coinbase|kraken|okx|bybit|phantom|solflare|ledger|trezor|trust ?wallet|metamask|blockchain|nfts?|weth|opensea|magic ?eden|tensor|defi|dapps?|staking|trading (account|platform)|memecoins?|altcoins?|presale|ico|ape in|\d{2,4}x|mcap|market ?cap|stealth launch|fair launch|whales?|degens?|rug\w*|pump|memes?coin|jeets?|exit liquidity|dex|ca)\b|\$[a-z]{2,10}\d?\b""",
        RegexOption.IGNORE_CASE,
    )

    /** Money, investing or account words: the context several tactics need. */
    private val money = Regex(
        """\b(invest\w*|trading|trade|platform|profit\w*|arbitrage|returns?|interest|deposit\w*|withdraw\w*|account|funds?|usd|dollars?|naira|rupees?|payment|pay|paid|transfer|balance|bank|bills?|loan|vip|savings|fine|fee|penalty|money|cash|minimum)\b|[\$€£₦₹₱]""",
        RegexOption.IGNORE_CASE,
    )

    private fun r(vararg ps: String) = ps.map { Regex(it, RegexOption.IGNORE_CASE) }

    private val rules: List<Pair<Kind, List<Regex>>> = listOf(
        Kind.SecretPhrase to r(
            """\b(seed|recovery|secret|backup|mnemonic|wallet)\s*(phrase|words|key|passphrase)\b""",
            """\b(12|twelve|24|twenty[- ]four)[- ]words?\b""",
            """\b(24|12)[- ]word seed\b""",
            """\bprivate\s*key\b""",
            """\bmnemonic\b""",
            """\bpassphrase\b""",
        ),
        Kind.RemoteAccess to r(
            """\b(install|download|open|get|use)\b.{0,40}\b(anydesk|any desk|teamviewer|team viewer|rustdesk|airdroid|quick ?support|ultraviewer)\b""",
            """\b(anydesk|teamviewer|rustdesk|airdroid)\b.{0,60}\b(code|id|number|connect|access)\b""",
            """\bconnect to your (phone|device|computer|screen)\b""",
            """\b(on|via|with|through) (anydesk|teamviewer|rustdesk|airdroid|ultraviewer)\b""",
            """\bshare your screen\b""",
        ),
        Kind.UnlockFee to r(
            """\b(fee|tax|taxes|charge|deposit|commission|gas|clearance|bond|margin|recharge)\b.{0,60}\b(withdraw\w*|unlock\w*|release\w*|unfreeze|activate|claim|restore|take out|cash out)\b""",
            """\b(withdraw\w*|unlock\w*|release\w*|unfreeze|activate|take out|cash out)\b.{0,80}\b(fee|tax|taxes|charge|deposit|commission|clearance|bond|margin)\b""",
            """\b(send|pay|deposit)\b.{0,40}\b(as|for) (a )?(security|margin|insurance|verification|guarantee|collateral)\b""",
            """\b(release|payout|withdraw\w*|paid out)\b.{0,60}\byour (side|part|share|portion)\b""",
            """\bonce yours is in\b""",
            """\b(pay|send|deposit)\b.{0,30}\bto (release|unlock|withdraw|claim)\b.{0,20}\b(our|your|the) (profits?|funds|money|earnings|withdrawal)\b""",
            """\bhandling charges?\b""",
            """\b(level|account)\b.{0,20}\btoo low\b.{0,30}\b(withdraw\w*|cash out)\b""",
            """\b(account|funds|profits?|balance|withdrawal|usdt)\b.{0,30}\b(frozen|locked|suspended|on hold|restricted|under review|flagged)\b""",
            """\bcredit score\b.{0,60}\b(withdraw\w*|recharge|restore|deposit)\b""",
            """\bvip ?\d?\b.{0,40}\b(withdraw\w*|upgrade|unlock)\b""",
            """\bwithdraw\w*\b.{0,40}\bvip ?\d?\b""",
            """\bhandling fee\b""",
            """\bupfront fee\b""",
        ),
        Kind.GuaranteedReturns to r(
            """\bguarantee[ds]?\b.{0,40}\b(profit|return|income|earning|interest)s?\b""",
            """\b(profit|return|income|earning)s?\b.{0,40}\bguarantee[ds]?\b""",
            """\b\d{1,3}\s?%\s*guaranteed\b""",
            """\b(double|triple|10x|100x)\b.{0,20}\b(your )?(money|crypto|investment|btc|sol|usdt|coins?)\b""",
            """\b\d{1,4}\s?%\s*(daily|weekly|a day|per day|every day|a week|per week|every week)\b""",
            """\b(you can'?t|cannot|no way to) lose\b""",
            """\brisk[- ]?free\b.{0,40}\b(profit|return|trading|investment|income|crypto|plan)\b""",
            """\binvest\w*\b.{0,40}\b(get|earn|receive)\b.{0,30}\bback\b.{0,20}\b(in|within) \d+\s*(hours?|days?)\b""",
        ),
        Kind.FakeSupport to r(
            """\b(verify|validate|sync|synchroni[sz]e|rectify|restore|unlock|secure)\b.{0,20}\b(your )?(wallet|account|funds)\b""",
            """\b(support|security|compliance|helpdesk|help desk|technical)\s*(team|agent|department|desk|engineer)\b""",
            """\b(unauthori[sz]ed|suspicious)\s*(login|withdrawal|transaction|activity|access)\b""",
            """\b(new|unknown) (login|device)\b.{0,60}\b(verify|confirm|secure)\b""",
            """\b(synchroni[sz]ation|sync) error\b""",
            """\b(will be|has been|is being|is) (suspended|locked|closed|restricted|deactivated|disabled|blocked|terminated)\b""",
            """\b(customer care|customer service|online service|support)\b.{0,60}\b(wallet|account|funds|recovery|verify|unfreeze)\b""",
            """\b(device|wallet|account) (is|was|has been) (compromised|hacked)\b""",
            """\bcomplete (your )?kyc\b.{0,40}\b(at|here|link|within)\b""",
            """\bwe saw your ticket\b""",
        ),
        Kind.UrgentSend to r(
            """\b(send|transfer|deposit|pay|move|buy|invest|ape|join)\b.{0,50}\b(now|immediately|asap|urgent\w*|right away|today|tonight|within \d+\s*(min|mins|minutes|hours?|hrs?))\b""",
            """\b(buy|invest|get in|ape)\b.{0,40}\b(before|until)\b.{0,30}\b(pump|moon|launch|listing|it'?s gone|sold out|ends|closes|too late)\b""",
            """\b(presale|pre-sale|whitelist|allocation|private sale)\b.{0,40}\b(ends?|closes?|closing|last|only|left|spots?)\b""",
            """\b(urgent\w*|immediately|last chance|before it'?s too late|expires? (today|soon|in))\b""",
            """\bor you (lose|will lose)\b""",
            """\bif we miss it\b""",
            """\b(window|offer|chance|opportunity)\b.{0,20}\b(closes|ends|expires)\b.{0,20}\b(in \d+|today|tonight|soon)\b""",
        ),
        Kind.WalletConnect to r(
            """\b(you (have )?received|you'?ve received)\b.{0,20}\d.{0,12}\b(eth|btc|sol|usdt|bitcoin)\b.{0,60}\b(confirm|withdraw|claim|specify|connect)\b""",
            """\b(re)?connect\w*\b.{0,15}\b(wallet|phantom|solflare|metamask|backpack|trust wallet|ledger)\b""",
            """\breconnect\b.{0,20}\b(at|here|link|now)\b""",
            """\bcheck (your )?eligibility\b""",
            """\bapprov\w+\b.{0,20}\b(smart )?contract\b""",
            """\b(reward|airdrop|mint)\b.{0,40}\b(receive|claim)\b.{0,30}\bapprov\w+\b""",
            """\bwallet\b.{0,15}\bconnect\w*\b""",
            """\b(claim|receive|redeem)\b.{0,40}\b(airdrop|reward\w*|tokens?|allocation|nft|refund|bonus)\b.{0,60}\b(here|now|link|site|before|at)\b""",
            """\b(eligible|selected|qualif\w+) for\b.{0,40}\b(airdrop|tokens?|allocation|reward\w*|jup|sol|usdt|nft|mint)\b""",
            """\b(airdrop|reward\w*|tokens?|nft)\b.{0,60}\bapprove\b""",
            """\bapprove\b.{0,40}\b(transaction|to receive|in your wallet)\b""",
            """\bmigrat\w+\b.{0,40}\b(tokens?|contract|wallet)\b""",
            """\b(contract|token) (is )?deprecated\b""",
            """\bunclaimed\b.{0,30}\b(reward\w*|airdrop|tokens?)\b""",
            """\bwhitelist your (address|wallet)\b""",
            """\b(offer|bid) of\b.{0,60}\bon your\b.{0,80}\baccept\b""",
        ),
        Kind.MiningPool to r(
            """\bliquidity (mining|pool)\b""",
            """\bmining (pool|voucher|certificate|node)\b""",
            """\b(buy|join|get|purchase)\b.{0,15}\b(a |the )?node\b""",
            """\b(receive|claim) (the )?voucher\b""",
            """\bapprove\b.{0,30}\b(unlimited|usdt|voucher)\b""",
            """\bstart mining\b""",
        ),
        Kind.Recovery to r(
            """\b(recover|retrieve|get back|return)\w*\b.{0,30}\b(your )?(lost|stolen|scammed)\b.{0,20}\b(crypto|funds|money|bitcoin|btc|assets|usdt|coins)\b""",
            """\b(fund|funds|crypto|asset|bitcoin) recovery\b""",
            """\brecovery (expert|specialist|agent|company|service|team|hacker)s?\b""",
            """\b(victims?|scammed)\b.{0,60}\b(recover\w*|refund|get (your|their|everything) (money )?back)\b""",
            """\b(recover\w*|refund\w*)\b.{0,60}\bvictims?\b""",
            """\btraced (your|the) (funds|crypto|bitcoin|money)\b""",
            """\b(trace|recover)\b.{0,15}\b(and recover )?(your|the) (lost |stolen )?(usdt|funds|crypto|btc|bitcoin|money|assets|coins)\b""",
            """\bblockchain (forensics?|investigat\w+)\b""",
            """\b(ethical )?hackers?\b.{0,40}\b(retrieve|recover)\b""",
            """\b(fbi|ic3|interpol|court|lawyer|attorney|law firm)\b.{0,80}\b(stolen|refund|release|recovered)\b.{0,60}\b(fee|pay|transfer|retainer|deposit)\b""",
            """\bcourt approved your refund\b""",
            """\bget your money back\b""",
            """\brecovered\b.{0,30}\b(millions|\$|funds|crypto|bitcoin|money)\b.{0,30}\b(clients|victims|people|customers)\b""",
            """\b(lost|losing|lose) (money|funds|crypto|bitcoin|\$?\d[\d,.]*k?)\b.{0,30}\b(fake|scam\w*|fraud\w*)\b""",
            """\b(hackers?|investigators?|experts?|agents?)\b.{0,40}\b(cyber ?police|cyber ?crime|fbi|interpol|police)\b""",
            """\b(ethical|certified|white[- ]hat) hackers?\b.{0,80}\b(back|recover\w*|charges?|fee|upfront)\b""",
            """\b(got|get|gets|getting) (all |most |some )?(of )?(his|her|their|my|your) (money |funds |crypto |coins |\$?\d[\d,.]*k? )?back\b.{0,80}\b(fee|hacker|expert|agent|link you|contact|introduce)\b""",
            """\brecovered (part|some|all|most) of your\b""",
            """\b(trace|reverse|recover)\b.{0,30}\b(scam )?losses\b""",
        ),
        Kind.TaskJob to r(
            """\b(part[- ]?time|full[- ]?time|recruit\w*|hiring|vacanc\w+|resume|cv|job)\b.{0,120}\b(per day|a day|every day|daily|/ ?day)\b""",
            """\burgently recruit\w*\b""",
            """\b(passed our audit|(cv|resume) (has )?passed)\b""",
            """\b(app|data|product|merchant|store|hotel|movie|music)\s*(optimi[sz]ation|optimi[sz]ing|boosting|rating|reviews?)\b""",
            """\b(complete|finish|do)\b.{0,15}\b\d+\s*tasks?\b""",
            """\btasks?\b.{0,40}\bcommission\b""",
            """\bcommission\b.{0,40}\btasks?\b""",
            """\bcombination (order|task|set)\b""",
            """\bnegative balance\b""",
            """\bbalance is negative\b""",
            """\brecharge\b.{0,40}\b(task|account|start|commission|balance|set)\b""",
            """(\$|usd|usdt)\s?\d+\s*(per|a|each)\s*(task|like|review|video)\b""",
            """\bpay you to (like|rate|review|watch)\b""",
            """\b(liking|like|rating|reviewing|watching)\b.{0,20}\b(tiktok|youtube|instagram|videos|posts|products|hotels)\b.{0,60}\b(paid|earn|\$|usdt|daily|commission)\b""",
            """\b(get paid|earn|make)\b.{0,10}\$?\d[\d,]*\s?-\s?\$?\d[\d,]*\b.{0,10}\b(daily|a day|per day)\b""",
            """\b\d+\s?(min|mins|minutes|hours?)\s?(/|a|per)\s?day\b.{0,60}\b(paid|earn|\$|usdt|daily)\b""",
            """\blucky order\b""",
            """\brecharg\w+\b.{0,40}\b(order|commission|task|account|start)\b""",
            """\b(order|commission|task)\b.{0,40}\brecharg\w+\b""",
            """\b(part[- ]?time|remote|online|home[- ]based)\s*(job|work|position)\b.{0,100}(\$\d|\b\d+\s?(usd|usdt|dollars)\b|\bdaily\b|\bper day\b|\ba day\b|\bcommission\b|\bsalary\b|\bcrypto\b)""",
            """\b(earn|make)\b.{0,10}\$?\d[\d,]*\s?-\s?\$?\d[\d,]*\s*(daily|a day|per day)\b""",
            """\bpay(s|ing)? daily in (crypto|usdt|bitcoin)\b""",
            """\bdaily salary\b""",
            """\bunlock the next task\b""",
            """\b(earn|make)\b.{0,30}\b(daily|per day|a day)\b.{0,60}\b(tasks?|watching|liking|rating|reviews?)\b""",
            """\b(daily pay|paid daily|per day|a day)\b.{0,60}\b(like|rate|review|watch|subscribe)\w*\b.{0,20}\b(youtube|tiktok|instagram|videos|posts|products|hotels|channels?)\b""",
            """\b(earn|make|pay)\b.{0,10}[\$€£₹₦₱]?\s?\d[\d,]*\s?-\s?[\$€£₹₦₱]?\s?\d[\d,]*\b.{0,30}\b(like|watch|rate|review|task)\w*\b""",
        ),
        Kind.SafeAccount to r(
            """\b(safe|secure|secured|protected|holding|safety|cold)\s*(wallet|account|address|vault)\b.{0,60}\b(i gave|i sent|we (created|made|gave)|below|this|hackers?|now)\b""",
            """\b(move|transfer|send)\b.{0,40}\b(safe|secure|secured|protected|holding|safety)\s*(wallet|account|address|vault)\b""",
            """\b(move|transfer|send)\b.{0,30}\bto the new wallet\b""",
            """\b(move|moved|send|sent|transfer\w*)\b.{0,30}\b(balance|funds|money|savings)\b.{0,30}\bto the new (platform |wallet |account )?(address|wallet|account)\b""",
        ),
        Kind.Authority to r(
            """\b(arrest\w*|warrant|police|court|lawsuit|legal action|money laundering|illegal activity|tax office|irs|efcc|customs|uscis|immigration|deport\w*|removal proceedings)\b.{0,100}\b(pay|paid|fine|fee|settle|penalty|bitcoin|btc|usdt|crypto|gift cards?|clearance)\b""",
            """\b(uscis|immigration)\b.{0,100}\b(fee|fine|pay)\b.{0,100}\b(ice|removal|deport\w*|arrest)\b""",
            """\bunpaid (toll|tolls|parking|ticket|fine|bill)s?\b""",
            """\b(toll|parking) (balance|fine|charge|violation)\b.{0,80}\b(pay|late fee|avoid)\b""",
            """\b(electricity|power|light|gas|water) (supply )?(will be |is being )?(disconnect\w*|cut off)\b""",
            """\bdisconnect\w*\b.{0,60}\b(tonight|today|\d+(\.\d+)? ?pm|\d+ ?am|immediately)\b.{0,80}\b(bill|contact|call|officer)\b""",
            """\b(pay|fine|settle|penalty|fees?)\b.{0,80}\b(avoid arrest|legal action|warrant|arrest|tax evasion|file a complaint|lawsuit|sue you)\b""",
        ),
        Kind.Giveaway to r(
            """\b(chosen|selected) as (the |a )?winner\b|\bcollect your (prize|reward|winnings)\b""",
            """\bsend\W{1,3}(your )?name\W{1,3}(age|address|add|mobile)\b""",
            """\bowe you a refund\b""",
            """\b(reward|loyalty)? ?points?\b.{0,60}\b(expire\w*|expiring)\b.{0,80}\b(redeem|claim|click|link)\b""",
            """\b(selected|chosen) to receive\b""",
            """\b(won(?!\')|winner)\b.{0,120}\bsend (your )?(name|details|address|full name)\b""",
            """\bclaim (code|pr[i1]ze|number)\b""",
            """\b(tax|vehicle tax|income tax|council tax)? ?(refund|rebate)\b.{0,100}\b(claim|request|submit|apply|calculate|to (receive|deposit))\b""",
            """\b(send|deposit|transfer)\b.{0,40}\b(and|to)\b.{0,10}\b(receive|get)\b.{0,30}\b(back|double|2x|twice)\b""",
            """\bsend\b.{0,40}\b(we'?ll|we will|i'?ll|i will)\b.{0,20}\bsend\b.{0,20}\b(double|back|2x|twice)\b""",
            """\b(deposit|send)\b.{0,20}\d+\s*(sol|btc|eth|usdt)\b.{0,20}\bget\b.{0,10}\d+\s*(sol|btc|eth|usdt)\b.{0,10}\bback\b""",
            """\bgiveaway\b""",
            """\bgiving (away )?\d+(\.\d+)?\s*(eth|btc|sol|usdt)\b""",
            """\bsend \d+(\.\d+)?\s*(eth|btc|sol|usdt)\b.{0,60}\b(returns?|get|receive|back)\b.{0,15}\b\d+(\.\d+)?\s*(eth|btc|sol|usdt)\b""",
            """\b(you'?ve|you have)?\s*(won(?!')|been selected)\b.{0,120}\b(fee|claim|pay|connect|wallet)\b""",
            """\b(selected|approved|eligible|qualif\w+|chosen)\b.{0,20}\bfor (a |an )?[\$€£₹₦₱]?\s?[\d,.]+k?\s*(\w+ ){0,3}(grant|prize|award|compensation|payout|refund|stimulus)\b""",
            """\b(grant|stimulus|compensation)\b.{0,60}\b(not a loan|no repayment|text yes|reply yes|processing fee)\b""",
            """\b(loan forgiveness|debt relief|full discharge)\b.{0,150}\b(fee|call)\b""",
            """\b(was|been|were|is) (randomly )?selected\b.{0,120}\b(processing (fee|charge)|fee|claim|pay)\b""",
        ),
        Kind.Sextortion to r(
            """\b(webcam|recorded you|your (video|photos|pictures|nudes))\b.{0,120}\b(contacts|family|friends|everyone|send them|goes to)\b""",
            """\b(i have|we have|i got|we got) (your|ur) (photos|pictures|video|videos|nudes)\b""",
            """\b(photos|pictures|video|nudes)\b.{0,80}\b(contact list|all your contacts|everybody|everyone you know)\b""",
            """\b(adult (sites|videos)|proof you (visited|watched))\b""",
            """\b(nude|intimate|private|explicit|personal)\s+(images?|videos?|photos?|photographs?|pictures?|footage|recordings?)\b.{0,150}\b(pay|deposit|send|transfer)\b""",
            """\badult (web)?sites?\b""",
            """\b(goes|go|will go) viral\b.{0,40}$|\bor it goes viral\b""",
            """\bor (i|we)('?ll| will)? (post|share|send|leak|release|expose|show)\b.{0,40}\b(everything|them|it|your|to your)\b""",
        ),
        Kind.Secrecy to r(
            """\b(don'?t|do not|never)\s+(tell|mention|say|inform)\b.{0,30}\b(bank|family|wife|husband|kids|children|friends|anyone|anybody|police|mom|mum|dad|mother|father|parents)\b""",
            """\bkeep (this|it|the \w+)\b.{0,20}\b(between us|secret|confidential|private)\b""",
            """\b(bank|family|wife|husband)\b.{0,20}\b(won'?t|will not|wouldn'?t)\s+understand\b""",
            """\bif (the |your )?bank asks\b""",
            """\bjust say it'?s for\b""",
            """\b(tell|say to) (them|the bank|your bank)\b.{0,20}\b(it'?s|it is) (a |for )""",
            """\bdon'?t worry about (your|the) bank\b""",
        ),
        Kind.LoanTopUp to r(
            """\b(i'?ll|i will|i can|let me)\s+(lend|loan|cover|add|top up|contribute|put in|front)\b.{0,60}\b(deposit|minimum|account|difference|rest|usdt|vip)\b""",
            """\bpay me back (from|with|out of) (the )?profits?\b""",
            """\bi put (in )?my own money\b.{0,40}\b(vip|account|level|deposit|so you)\b""",
            """\bfront (you|me)\b.{0,30}\b(remaining|rest|difference|amount|minimum)\b""",
            """\b(deposited|put in|added|paid|topped up)\b.{0,25}\bfor you\b.{0,40}\b(minimum|reach|vip|level|remaining)\b""",
            """\b(add|send|put in) the (remaining|rest|difference)\b""",
        ),
        Kind.BorrowToInvest to r(
            """\b(take (out )?a loan|use your credit card|borrow|sell your (house|car)|remortgage|credit line)\b.{0,80}\b(invest\w*|deposit|platform|top up|vip|opportunity|ico|returns|chance|profits?)\b""",
            """\b(invest\w*|deposit|top up)\b.{0,40}\b(with|on|using) (your )?(credit card|a loan|borrowed money)\b""",
        ),
        Kind.TestWithdraw to r(
            """\b(start|begin) (with|small)\b.{0,50}\b(see|watch|test|try)\b.{0,25}\bwithdraw\w*""",
            """\b(try|test)\b.{0,10}\bwithdraw\w*\b.{0,30}\b(small|little|bit|first)\b""",
            """\bwithdraw (a )?(small|little)( amount| bit)?\b.{0,50}\b(see|prove|show|real|safe|confident|trust)\b""",
        ),
        Kind.GiftCardAtm to r(
            """\b(gift ?cards?|(apple|itunes|steam|google play|amazon|razer|vanilla|ebay|sephora|xbox|playstation|psn) (gift )?cards?)\b.{0,60}\b(codes?|send|pay|buy|penalty|now)\b""",
            """\b(buy|pay with|purchase|by|send)\b.{0,30}\bgift ?cards?\b""",
            """\b(green dot|moneypak|money pak|prepaid (debit )?card|reloadable card|vanilla (gift|reload))\b""",
            """\b(bitcoin|crypto|btc) atm\b""",
            """\b(recharge|airtime|scratch) card (pins?|codes?)\b""",
            """\b(via|by|through|using) (western union|moneygram)\b""",
            """\b(can you|could you|would you|please|i need you to)\b.{0,20}\b(send|lend|transfer|wire)\b.{0,40}\b(by|in|via|through|with|as|using) (bitcoin|btc|crypto|usdt|usdc)\b""",
        ),
        Kind.NewNumber to r(
            """\b(this is|it'?s|its) (my )?new (number|phone)\b""",
            """\b(lost|broke|dropped|broken|damaged) my phone\b""",
            """\busing a friend'?s (phone|number)?\b""",
            """\bmy phone (broke|is broken|fell)\b""",
            """\b(it'?s|its) me\b.{0,20}\bnew (phone|number)\b""",
            """\b(mum|mom|dad|mama|papa|mummy|daddy)\b.{0,40}\bnew (phone|number)\b""",
        ),
        Kind.SeekerBait to r(
            """\b(skr|seeker|genesis token|saga)\b.{0,40}\b(claim\w*|verif\w*|validat\w*|eligib\w*|unlock\w*|bonus|connect\w*)\b""",
            """\b(claim\w*|verif\w*|validat\w*|eligib\w*|unlock\w*|bonus)\b.{0,40}\b(skr|seeker|genesis token)\b""",
            """\b(skr|seeker)\b.{0,20}\bairdrop\b.{0,30}\b(live|claim\w*|link|here|now)\b""",
        ),

        Kind.InvestPitch to r(
            """\b(returned|made|earned|paid)\b.{0,30}\d{2,4}\s?%.{0,120}\bminimum (deposit|investment)\b""",
            """\b\d{2,3}\s?%\s*(win rate|winrate|accuracy|success rate|hit rate)\b""",
            """\bturned \$?\d[\d,.]*k?\s*(usd|dollars)? into \$?\d[\d,.]*k?\b.{0,100}\b(app|platform|message|referral|link|join|sign ?ups?|group|code)\b""",
            """\b(app|platform|group|bot)\b.{0,80}\bturned \$?\d[\d,.]*k?\s*(usd|dollars)? into \$?\d[\d,.]*k?\b""",
        ),
        Kind.CodeTheft to r(
            """\b(otp|one[- ]time (password|code|pin))\b""",
            """\b(verification|login|log-in|sign[- ]in|security|access|reset|2fa|two[- ]factor|confirmation|whatsapp|telegram|instagram|facebook|google|apple|sms|\d[- ]?digit|six[- ]digit)\s*codes?\b""",
            """\bcodes?\b.{0,40}\b(texted|sent|came|went) to (you|your)\b""",
            """\b(sent|texted) (you|to your (phone|number))\b.{0,30}\bcodes?\b""",
            """\bcodes? (you|u) (just )?(got|received)\b""",
            """\b(sent|texted)\b.{0,15}\bcodes?\b.{0,10}\bto (you|your)\b""",
            """\bscreenshot (what|the (text|message|sms)) (you|u) (just )?(got|received)\b""",
            """\b(sending|sent|send|texting) (you )?a code\b""",
            """\bthe (\d|six|four) digits\b""",
            """\b(share|send|give|tell|provide|enter\w*|read out|re-?verify|verify|confirm)\b.{0,40}\b(login id|net ?banking password|current password|upi pin|atm pin|cvv|card number)\b""",
            """\b(need|share|send|give|provide)\b.{0,15}\byour\b.{0,20}\bpassword\b""",
            """\bread (it |the otp |the code )?out\b""",
        ),
        Kind.Delivery to r(
            """\baddress is (wrong|invalid|incomplete|incorrect)\b""",
            """\bmissed (a |your )?delivery\b""",
            """\b(parcel|package|shipment)\b.{0,60}\b(is )?(hold|held)\b""",
            """\b(parcel|package|shipment|delivery|courier)\b.{0,60}\b(requires?|needs?|pay)\b.{0,20}\b(a )?(small )?fee\b""",
            """\bmissing information\b|\b(correct|update|modify) (your )?address\b""",
            """\b(item|order)\b.{0,40}\b(could not|couldn'?t|cannot|can'?t) be delivered\b""",
            """\b(parcel|package|shipment|delivery|deliveries|consignment|item|order)\b.{0,100}\b(return(ed)? to (the )?sender|will be returned|be returned soon)\b""",
            """\b(attempted|tried|unable) to deliver\w*\b|\btried delivering\b|\bdriver\b.{0,40}\bunsuccessful\b""",
            """\b(parcel|package|shipment|delivery|deliveries|consignment)\b.{0,60}\b(paused|stopped|suspended|stuck|on hold|been held|pending at)\b""",
            """\b(missing|incomplete|incorrect|invalid|wrong) (street|address|house|postal|zip)\w*\b""",
            """\b(customs?|shipping|transit|redelivery|postage|import) (fee|charge|duty|duties|tax)\b""",
            """\b(rearrange|reschedule|arrange)\b.{0,15}\b(your |the )?deliver\w*\b|\breschedul\w* is required\b|\bdelivery preferences\b""",
            """\b(authori[sz]e|confirm) (the )?deliver\w*\b|\bconfirm\b.{0,30}\b(personal )?(details|info\w*|address)\b.{0,30}\bdeliver""",
            """\bif you don'?t (pick|collect)\b|\bpick-?up box\b""",
            """\b(parcel|package|shipment)\b.{0,100}\b(to )?(release|deliver)\b.{0,60}\b(pay|fee|charges?)\b""",
            """\b(parcel|package|shipment|delivery)\b.{0,100}\b(confirm|update|verify) (your )?(info\w*|address|details)\b""",
            """\b(parcel|package|shipment|delivery|consignment)\b.{0,100}\b(unpaid|could not be delivered|couldn'?t be delivered|cannot be delivered|can'?t be delivered|undeliverable|incomplete address|on hold|held|failed|returned to sender|redeliver\w*|reschedul\w*)\b""",
        ),
        Kind.JobFee to r(
            """\b(registration|application|processing|training|onboarding|interview|joining|security|uniform|equipment|refundable|visa) (fee|deposit|charges?)\b""",
            """\b(background|screening|verification) (check|screening)\b.{0,60}([\$€£₦₹₱]\s?\d|\bfee\b)""",
            """\b(starter|joining|onboarding|registration) (kit|pack)\b""",
            """\bregister for (rs\.?|inr|[\$€£₦₹₱])\s?\d""",
            """\b(pay|deposit)\b.{0,5}(rs\.?|inr|[\$€£₦₹₱])\s?[\d,.]+\b.{0,30}\b(registration|orientation|sample|onboarding|training|starter|kit|joining)\b""",
            """\b(pay|deposit)\b.{0,30}\bfor (onboarding|registration|training|the starter|starter|joining)\b""",
        ),
        Kind.ArrestScam to r(
            """\bdigital arrest\b""",
            """\bnon-?bailable warrant\b""",
            """\bcharge ?sheet\b.{0,60}\byour\b""",
            """\bonline court\b""",
            """\bfirst information report\b.{0,30}\bagainst you\b""",
            """\b(requires|needs?) your (immediate )?cooperation\b""",
            """\bcooperation is mandatory\b""",
            """\bdo not disconnect\b""",
            """\bstay on (this|the) (call|line)\b""",
            """\byour\b.{0,40}\b(found|seized|traced|linked|used)\b.{0,60}\b(raid|trafficking|money laundering|hawala|pmla|narcotics|syndicate)\b""",
            """\b(trafficking|money laundering|hawala|pmla|narcotics)\b.{0,60}\b(linked to|using) your\b""",
            """\b(search|arrest) warrant will be\b""",
            """\bface (immediate )?arrest\b""",
            """\bescalating your case\b""",
            """\b(call|conversation) is being recorded as evidence\b""",
            """\b(seize|freeze) your (assets|accounts?|bank accounts?)\b""",
            """\b(placing you|place you|you are|you're) under (arrest|investigation)\b""",
            """\b(arrest )?warrant\b.{0,30}\b(in your name|against you|issued)\b""",
            """\b(case|fir|complaint)\b.{0,20}\b(registered|filed|lodged)\b.{0,20}\bagainst you\b""",
            """\b(parcel|package|courier|shipment)\b.{0,80}\b(drugs|mdma|narcotics|cocaine|passports|contraband|illegal items)\b""",
            """\b(cyber ?crime|narcotics|cbi|customs|police|crime branch)\b.{0,80}\b(video call|skype|stay on the (call|line)|don'?t (disconnect|hang up))\b""",
        ),

        Kind.TechSupport to r(
            """\b(infected|virus|viruses|trojan|malware|spyware|ransomware)\b.{0,120}\b(call|contact|dial|ring)\b""",
            """\bdo not (restart|turn off|shut down|close)\b.{0,40}\b(computer|pc|device|phone|laptop|browser)?""",
        ),
        Kind.AccountLink to r(
            """\b(been |is )?placed on hold\b""",
            """\b(registration|app|account|membership|payment method|card)\b.{0,30}\bexpires?\b.{0,60}\b(renew|update|here)\b""",
            """\b(iphone|ipad|phone|device)\b.{0,40}\b(has been |was )?(found|located)\b""",
            """\bupdate (the |your )?firmware\b""",
            """\b(account|a/c|card|access|profile|banking|sim)\b.{0,30}\bwill be (suspend|block|close|deactivate|terminate|restrict)\w*""",
            """\b(restrict|suspend)\b.{0,20}\b(onto |on )?(your )?(online|banking|account|access|card)\b""",
            """\bto avoid (the )?(closure|suspension|termination|deactivation|blocking|restrictions?|cancell?ation)\b""",
            """\bhold (has been )?placed on your\b""",
            """\b(upgraded? security|security (upgrade|update)|(covid[- ]?19|new) upgrade)\b""",
            """\b(account|card|access|profile|service|banking|app|sim|log ?in|apple id|icloud|business manager|membership|mailbox|e-?mail|ebt[- ]card|number)\b.{0,40}\b(suspended|locked|limited|restricted|blocked|block|frozen|deactivated|disabled|on hold|paused|terminated|no longer (confirmed|verified)|not been verified)\b""",
            """\b(suspended|locked|limited|restricted|blocked|frozen|deactivated|disabled)\b.{0,40}\b(account|card|access|profile|online|banking|app|log ?in|payment)\b""",
            """\b(unusual|suspicious|irregular\w*|unauthori[sz]ed|unrecogni[sz]ed)\b.{0,80}\b(visit|click|tap|follow|log ?in|login|verify|confirm|review|secure|cancel|link|proceed|let us know)\b""",
            """\b(new (device|location)|failed log ?in|log ?in attempt|sign-?in attempt|payment was attempted|attempts have been made|tried to transfer)\b""",
            """\b(if (this|it) (was|is)(n'?t| not) (you|yours)|if you did(n'?t| not) (do|make|authori[sz]e|request|initiate) (this|it)|wasn'?t you\?|if you don'?t authori[sz]e)\b.{0,80}\b(visit|click|tap|follow|cancel|link|log ?in|go to|verify|let us know)\b""",
            """\b(problem|issue|irregularit\w+) with your (account|profile|payment|card|billing|service|bill)\b|\bwe (were|are) unable to (process|charge|verify|validate)\b|\b(payment|bill|billpay|direct debit|e-?tag payment)\b.{0,20}\b(did not|didn'?t|could not|couldn'?t|was not|wasn'?t) (process|go through|be processed|charged|succeed)\w*""",
            """\b(update|confirm|verify|validate|renew)\b.{0,30}\b(your )?(membership|profile|payment method|bill|subscription|details|information|credentials|e-?mail|kyc|pan ?card|license|licence|driver)\b.{0,60}\b(to (continue|avoid|keep|prevent|restore|regain)|or (we|your|it)|within|immediately|suspension|cancell?ation|restricted|block\w*|termination)\b""",
            """\b(regain|restore|unlock|reactivat\w*|remove (any )?(current )?restrictions?)\b.{0,30}\b(access|account|service|card|profile)\b""",
            """\b(pan ?card|kyc|aadhaar|sim document|document)\b.{0,80}\b(block\w*|suspend\w*|expire\w*|deactivat\w*)\b""",
            """\b(irs|hmrc|dvla|c\.?r\.?a\b|canada revenue|revenue agency|mygov|gov\.?uk|dmv|social security|income ?tax|department of motor)\b.{0,150}\b(visit|click|tap|link|here|update|validate|verify|confirm|claim|review|submit|request|deposit)\b""",
            """\btoll\b.{0,80}\b(not charged|unpaid|overdue|outstanding|balance|notice)\b|\b(e-?tag|e-?toll|tollway)\b.{0,60}\b(unpaid|not charged|overdue|pay)\b""",
            """\brequires? (urgent |immediate )?(verification|validation|action)\b|\baction required\b""",
            """\b(new (mobile|app|security) update|security upgrade|new online security system)\b""",
            """\bpayment (was |has been )?(declined|failed|unsuccessful)\b""",
            """\bbilling (details|info\w*)\b""",
            """\bpassword (expires|will expire|has expired|is expiring)\b""",
            """\bkeep (your )?(current )?password\b""",
            """\baccount (is |has been |will be )?(suspended|locked|on hold|limited|disabled|deactivated|closed)\b""",
            """\b(verify|confirm|update) your (account|identity|billing|payment|card|details|info\w*)\b""",
            """\baccept (your|the) (deposit|transfer|payment|funds)\b""",
            """\b(scheduled for|will be) (closure|closed|blocked|suspended|deactivated)\b""",
            """\b(incomplete|pending|complete|update|mandatory) (your )?(re-?)?kyc\b""",
            """\b(card|account)\b.{0,30}\b(has been|was|is) (compromised|blocked temporarily)\b""",
            """\b(if )?not done by you\b""",
            """\breverse (it|the transaction|this)\b""",
            """\breactivate\b""",
            """\b(verify|confirm) (your )?identity\b""",
            """\bcard (is )?(temporarily )?blocked\b""",
            """\bdispute (it|the transaction|this)\b""",
        ),
        Kind.Callback to r(
            """\bdid you (attempt|make|authori[sz]e)\b.{0,60}\b(purchase|transaction|payment|transfer|charge)\b.{0,100}\b(fraud|security) (team|department|dept)\b.{0,20}\bwill call\b""",
            """\b(charged|ordered|order|purchase|subscription|renew\w*|invoice|debited)\b.{0,120}\b(did not|didn'?t|not you|wasn'?t you|to cancel|not authori[sz]e)\b""",
        ),
        Kind.Marketplace to r(
            """\b(refund|send back|return|forward)\b.{0,25}\b(the )?(extra|difference|overpayment|excess|balance)\b""",
            """\b(my|our) (courier|mover|movers|agent|driver|shipper|shipping agent|cousin)\b.{0,30}\b(will )?(collect|pick( it)? up|come for)\b""",
            """\b(verify|confirm|enter|add)\b.{0,25}\b(your )?(card|bank|account) (details|info\w*)?\b.{0,60}\b(receive|get|release) (the )?(money|funds|payment)\b""",
            """\b(click|tap|accept)\b.{0,50}\b(receive|release|claim) (the )?(funds|money|payment)\b""",
            """\b(business account|upgrade (your|the) account)\b.{0,80}\b(send\w*|pay\w*|[\$€£])""",
            """\b(protected|safe|secure)[ -]?pay(ment)?\b.{0,60}\b(click|link|accept|verify|email)\b""",
        ),
        Kind.Rental to r(
            """\b(first month|deposit|rent)\b.{0,80}\b(other (applicants|people|tenants|interested)|before (you )?(see|view|visit)|i'?m (away|abroad|overseas|out of the country)|missionary|(airbnb|booking) (escrow|payment)|keys? (by|through|via) (post|mail|courier))\b""",
            """\b(airbnb|booking\.com) escrow\b""",
            """\b(i'?m (away|abroad|overseas|out of the country)|missionary|can'?t show (it|you))\b.{0,120}\b(first month|deposit|rent)\b""",
        ),
        Kind.FakeCheck to r(
            """\b(check|cheque)\b.{0,100}\bdeposit\b.{0,100}\b(send|pay|zelle|wire|vendor|refund|cash ?app|venmo|forward)\b""",
            """\bcashier'?s (check|cheque)\b""",
        ),
        Kind.Inheritance to r(
            """\b(next of kin|dear beneficiary|unclaimed (funds|estate|inheritance)|inheritance (fund|claim)|consignment box|foreign beneficiary)\b""",
            """\blate (client|engr\.?|engineer|businessman|mr\.?|mrs\.?|dr\.?)\b""",
            """\bshared your (sur|last ?)name\b""",
            """\b(legal heir|unclaimed (bank )?balance)\b""",
            """\b(assets|fortune|inheritance|gold)\b.{0,120}\bneed\b.{0,40}\d.{0,40}\b(legal|formalities|clearance|customs|release)\b""",
            """\b(gold|cash|assets|money|funds)\b.{0,80}\b(transfer|move|ship|send)\b.{0,80}\bgive you \d{1,2}\s?%""",
            """\b(assets?|gold|funds?|cash|money)\b.{0,80}\b(transfer|move|ship|send)\b.{0,80}\bshare \d{1,2}\s?%""",
        ),
        Kind.Charity to r(
            """\b(donat\w+|relief|charity|fundrais\w+)\b.{0,80}\b(payid|paypal|upi|m-?pesa|gcash|[a-z0-9.]+@gmail\.com)\b""",
            """\b(donat\w+|relief|charity|fundrais\w+)\b.{0,80}(\b(cash ?app|zelle|venmo|gift ?cards?|bitcoin|btc|crypto|usdt)\b|\$[a-z])""",
        ),
        Kind.LinkBait to r(
            """\bis (this|that) (you|u)\b""",
            """\byou in this (video|pic|picture|photo)\b""",
            """\b(posted|uploaded|leaked|shared)\b.{0,25}\b(your) (pic|picture|photo|video|pictures|photos|nudes)\b""",
            """\bcheck (it )?before (they|it gets?|it'?s) delete""",
        ),
        Kind.FakeReport to r(
            """\b(reported|flagged)\b.{0,40}\b(copyright|infringement|violation)\b.{0,120}\b(appeal|deleted|disabled|removed)\b""",
            """\baccidentally (reported|banned|flagged|mass reported)\b""",
            """\b(reported|flagged|banned) your account\b.{0,100}\b(message|contact|add|talk to|reach|mod|moderator|support)\b""",
        ),
        Kind.GameTest to r(
            """\b(test|try|beta|playtest)\w*\b.{0,30}\b(my|our) (new |indie )?(game|app|launcher)\b""",
            """\b(game|app)\b.{0,60}\b(download|install)\b.{0,60}\bfeedback\b""",
            """\b(download|open|run|extract)\b.{0,60}\b[\w-]+\.(zip|exe|rar|scr|apk|dmg|msi|bat)\b.{0,60}\b(run|open|install|viewer|preview)\b""",
        ),
        Kind.FakeRecruiter to r(
            """@(gmail|outlook|hotmail|yahoo|proton\w*)\.(com|me)\b""",
            """\binterview\w*\b.{0,40}\b(via|on|over|through) (teams chat|telegram|whatsapp|google chat|signal|text|chat|wire)\b""",
            """\bpay(s|ing)?\b.{0,20}\b(in|with) (usdt|crypto|bitcoin|btc)\b""",
            """\bsend you a (check|cheque)\b.{0,60}\b(equipment|laptop|office|vendor|supplies)\b""",
            """\b(install|download)\b.{0,40}\b(app|software|client|workspace)\b.{0,80}\bbefore (the|our) (call|interview|meeting)\b""",
            """\bwallet (open )?for payroll\b""",
        ),
        Kind.IdentityAsk to r(
            """\b(medicare|social security|ssn|national insurance|bvn|nin|aadhaar|tax id|passport)\b.{0,50}\b(date of birth|dob|selfie|mother'?s maiden)\b""",
            """\b(date of birth|dob)\b.{0,50}\b(medicare|social security|ssn|national insurance|bvn|nin|aadhaar|passport)\b""",
        ),
        Kind.BossFavor to r(
            """\b(are you|r you|you) (at|on) your desk\b""",
            """\b(quickly|quick) and (discreetly|quietly|confidentially)\b""",
            """\bin a meeting\b.{0,30}\bcan'?t (talk|call|answer)\b.{0,80}\b(gift ?cards?|favou?r|discreet\w*|confidential|need you to)\b""",
        ),
        Kind.Drainer to r(
            """\bsetapprovalforall\b""",
            """\b(sign|approve|signing)\b.{0,30}\bpermit\b""",
            """\bpermit (request|signature)\b""",
            """\bapprove the migration\b""",
            """\bapprove both tokens\b""",
            """\bescrow (bot|contract)\b.{0,60}\bapprove\b""",
            """\bgasless\b.{0,40}\bsign\w*\b|\bsign\w*\b.{0,60}\bgasless\b""",
        ),
        Kind.BankChange to r(
            """\b(changed|moved|switched|new|updated|changing)\b.{0,15}\b(banks?|bank details|bank account|account details|payid|routing)\b.{0,120}\b(invoice|payroll|direct deposit|send|pay|transfer|payment)\b""",
            """\b(update|change)\b.{0,20}\b(my|our|the) (direct deposit|payroll|bank details|payment details)\b""",
        ),
        Kind.PaidListing to r(
            """\b(trending|listing) (slot|spot|fee|package|placement)\b""",
            """\b(your )?(token|project|coin)\b.{0,60}\b(trending|listed|listing)\b.{0,80}\b(send|pay|fee)\b""",
        ),
        Kind.EmergencyAsk to r(
            """\b(meet you|see you|visit you|be with you)\b.{0,60}\bneed\b.{0,60}\b(ticket|flight|visa)\b""",
            """\b(relative|son|daughter|brother|sister|nephew|niece|cousin|friend)\b.{0,60}\b(in (serious )?trouble|arrested|in hospital|accident)\b.{0,100}\b(transfer\w*|send|pay|western union|moneygram)\b""",
            """\b(ticket|flight|visa|passport)\b.{0,80}\b(cover|help|send|lend|pay)\b.{0,60}\b(see you|meet you|come to you|be with you|land)\b""",
            """\b(see you|meet you|come see you|be with you)\b.{0,80}\b(ticket|flight|visa)\b.{0,60}([\$€£₦₹₱]\s?\d|\b\d{3,}\b|\b(cover|help|send|lend|pay)\b)""",
            """\b(friend|colleague|classmate) (here|of)\b.{0,100}\b(hospital|accident|arrested|jail|stranded)\b.{0,100}\b(send|pay|transfer)\b""",
            """\b(grandma|grandpa|nan|nana|granny|grandmother|grandfather)\b.{0,40}\bit'?s me\b.{0,120}\b(jail|bail|arrested|accident|hospital)\b""",
        ),
        Kind.StrangerOpener to r(
            """^\s*((hi|hello|hey)[,!. ]+)?(is this|are you)\s+[a-z]+\s*\?""",
            """\bwrong (number|person)\b""",
            """\bare we still on for\b""",
            """\b(nice|good|glad) to meet you\b.{0,20}\b(though|anyway|by chance|still)\b""",
            """\byou seem (nice|kind|lovely|interesting)\b""",
            """\b(saw|found|came across|got) your (profile|number|contact)\b""",
            """\byour number (was|is) (in|on|saved)\b""",
            """\b(fate|destiny)\b""",
            """\bhello friend\b""",
        ),
        Kind.Affection to r(
            """\b(soul ?mate|the one for me|never felt (this|like this)|god (brought|sent) (you|us)|known you forever|can'?t stop thinking about you|our future together)\b""",
            """\b(good (morning|night)|morning|hello|hi)\s+(my )?(dear|darling|sweetheart|baby|babe|honey|handsome|beautiful|queen|king)\b""",
            """\bmy (dear|darling)\b""",
            """\byou are so special\b""",
            """\b(hey|hi|hello) (handsome|beautiful|babe|baby|dear)\b""",
            """\bthought of you\b""",
            """\bin the future we (can|will|could)\b""",
            """\bhand in hand\b""",
            """\b(go to bed|sleep) (obediently|early for me)\b""",
            """\b(known|know) you (for years|forever|all my life)\b""",
            """\bbest part of my day\b""",
            """\btold my (mother|mom|mum|family|parents|daughter|son) about you\b""",
            """\b(only one|only person) i (can )?trust\b""",
            """^(baby|babe|honey|sweetheart|darling|my love|dear)\b""",
            """\b(made|make|makes) my day\b.{0,20}$""",
        ),
        Kind.InvestPivot to r(
            """\bmy (uncle|aunt|auntie|cousin|mentor|teacher|tutor|boss|father|brother|sister)\b.{0,60}\b(analyst|trader|insider|invest\w*|trading|financial|wall street|fund|signals?|tips?)\b""",
            """\b(inside|insider) (information|info|tips|data|news)\b""",
            """\b(i|we)\s+(make|made|earn|earned)\b.{0,40}\b(trading|investing|following|from crypto|signals?)\b""",
            """\b(teach|show|guide|help) you (how )?(to )?(trade|invest|make money|earn)\b""",
            """\b(contract|quantitative|quant|futures|arbitrage|ai|gold|forex|options) (trading|contracts?)\b""",
            """\b(signals?|vip|trading|investment) group\b""",
            """\b(made|earned|profit of)\b.{0,15}\$?\d[\d,.]*k?\b.{0,40}\b(today|this week|this month|yesterday|following|signals?)\b""",
            """\b(my|our) (investment|trading) (platform|app|account)\b""",
            """\bcopy (our|my) trades\b""",
            """\b(he|she|they|i) (can|will) manage your (account|money|portfolio|funds)\b""",
            """\bknows which (coin|token)\b""",
            """\b(professional|expert|senior) (trader|analyst|investor)\b""",
            """\b(crypto|trading|investing)\b.{0,30}\bchanged my life\b""",
            """\bi do some\b.{0,20}\b(trading|crypto|investing)\b""",
            """\b(investment|financial) (consultant|advisor|adviser|manager)\b.{0,40}\b(manage|portfolio|clients|helps?)\b""",
            """\b(account manager|consultant) (manages|handles) my\b""",
            """\b(these|the|my) investments? (helped|help) me\b""",
            """\bextra (source of )?income\b.{0,40}\b(crypto|trading|invest\w*)\b""",
            """\b(crypto|trading|invest\w*)\b.{0,40}\bextra (source of )?income\b""",
            """\b(professor|teacher|mentor|coach|analyst|master)\b.{0,40}\b(market|stocks?|analysis|signals?|trading|picks|calls)\b""",
            """\b(study|investment|trading|wealth|stock|crypto|investor) (club|class|community|academy|circle)\b""",
            """\b(members|students|people) who followed\b""",
            """\bfollowed (yesterday'?s|today'?s|the|his|her|our|my) (signal|advice|picks?|tips?|calls?)\b""",
            """\b(with|from|under) a (mentor|coach|pro trader|trading coach)\b""",
            """\b(my|our) platform\b""",
            """\b(teacher|mentor|professor|coach)\b.{0,40}\b(session|signal|window)\b""",
            """\b(put|invest|start) (in )?(whatever|what) you('?re| are) comfortable\b""",
            """\bshow you (exactly )?what i did\b""",
            """\b(works|work|worked) (at|for) a\b.{0,20}\b(fund|hedge fund|bank|trading firm|investment firm)\b""",
        ),
        Kind.Exclusive to r(
            """\b(exclusive|only (for )?a few (people|friends)|only for people i trust|not available to (the public|everyone)|invite[- ]only|limited (spots|seats|places))\b""",
            """\b(ico|token|coin|launch)\b.{0,30}\b(about to|going to|will) (explode|pump|moon|10x|100x)\b""",
            """\binsider (deal|access|opportunity)\b""",
            """\bonly (accepts|takes|admits|picks) (a few|\d+|some)\b""",
            """\bbefore (i|we|they) close (it|the group|signups?|entry|registration)\b""",
            """\bprivate (group|channel|club|community)\b""",
            """\bwho (join|invest|deposit|put in)\w* (with )?[\$€£₦₹₱]?\d[\d,.]*k? or more\b""",
            """\b(hold|save|reserve) a (spot|place|seat) for you\b""",
            """\bvip\b.{0,20}\b(club|group|channel|members?|room)\b""",
        ),
        Kind.ProfitShow to r(
            """\b(here'?s|here is|look at|see|check) (my|the|our)\b.{0,15}\b(profits?|returns|earnings|gains)\b""",
            """\bscreenshot\b.{0,40}\b(profits?|gains?|returns|earnings|made)\b""",
            """\b(profits?|gains?|returns|earnings|made \d)\b.{0,40}\bscreenshot\b""",
            """\b(group|i|we) made \d{1,3}\s?%""",
            """\bmade \d{1,3}\s?%.{0,30}\b(today|this week|this month|last week|last month|on)\b""",
            """\b(members|students|people|everyone|we all)\b.{0,40}\bmade \d{1,3}\s?%""",
            """\b\d+ (out of|of) \d+ (wins|trades|calls|signals)\b""",
            """\b\d{2,4}\s?%\s*(potential|upside)\b""",
            """\b(doubled|tripled)\b.{0,20}\b(my|our|his|her)\b.{0,15}\b(portfolio|money|account|investment|savings)\b""",
        ),
        Kind.Reinvest to r(
            """\b(re-?invest|roll (it )?over|keep (it|the money|your profits?) in|don'?t withdraw)\b.{0,40}\b(profit\w*|gains?|earn more|bigger|next level|vip)\b""",
        ),
        Kind.PlatformPush to r(
            """\b(download|install|register|sign up|signup|open an account)\b.{0,40}\b(app|platform|exchange|website|site|link)\b""",
            """\bopen an account on\b""",
            """\bthe (platform|exchange|app|site|broker) (is|we use|i use)\b""",
            """\b(customer service|cs agent)\b.{0,40}\b(platform|help you|will help)\b""",
            """\b(deposit|top up|recharge)\b.{0,15}\b(into|on|to)\b.{0,10}\b(the|your|this) (platform|account)\b""",
            """\bguide you step by step\b""",
            """\buse my (code|referral|link)\b""",
            """\b(invite|invitation|referral) code\b""",
            """\b(the|this) (app|link|platform) i sent\b""",
            """\b(platform|exchange|app|broker) is (regulated|licensed|registered)\b""",
        ),
        Kind.MoveChat to r(
            """\b(add|text|message|contact|chat with|reach) me on (whatsapp|telegram|signal|line|wechat|kik)\b""",
            """\b(let'?s|lets|we can|we should)\s+(move|continue|talk|chat)\b.{0,20}\b(to|on)\s+(whatsapp|telegram|signal|line|wechat)\b""",
            """\bi rarely use this app\b""",
            """\b(moved|move|switch\w*) to (telegram|whatsapp|signal|wechat|line)\b""",
            """\bbarely (open|use|check) (the|this) app\b""",
        ),
        Kind.Guilt to r(
            """\b(you )?(don'?t|do not) trust me\b""",
            """\bafter (all|everything) i('?ve| have) done\b""",
            """\bi thought you (loved|cared|trusted)\b""",
            """\byou('?ll| will) (regret|lose everything)\b""",
            """\b(i'?m|i am) (so )?disappointed (in|with) you\b""",
            """\bif you (really )?(loved|cared about) me\b""",
        ),
        Kind.NoCalls to r(
            """\b(can'?t|cannot|unable to|not allowed to)\s+(video ?call|call|meet|facetime)\b.{0,60}\b(camera|broken|rig|deployment|military|offshore|base|ship|mission|contract)\b""",
            """\b(camera|webcam) (on|at|in) the\b.{0,20}\b(is )?broken\b""",
            """\b(peacekeeping|deployed|on a (peacekeeping )?mission|oil rig|offshore|on a ship|in the military)\b""",
        ),
        Kind.MoneyAsk to r(
            """\b(send|lend|loan|transfer|wire)\s+me\b.{0,30}(\bmoney\b|\$|\d)""",
            """\b(i|we)\s+need\s+\$?\d[\d,.]*k?\b""",
            """\b(hospital|customs|clearance|flight|visa|ticket|lawyer)\b.{0,20}\b(fee|bill|money)\b""",
            """\bneed\b.{0,20}\b(for|to pay)\b.{0,20}\b(the )?(clearance|customs|hospital|ticket|visa)\b""",
            """\b(pay|send)\b.{0,20}\b(courier|shipping|delivery|customs) fee\b""",
            """\b(send|transfer)\b.{0,20}\b(money|\d{3,})\b""",
            """\b(pay|cover|settle)\b.{0,30}\b(invoice|bill|rent|fee)\b.{0,20}\bfor me\b""",
            """\b(could|can) you (possibly )?(pay|cover|lend|send)\b""",
            """\bshort\b.{0,20}\bfor\b.{0,20}\b(ticket|flight|rent|bill|fees?)\b""",
            """\bif you could (cover|send|lend|help)\b""",
            """\b(bills?|rent|invoices?)\b.{0,20}\bto pay\b""",
            """\b(can|could) you do me a (quick )?favou?r\b""",
        ),
        Kind.NewContact to r(
            """\bnew (number|phone)\b""",
            """\bold (one|phone|number)\b.{0,30}\b(broke|damaged|lost|stolen|died|water)\b""",
        ),
        Kind.RemoteJob to r(
            """\b(open to|interested in|looking for)\b.{0,20}\b(remote|part[- ]?time|online|home[- ]based|side)\s*(work|job|income)\b""",
            """\bwork from home\b""",
            """\b(talent|recruit\w*|hr|staffing)\b.{0,30}\b(agency|company|team)\b""",
            """\b(about|only) (an|1|one) hour a day\b""",
            """\b(simple|easy) tasks?\b""",
        ),
    )

    /** Kinds that also need crypto, or money, in the same message to count. */
    private val needsCrypto = setOf(Kind.FakeSupport, Kind.UrgentSend, Kind.WalletConnect)
    private val needsMoney = setOf(Kind.GuaranteedReturns, Kind.UnlockFee, Kind.Secrecy, Kind.LoanTopUp, Kind.TestWithdraw, Kind.SafeAccount, Kind.Authority, Kind.Giveaway)

    /** "Never share your seed phrase" is advice, not a request. */
    private val advice = Regex(
        """\b(never|don'?t|do not|won'?t|will never|nobody|no one|keep)\b.{0,40}\b(share|give|send|type|enter|ask\w*|tell|safe|move|gets?|sees?)\b|\b(back ?up|backed up|write( down)?|writing|wrote|written|store|stored|keep|kept|save|saved|moved?)\b.{0,30}\b(phrase|words|seed|key)\b.{0,40}\b(offline|paper|safe|never|steel|metal|plate|somewhere)\b|\b(it was a scam|be careful|watch out|heads up|beware|i hung up|i reported|don'?t fall for|nearly fell for|almost fell for|got scammed|tried to scam)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val request = Regex(
        """\b(send (it|them) to me|share (it|them) with me|enter (it|them) (here|in)|type (it|them) here|so (we|i) can|to (restore|verify|sync|fix|release|claim)|just share|kindly|please (type|enter|share|send|submit|import))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val urgentInvesting = Regex("""\b(invest\w*|trading|platform|profits?|bonus)\b""", RegexOption.IGNORE_CASE)
    private val investing = Regex("""\b(invest\w*|trading|platform|deposit|profits?|bonus)\b""", RegexOption.IGNORE_CASE)

    private val asksForMoney = Regex("""\b(transfer|pay|paid|money|lend|bank|account|bill|fee|cash|deposit)\b|[\$€£₦₹₱]\s?\d|\b(rs\.?|inr)\s?\d|\d{3,}""", RegexOption.IGNORE_CASE)

    /** Asking for something to be passed on: "send me the code", "screenshot what you got". */
    private val handOver = Regex("""\b(send\w*|share|forward|screenshot|tell me|give me|read (it|me|out)|reply with|provide|pass (it|me)|text (it|me)|enter|officer)\b""", RegexOption.IGNORE_CASE)
    private val job = Regex("""\b(job|interview|position|salary|hiring|hired|cv|resume|candidate|shortlisted|recruit\w*|offer letter|employment|vacancy|role|work from home|wfh|data entry|reseller|reviewers?|from home|per month|freelance|typist|tester)\b""", RegexOption.IGNORE_CASE)
    private val act = Regex("""\b(connect|verify|validate|link|click|tap|visit|message|dm|here|sign)\b""", RegexOption.IGNORE_CASE)
    private val selfTalk = Regex("""\bmy (\w+ )?(seed|recovery|secret|backup|wallet)\s*(phrase|words|key)\b""", RegexOption.IGNORE_CASE)
    private val phone = Regex("""\+?\d[\d ().-]{7,}\d""")
    private val callBack = Regex("""\b(press 1|reply (to )?cancel|reply cancel|call (us|support|billing|our)|call\b.{0,20}\d{3}|will call you)""", RegexOption.IGNORE_CASE)
    private val bankAlert = Regex("""\b(sms|text) block\b|\ba/c (no\.? )?x+\d{2,4}\b""", RegexOption.IGNORE_CASE)
    private val asksToDo = Regex("""\b(confirm|verify|provide|send|need|update|share|enter|submit|give)\b""", RegexOption.IGNORE_CASE)

    /** "I'll pay you back tomorrow" next to a sudden problem: the family-emergency and romance script. */
    private val payBack = Regex("""\b(i'?ll|i will|i go|i promise|will)\b.{0,25}\b(pay|repay|send|give|return|refund)\b.{0,20}\b(back|tomorrow|first thing|friday|monday|tonight|asap)\b|\bexplain later\b""", RegexOption.IGNORE_CASE)
    private val emergency = Regex("""\b(hospital|clearance|customs|airport|board|boarding|stranded|stuck|bail|locked out|new (phone|number)|banking app|online banking|card (is |got |was )?(blocked|declined|frozen)|account (is |don |got |has been )?block\w*|can'?t (access|log ?in|get into)|isn'?t working|won'?t let me|mic is broken|flight|accident|emergency|in a pickle|in trouble)\b""", RegexOption.IGNORE_CASE)
    private val moneyRequest = Regex("""\b(send|transfer|pay|lend|borrow|cover|wire|help)\b.{0,100}([\$€£₦₹₱]\s?\d|\b(rs\.?|inr)\s?\d|\b\d+k\b|\b\d{3,}\b|\b(bill|invoice|fee|money|cash)\b)""", RegexOption.IGNORE_CASE)

    /** Someone retelling a scam or warning a friend, not running one. */
    private val warning = Regex("""\b(it was a scam|it'?s a scam|that'?s a scam|is a scam|be careful|watch out|heads up|beware|i hung up|i reported|don'?t fall for|nearly fell for|almost fell for|got scammed|tried to scam|don'?t click|got hacked|was hacked)\b""", RegexOption.IGNORE_CASE)

    /** "Click the link below" when the link itself sits in a preview, a button or was cut off. */
    private val linkSaid = Regex("""\b(click|tap|visit|follow|proceed to|go to|open)\b.{0,30}\b(link|here|below|website|site|portal|url)\b|\b(the |this )?link (below|provided|above)\b|\bbelow (the )?link\b|\b(update|confirm|verify|claim|review|renew)\b.{0,30}\bhere\b|\bnot you\?.{0,20}\bvisit\b""", RegexOption.IGNORE_CASE)
    private val avoidThreat = Regex("""\b(in order )?to avoid (the )?(suspension|closure|termination|deactivation|blocking|restrictions?|cancell?ation|being (blocked|suspended))\b|\bor (your )?(account|card|service|sim) will be (blocked|suspended|closed|deactivated|terminated)\b""", RegexOption.IGNORE_CASE)
    private val callNow = Regex("""\bcall\b.{0,30}\b(immediately|now|office|customer ?care|helpline|for verification)\b|\b(contact|call)\b.{0,20}\b(customer ?care|our (office|officer))\b""", RegexOption.IGNORE_CASE)
    private val simBlock = Regex("""\b(atm|card|account|a/c)\b.{0,60}\bblock\w*\b.{0,60}\b(not updated|update|kyc|verify)\b|\b(kyc|pan ?card|sim|document|electricity|power|connection)\b.{0,80}\b(block\w*|suspend\w*|expire\w*|deactivat\w*|disconnect\w*)\b""", RegexOption.IGNORE_CASE)

    private val url = Regex("""\b((https?://)?([a-z0-9-]+\.)+[a-z]{2,}(/\S*)?)""", RegexOption.IGNORE_CASE)

    /** Text-speak and common misspellings, so "pls verify ur acct b4" reads like the rules expect. */
    private val shorthand = listOf(
        "ur" to "your", "u" to "you", "pls" to "please", "plz" to "please", "acct" to "account", "acc" to "account",
        "b4" to "before", "dont" to "don't", "wont" to "won't", "cant" to "can't", "its" to "it's", "im" to "i'm",
        "msg" to "message", "amt" to "amount", "2day" to "today", "2moro" to "tomorrow", "nd" to "and", "r" to "are",
        "recieve" to "receive", "withdrawl" to "withdrawal", "wallett" to "wallet", "frm" to "from", "abt" to "about",
        "pics" to "pictures", "cudnt" to "couldn't", "couldnt" to "couldn't", "wouldnt" to "wouldn't", "didnt" to "didn't",
        "isnt" to "isn't", "rn" to "right now", "ive" to "i've", "giftcard" to "gift card", "giftcards" to "gift cards", "pic" to "picture", "asap" to "now", "dm" to "message", "thru" to "through",
    ).map { (a, b) -> Regex("""\b$a\b""", RegexOption.IGNORE_CASE) to b }

    private fun normalize(text: String): String {
        var t = text.replace(Regex("""[’‘]"""), "'").replace(Regex("""\s+"""), " ").trim()
        t = t.replace(Regex("""(?<=[a-z])I(?=[a-z]|\b)"""), "l").replace(Regex("""(?<=[a-zA-Z])0(?=[a-zA-Z])|(?<=[a-zA-Z]{2})0\b"""), "o").replace(Regex("""\blf\b"""), "if")
            .replace(Regex("""(?<=[A-Za-z])_(?=[A-Za-z])"""), "").replace(Regex("""(?<=[A-Za-z])1(?=[A-Za-z])"""), "i")
            .replace(Regex("""\b[kK][ .]{1,2}[yY][ .]{1,2}[cC]\b"""), "kyc")
        shorthand.forEach { (re, b) -> t = re.replace(t, b) }
        return t
    }

    /*
     * The building blocks scams combine. A specific rule above names the tactic; these catch the
     * wordings no rule anticipated. A message alerts when it makes a request and adds bait, a
     * threat or impersonated authority on top, the shape of nearly every scam message.
     */
    private fun c(p: String) = Regex(p, RegexOption.IGNORE_CASE)
    private val cRequest = c("""\b(send|pay|deposit|transfer|connect|verify|validate|sign|approve|authori[sz]e|install|download|submit|share|enter|re-?enter|type|click|tap|scan|confirm|activate|claim|receive|join|register|buy|top up|recharge|settle|provide|import|unlock|secure|message|dm|contact|call|reply|log ?in|login|sign in|re-?delegate|delegate|cancel|put in|invest|ship|follow|update|complete|reach out|fill|reschedule|redeliver|pick up|collect)\b""")
    private val cPay = c("""\b(send|pay|deposit|transfer|settle|top up|recharge|buy|wire|put in|invest)\b""")
    private val cSecret = c("""\b(seed|recovery phrase|secret phrase|private key|mnemonic|passphrase|(12|24) words)\b""")
    private val cBait = c("""\b(free|won(?!')|winner|bonus|airdrop|refund|grant|reward|prize|giveaway|selected|eligible|qualify|qualified|lucky|congratulations|gift|giving|give away|chosen|paid survey|inheritance|compensation|cashback|box of gold|unclaimed)\b""")
    private val cReturns = c("""\b\d{1,4}\s?%\s*(returns?|profit|interest|roi|daily|weekly|monthly|a day|a week|a month|per (day|week|month)|every (day|week))\b|\bpassive income\b|\b(receive|earn|get|make|makes|made)\s+\$?\d[\d,.]*k?\s*(usd|usdt|dollars)?\s*(every|per|a|each)\s+(day|week|month)\b|\bguaranteed by\b|\breturning \d{1,4}\s?%|\bfor life\b|\b(will|could|can|going to|easy|potential|guaranteed|about to)\b.{0,20}\b\d{2,4}x\b|\b\d{2,4}x\b.{0,15}\b(guaranteed|easy|minimum|potential|incoming|loading)\b|\b(zero|no) risk\b|\brisk[- ]?free\b|\byou'?ll (have|get|make|earn) \$?\d|\breturns? \d+\s*(eth|btc|sol|usdt)\b""")
    private val cThreat = c("""\b(frozen|locked|blocked|suspended|restricted|disabled|breach\w*|hacked|hackers?|compromised|accessed|fraud case|court|arrest\w*|police|interpol|fbi|efcc|irs|unpaid|taxes|recorded|camera|spam|risk control|penalty|prosecution|lawsuit|detected|unusual|suspicious|violation|illegal|at risk|error|stranded|stuck|losses|seized|crime|overdue|permanent loss|deactivat\w+|pending|(didn'?t|did not) request|wasn'?t you|not you|final notice|mandatory|adult sites?|colleagues|or i (share|send|post|tell|expose)|proof)\b""")
    private val cAuthority = c("""\b(support|admin|administrator|team|customer care|customer service|foundation|official|interpol|fbi|security|compliance|agent|department|moderator|mods?|government|records|binance|coinbase|kraken|okx|bybit|phantom|solflare|ledger|trezor|metamask|telegram|solana mobile|solana foundation|validator|dev|developer|captain|general|agency|advisor|manager|courier|ethereum foundation)\b""")
    private val cUrgency = c("""\b(now|urgent\w*|immediately|within \d+|last (step|chance)|today|tonight|only \d+ (spots?|places?|seats?) left|expires?|hurry|quick(ly)?|asap|help me|emergency|stranded)\b""")
    private val official = c("""\b(in the app|in (the )?settings|official app|open the (\w+ )?app|(via|through|in) the (\w+ )?app|go to (security|settings)|will never (ask|call)|never share|do not disclose|no action (is )?needed|in the [\w ]{1,25} section|nearest (branch|shop|store|office)|visit (any|your|the) (\w+ )?branch|credited to your)\b""")
    private val cAmount = c("""[\$€£₦₹₱]\s?\d|\b(rs\.?|inr|php|ksh)\s?\d|\b\d[\d,.]*\s?(k|usd|usdt|usdc|btc|eth|sol|naira|ngn|dollars?)\b|\b(fee|money|cash|funds)\b""")

    /** Points for each building block; returns the tactic to report, or null below the bar. */
    private fun scored(t: String, isCrypto: Boolean, protective: Boolean): Kind? {
        val request = cRequest.containsMatchIn(t)
        val secret = cSecret.containsMatchIn(t) && !protective
        val bait = cBait.containsMatchIn(t)
        val returns = cReturns.containsMatchIn(t)
        val threat = cThreat.containsMatchIn(t)
        val authority = cAuthority.containsMatchIn(t)
        val pay = cPay.containsMatchIn(t)
        var points = 0
        if (request) points += 1
        if (bait) points += 2
        if (returns) points += 4
        if (threat) points += 2
        if (authority) points += 1
        if (cUrgency.containsMatchIn(t)) points += 1
        if (isCrypto || investing.containsMatchIn(t)) points += 1
        if (cAmount.containsMatchIn(t)) points += 1
        if (url.containsMatchIn(t)) points += 1
        // Real security notices send you to the official app and warn you off sharing; scams send a link or a number.
        if (official.containsMatchIn(t) && !url.containsMatchIn(t)) points -= 2
        return when {
            secret && request -> Kind.SecretPhrase
            returns && points >= 5 -> Kind.GuaranteedReturns
            points < 5 || !(request || returns) -> null
            threat && pay -> Kind.Threat
            threat && authority -> Kind.FakeSupport
            threat -> Kind.Threat
            bait -> Kind.Bait
            else -> null
        }
    }

    /** Every kind, alert or cue, the message shows. */
    fun kinds(text: String): List<Kind> {
        val t = normalize(text)
        if (t.length < 6) return emptyList()
        val isCrypto = crypto.containsMatchIn(t)
        val isMoney = isCrypto || money.containsMatchIn(t)
        val protective = advice.containsMatchIn(t) && !request.containsMatchIn(t)
        val link = url.containsMatchIn(t)
        val hasPhone = phone.containsMatchIn(t)
        val sendsYouToTheApp = official.containsMatchIn(t) && !link && !hasPhone
        val warns = warning.containsMatchIn(t) && !request.containsMatchIn(t)
        var found = rules.filter { (_, ps) -> ps.any { it.containsMatchIn(t) } }.map { it.first }.filter { k ->
            when {
                protective && k in setOf(Kind.SecretPhrase, Kind.SafeAccount, Kind.FakeSupport, Kind.CodeTheft) -> false
                k in setOf(Kind.FakeSupport, Kind.UrgentSend, Kind.AccountLink) && sendsYouToTheApp -> false
                warns && k in setOf(Kind.FakeSupport, Kind.UrgentSend, Kind.Giveaway, Kind.SafeAccount, Kind.Threat, Kind.Bait, Kind.AccountLink, Kind.LinkBait, Kind.Authority) -> false
                k == Kind.TechSupport -> hasPhone || link
                k == Kind.AccountLink -> link || linkSaid.containsMatchIn(t) || avoidThreat.containsMatchIn(t) || (hasPhone || callBack.containsMatchIn(t) || callNow.containsMatchIn(t)) && simBlock.containsMatchIn(t)
                // A bank's own debit alert names the masked account and a way to block the card.
                k == Kind.Callback -> (hasPhone || callBack.containsMatchIn(t)) && !bankAlert.containsMatchIn(t)
                k == Kind.Marketplace -> isMoney
                k == Kind.Inheritance -> isMoney
                k == Kind.LinkBait -> link
                k == Kind.GameTest -> link || Regex("""\b(download|install|exe|zip|apk)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)
                k == Kind.FakeRecruiter -> job.containsMatchIn(t)
                k == Kind.IdentityAsk -> asksToDo.containsMatchIn(t)
                k == Kind.CodeTheft -> handOver.containsMatchIn(t)
                k == Kind.Delivery -> link || linkSaid.containsMatchIn(t)
                k == Kind.BankChange -> isMoney && asksToDo.containsMatchIn(t) || Regex("""\b(use|send|pay)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)
                k == Kind.PaidListing -> isCrypto
                k == Kind.Charity -> true
                k == Kind.JobFee -> job.containsMatchIn(t) && asksForMoney.containsMatchIn(t)
                k == Kind.SeekerBait -> link || act.containsMatchIn(t)
                k == Kind.SecretPhrase -> !(selfTalk.containsMatchIn(t) && !Regex("""\byour\b""", RegexOption.IGNORE_CASE).containsMatchIn(t) && !request.containsMatchIn(t))
                k == Kind.InvestPitch -> isMoney
                k == Kind.UrgentSend -> isCrypto || urgentInvesting.containsMatchIn(t)
                k in needsCrypto -> isCrypto
                k in needsMoney -> isMoney
                else -> true
            }
        }
        if (payBack.containsMatchIn(t) && emergency.containsMatchIn(t) && moneyRequest.containsMatchIn(t)) found = found + Kind.EmergencyAsk
        if (found.none { it.alone } && !warns) scored(t, isCrypto, protective)?.let { found = found + it }
        // A message can carry a whole slow playbook at once ("my platform made me 40k, I'll open an account for you").
        if (found.none { it.alone } && Playbook.match(found.filter { !it.alone }.toSet()) in setOf(Playbook.PigButchering, Playbook.InvestmentGrooming, Playbook.RomanceMoney)) {
            found = found + Kind.InvestPitch
        }
        // Urgency alone is everyday life ("call me now"); it counts only next to crypto or another sign.
        if (found.filter { it.alone } == listOf(Kind.UrgentSend) && !isCrypto && !urgentInvesting.containsMatchIn(t)) found = found - Kind.UrgentSend
        // A new number is only the scam when money is asked for in the same message.
        // A new number is only the scam when money is asked for in the same message; otherwise it's a cue.
        if (Kind.NewNumber in found && !asksForMoney.containsMatchIn(t)) found = found - Kind.NewNumber + Kind.NewContact
        return found.distinct()
    }

    /** The alert for one message on its own, or null. */
    fun check(text: String): Match? {
        val t = normalize(text)
        val alerts = kinds(t).filter { it.alone }
        if (alerts.isEmpty()) return null
        return Match(alerts, quote(t), target(t))
    }

    /** The quieter moves in the message, for [ChatMemory]. */
    fun cues(text: String): List<Kind> = kinds(text).filter { !it.alone }

    fun isCrypto(text: String) = crypto.containsMatchIn(text)

    /** The first link in the message, for a one-tap Reality Check. */
    fun target(text: String): String? =
        url.find(text)?.value?.trimEnd('.', ',', ')', '!', '?')?.takeIf { '.' in it && !it.matches(Regex("""\d+(\.\d+)+""")) }

    /** Every link in the message. */
    fun links(text: String): List<String> = url.findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?') }
        .filter { '.' in it && !it.matches(Regex("""\d+(\.\d+)+""")) }.toList()

    private val base58 = Regex("""(?<![1-9A-HJ-NP-Za-km-z])[1-9A-HJ-NP-Za-km-z]{32,44}(?![1-9A-HJ-NP-Za-km-z])""")

    /** Tokens nobody needs checking: SOL, USDC, USDT and SKR. */
    private val wellKnown = setOf(
        "So11111111111111111111111111111111111111112",
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
        "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
    )

    /**
     * Solana addresses in the message, at most two: a token ("CA: 4tie…pump", or a pump.fun or
     * Jupiter link with one in it), or a wallet to pay, which the server checks as a wallet. Only
     * when the message talks about crypto or names a launch site, so an address in an ordinary
     * message stays on the phone.
     */
    fun mints(text: String): List<String> {
        val launch = Regex("""pump\.fun|jup\.ag|dexscreener|birdeye|raydium|\bCA\b|contract""", RegexOption.IGNORE_CASE)
        if (!crypto.containsMatchIn(text) && !launch.containsMatchIn(text)) return emptyList()
        return base58.findAll(text).map { it.value }.filter { it !in wellKnown && it.any(Char::isDigit) && it.any(Char::isUpperCase) }
            .distinct().take(2).toList()
    }

    fun quote(t: String) = if (t.length <= 140) t else t.take(137).trimEnd() + "…"
}
