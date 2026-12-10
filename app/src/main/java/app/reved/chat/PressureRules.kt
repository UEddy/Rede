package app.reved.chat

/**
 * F2: deterministic scam-pressure patterns for chat messages. No model, no network: every match
 * can say which rule fired, and the rules are unit-tested against real scam scripts and ordinary
 * messages that must stay quiet.
 */
object PressureRules {
    enum class Kind(val label: String) {
        SecretPhrase("asks for your recovery phrase or private key"),
        RemoteAccess("asks you to install a remote-control app"),
        UnlockFee("asks for a fee or tax before you can withdraw"),
        GuaranteedReturns("promises guaranteed or impossible returns"),
        FakeSupport("claims to be support and asks you to verify your wallet"),
        UrgentSend("pushes you to send or buy right now"),
        SeekerBait("offers an SKR or Seeker airdrop, or asks you to verify your Genesis Token"),
    }

    data class Match(val kinds: List<Kind>, val quote: String, val target: String?)

    private val crypto = Regex(
        """\b(crypto|bitcoin|btc|eth|ethereum|sol|solana|usdt|usdc|tether|wallet|token|coin|airdrop|exchange|binance|phantom|trust ?wallet|metamask|blockchain|trading (account|platform))\b""",
        RegexOption.IGNORE_CASE,
    )

    private val rules: List<Pair<Kind, List<Regex>>> = listOf(
        Kind.SecretPhrase to listOf(
            """\b(seed|recovery|secret|backup|mnemonic)\s*(phrase|words|key)\b""",
            """\b(12|twelve|24|twenty[- ]four)[- ]words?\b""",
            """\bprivate\s*key\b""",
        ),
        Kind.RemoteAccess to listOf(
            """\b(install|download|open|get)\b.{0,40}\b(anydesk|any desk|teamviewer|team viewer|rustdesk|airdroid|quick ?support)\b""",
            """\b(anydesk|teamviewer|rustdesk)\b.{0,40}\b(code|id|number)\b""",
        ),
        Kind.UnlockFee to listOf(
            """\b(fee|tax|charge|deposit|commission|gas|clearance)\b.{0,50}\b(withdraw\w*|unlock\w*|release\w*|unfreeze|activate|claim)\b""",
            """\b(withdraw\w*|unlock\w*|release\w*|unfreeze|activate)\b.{0,50}\b(fee|tax|charge|deposit|commission|clearance)\b""",
            """\b(account|funds|profits?|balance)\b.{0,30}\b(frozen|locked|suspended|on hold)\b""",
        ),
        Kind.GuaranteedReturns to listOf(
            """\bguarantee[ds]?\b.{0,30}\b(profit|return|income|earning)s?\b""",
            """\b(double|triple|10x|100x)\b.{0,20}\b(your )?(money|crypto|investment|btc|sol|usdt|coins?)\b""",
            """\b\d{2,4}\s?%\s*(daily|weekly|a day|per day|every day|a week|per week)\b""",
            """\brisk[- ]?free\b.{0,30}\b(profit|return|trading|investment|income)\b""",
        ),
        Kind.FakeSupport to listOf(
            """\b(verify|validate|sync|rectify|restore|unlock)\b.{0,20}\b(your )?(wallet|account)\b""",
            """\b(support|security|compliance|helpdesk|help desk)\s*(team|agent|department|desk)\b""",
        ),
        Kind.UrgentSend to listOf(
            """\b(send|transfer|deposit|pay|move|buy|invest|ape|join)\b.{0,50}\b(now|immediately|asap|urgent\w*|right away|today|tonight|within \d+\s*(min|mins|minutes|hours?|hrs?))\b""",
            """\b(buy|invest|get in|ape)\b.{0,40}\b(before|until)\b.{0,30}\b(pump|moon|launch|listing|it'?s gone|sold out|ends|closes|too late)\b""",
            """\b(presale|pre-sale|whitelist|allocation|private sale)\b.{0,40}\b(ends?|closes?|closing|last|only|left|spots?)\b""",
            """\b(urgent\w*|immediately|right now|last chance|before it'?s too late|expires? (today|soon|in))\b""",
        ),
        // Real SKR rewards and Genesis Tokens show up in the Seeker's own wallet. Nobody needs you
        // to claim or verify them through a link in a chat.
        Kind.SeekerBait to listOf(
            """\b(skr|seeker|genesis token|saga)\b.{0,40}\b(airdrop|claim\w*|reward\w*|allocation|verif\w*|validat\w*|eligib\w*|unlock\w*|bonus)\b""",
            """\b(airdrop|claim\w*|reward\w*|allocation|verif\w*|validat\w*|eligib\w*|unlock\w*|bonus)\b.{0,40}\b(skr|seeker|genesis token)\b""",
        ),
    ).map { (k, ps) -> k to ps.map { Regex(it, RegexOption.IGNORE_CASE) } }

    /** Kinds that are scams on their own; the others also need a crypto word in the message. */
    private val standalone = setOf(Kind.SecretPhrase, Kind.RemoteAccess, Kind.SeekerBait)

    private val url = Regex("""\b((https?://)?([a-z0-9-]+\.)+[a-z]{2,}(/\S*)?)""", RegexOption.IGNORE_CASE)

    fun check(text: String): Match? {
        val t = text.replace(Regex("""\s+"""), " ").trim()
        if (t.length < 8) return null
        val hits = rules.filter { (_, ps) -> ps.any { it.containsMatchIn(t) } }.map { it.first }
        if (hits.isEmpty()) return null
        val isCrypto = crypto.containsMatchIn(t)
        val counted = hits.filter { it in standalone || isCrypto }
        // Urgency alone is everyday life ("call me now"); it counts only next to another sign or crypto.
        if (counted.isEmpty() || counted == listOf(Kind.UrgentSend) && !isCrypto) return null
        if (counted == listOf(Kind.FakeSupport) && !isCrypto) return null
        return Match(counted, quote(t), target(t))
    }

    /** The first link in the message, for a one-tap Reality Check. */
    fun target(text: String): String? =
        url.find(text)?.value?.trimEnd('.', ',', ')', '!', '?')?.takeIf { '.' in it && !it.matches(Regex("""\d+(\.\d+)+""")) }

    /** Every link in the message. */
    fun links(text: String): List<String> = url.findAll(text).map { it.value.trimEnd('.', ',', ')', '!', '?') }
        .filter { '.' in it && !it.matches(Regex("""\d+(\.\d+)+""")) }.toList()

    fun isCrypto(text: String) = crypto.containsMatchIn(text)

    private val base58 = Regex("""(?<![1-9A-HJ-NP-Za-km-z])[1-9A-HJ-NP-Za-km-z]{32,44}(?![1-9A-HJ-NP-Za-km-z])""")

    /** Tokens nobody needs checking: SOL, USDC, USDT and SKR. */
    private val wellKnown = setOf(
        "So11111111111111111111111111111111111111112",
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
        "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
    )

    /**
     * Solana token addresses in the message, at most two: "CA: 4tie…pump", or a pump.fun or
     * Jupiter link with one in it. Only when the message talks about crypto or names a launch
     * site, so a wallet address someone sends you for rent stays out of it.
     */
    fun mints(text: String): List<String> {
        val launch = Regex("""pump\.fun|jup\.ag|dexscreener|birdeye|raydium|\bCA\b|contract""", RegexOption.IGNORE_CASE)
        if (!crypto.containsMatchIn(text) && !launch.containsMatchIn(text)) return emptyList()
        return base58.findAll(text).map { it.value }.filter { it !in wellKnown && it.any(Char::isDigit) && it.any(Char::isUpperCase) }
            .distinct().take(2).toList()
    }

    fun quote(t: String) = if (t.length <= 140) t else t.take(137).trimEnd() + "…"
}
