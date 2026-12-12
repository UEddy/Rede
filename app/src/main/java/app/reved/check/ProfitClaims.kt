package app.reved.check

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * One thing a "profits" screenshot claims, read from its text on the phone. Only these numbers
 * go to the reved API; the picture itself never leaves the device.
 */
data class ProfitClaim(
    /** Ticker as written on the screen, upper case: "SOL", "BTC". */
    val asset: String,
    val price: Double? = null,
    /** Lower case ISO code. */
    val currency: String = "usd",
    /** Day the price is for. Null means "recently". */
    val date: LocalDate? = null,
    /** Price move the screen claims, in percent, after taking leverage out. */
    val gainPct: Double? = null,
    /** Start of the period for [gainPct], or for an entry price with no date. */
    val since: LocalDate? = null,
    /** Leverage shown next to the gain, already taken out of [gainPct]. */
    val leverage: Int? = null,
    /** "long" or "short" when the screen says which; a short gains when the price falls. */
    val side: String? = null,
    /** "Entry price", "ROI 20x", ...: what reved read, shown to the person. */
    val label: String,
)

/**
 * Turns the text of a trading screenshot into claims CoinGecko can check. Built for the text
 * ML Kit returns, which is one block per line and often puts a label and its value on separate
 * lines ("Entry Price" / "182.40").
 *
 * It only takes numbers it can tie to a coin: a price after a price label or a currency sign,
 * and a gain written as "+123%" or after ROI/PNL/profit. Amounts ("0.5 BTC"), times and years
 * are ignored, so an ordinary screen yields nothing rather than a false alarm.
 */
object ProfitClaims {

    /** Coins people are shown fake profits in. Stablecoins are left out: they're the quote side. */
    private val TICKERS = setOf(
        "BTC", "ETH", "SOL", "BNB", "XRP", "DOGE", "ADA", "AVAX", "TON", "TRX", "DOT", "LINK", "LTC",
        "BCH", "SHIB", "PEPE", "BONK", "WIF", "JUP", "SKR", "SUI", "APT", "NEAR", "ATOM", "XLM", "ETC",
        "FIL", "ARB", "OP", "INJ", "SEI", "TIA", "RNDR", "RENDER", "PYTH", "JTO", "RAY", "HBAR", "ICP",
        "UNI", "AAVE", "XMR", "POL", "MATIC", "TAO", "FET", "ENA", "ONDO", "HYPE", "TRUMP", "FLOKI",
    )
    private val NAMES = mapOf(
        "bitcoin" to "BTC", "ethereum" to "ETH", "solana" to "SOL", "dogecoin" to "DOGE", "ripple" to "XRP",
        "cardano" to "ADA", "litecoin" to "LTC", "toncoin" to "TON", "tron" to "TRX", "polkadot" to "DOT",
        "chainlink" to "LINK", "avalanche" to "AVAX", "bonk" to "BONK", "jupiter" to "JUP",
    )
    private val QUOTES = listOf("USDT", "USDC", "USD", "BUSD", "FDUSD", "EUR", "PERP")

    private val CURRENCY_SIGNS = mapOf('$' to "usd", '€' to "eur", '£' to "gbp", '₦' to "ngn", '₹' to "inr", '¥' to "jpy")
    private val CURRENCY_CODES = mapOf(
        "USD" to "usd", "USDT" to "usd", "USDC" to "usd", "EUR" to "eur", "GBP" to "gbp", "NGN" to "ngn", "INR" to "inr",
    )

    private val NUMBER = """\d{1,3}(?:[, ]\d{3})+(?:\.\d+)?|\d{1,3}(?:\.\d{3})+,\d+|\d+(?:[.,]\d+)?"""
    private val PRICE_LABEL = Regex(
        """(?i)\b(entry(?:\s+price)?|open(?:ing)?\s+price|avg\.?\s+(?:entry\s+)?price|average\s+price|buy\s+price|bought\s+(?:\S+\s+){0,2}at|sell\s+price|sold\s+(?:\S+\s+){0,2}at|close\s+price|closing\s+price|exit\s+price|mark\s+price|last\s+price|current\s+price|market\s+price|price)\b""",
    )
    /** Prices that never traded: liquidation, take-profit, stop and trigger levels. */
    private val HYPOTHETICAL = Regex("""(?i)\b(liq|liquidation|tp|sl|take\s*profit|stop|trigger|target)\b""")
    /** Values of a holding, not a price per coin. */
    private val HOLDING = Regex("""(?i)\b(balance|value|total|worth|holdings?|equity|margin|size|amount)\b""")
    private val SIGNED_PRICE = Regex("""([$€£₦₹¥])\s?($NUMBER)""")
    private val SIGN_AFTER = Regex("""($NUMBER)\s?([$€£₦₹¥])""")
    private val CODED_PRICE = Regex("""($NUMBER)\s?(USDT|USDC|USD|EUR|GBP|NGN|INR)\b""")
    private val PLUS_PCT = Regex("""[+＋]\s?($NUMBER)\s?%""")
    private val GAIN_LABEL = Regex("""(?i)\b(roi|roe|pnl\s*%?|unrealized\s+pnl|profit|gain|return|yield)\b""")
    private val ANY_PCT = Regex("""(-?\s?$NUMBER)\s?%""")
    private val LEVERAGE = Regex("""(?i)(?:\b(?:cross|isolated|leverage)\b\D{0,6}(\d{1,3})\s?[x×]|\b(\d{1,3})\s?[x×]\b)""")
    /** A bare "3x" is leverage only on a trading line, not in "SOL will 3x" or "did a 10x". */
    private val SIDE_LONG = Regex("""(?i)(?<!\bas |\bhow |\bso )\b(long|buy ?/ ?long|open long)\b(?! (as|time|ago|term))""")
    private val SIDE_SHORT = Regex("""(?i)\b(short|sell ?/ ?short|open short)\b""")
    private val POSITION = Regex("""(?i)\b(long|short|perp\w*|futures|position|cross|isolated|leverage|margin|liq\w*)\b""")
    private val PROSPECT = Regex("""(?i)\b(will|could|can|gonna|going to|to|might|did|a|an|easy|another)\s+(\d{1,3})\s?[x×]\b""")
    private val ISO_DATE = Regex("""\b(20\d\d)[-/.](\d{1,2})[-/.](\d{1,2})\b""")
    private val DMY_DATE = Regex("""\b(\d{1,2})[-/.](\d{1,2})[-/.](20\d\d)\b""")
    private val MONTH_FIRST = Regex("""(?i)\b(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?\s+(\d{1,2})(?:st|nd|rd|th)?,?(?:\s+(20\d\d))?\b""")
    private val DAY_FIRST = Regex("""(?i)\b(\d{1,2})(?:st|nd|rd|th)?\s+(jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\.?,?(?:\s+(20\d\d))?\b""")
    /** Exchanges print "11-28 14:32" with no year. */
    private val SHORT_DATE_TIME = Regex("""\b(\d{1,2})-(\d{1,2})\s+\d{1,2}:\d{2}\b""")
    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    fun parse(text: String, today: LocalDate = LocalDate.now()): List<ProfitClaim> {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return emptyList()

        // Which coin each line is about: the last one named at or above it.
        val assetAt = arrayOfNulls<String>(lines.size)
        var current: String? = null
        lines.forEachIndexed { i, line -> assetIn(line)?.let { current = it }; assetAt[i] = current }
        val firstAsset = assetAt.firstOrNull { it != null } ?: return emptyList()
        fun assetFor(i: Int) = assetAt[i] ?: firstAsset

        val dates = lines.flatMap { datesIn(it, today) }.distinct().sorted()
        val leverage = lines.firstNotNullOfOrNull { l ->
            LEVERAGE.find(l)?.takeIf { m -> m.groupValues[1].isNotEmpty() || (POSITION.containsMatchIn(l) && !PROSPECT.containsMatchIn(l)) }
                ?.let { m -> (m.groupValues[1].ifEmpty { m.groupValues[2] }).toIntOrNull() }
        }
            ?.takeIf { it in 2..200 }

        // A short gains when the price falls, so the check needs to know which way the bet went.
        val longs = lines.any { SIDE_LONG.containsMatchIn(it) }
        val shorts = lines.any { SIDE_SHORT.containsMatchIn(it) }
        val side = when {
            shorts && !longs -> "short"
            longs && !shorts -> "long"
            else -> null
        }

        val claims = mutableListOf<ProfitClaim>()

        // Prices: after a label (same line or the next one), or written with a currency.
        lines.forEachIndexed { i, line ->
            if (HYPOTHETICAL.containsMatchIn(line)) return@forEachIndexed
            val label = PRICE_LABEL.find(line)
            if (label != null) {
                val after = line.substring(label.range.last + 1)
                val value = priceIn(after) ?: lines.getOrNull(i + 1)?.takeIf { PRICE_LABEL.find(it) == null && !HYPOTHETICAL.containsMatchIn(it) }?.let { priceIn(it, bare = true) }
                    ?: priceIn(after, bare = true)
                if (value != null) {
                    val kind = label.value.lowercase(Locale.ROOT)
                    val opening = listOf("entry", "open", "avg", "average", "buy", "bought").any { kind.startsWith(it) }
                    val dated = when {
                        dates.isEmpty() -> null
                        opening -> dates.first()
                        kind.startsWith("sell") || kind.startsWith("sold") || kind.startsWith("close") || kind.startsWith("closing") || kind.startsWith("exit") -> dates.last()
                        else -> null
                    }
                    claims += ProfitClaim(
                        asset = assetFor(i),
                        price = value.first,
                        currency = value.second,
                        date = dated,
                        since = when {
                            dated != null -> null
                            // An entry price with no date could be from any time in the last few months.
                            opening -> today.minusDays(90)
                            // A mark or last price on a dated position: any time since it opened.
                            dates.isNotEmpty() && !dates.first().isAfter(today) -> dates.first()
                            else -> null
                        },
                        label = label.value.replaceFirstChar { it.uppercase() },
                    )
                }
            } else {
                // "$412.50" on a line that names the coin.
                val signed = SIGNED_PRICE.find(line)
                // Only when the price is the line's one number: "SOL 12.5 $812" is a holding's value.
                val alone = signed != null && !line.removeRange(signed.range).contains(Regex("""\d"""))
                if (signed != null && alone && assetIn(line) != null && !line.contains('%') && !HOLDING.containsMatchIn(line)) {
                    parseNumber(signed.groupValues[2])?.let {
                        claims += ProfitClaim(assetFor(i), it, CURRENCY_SIGNS.getValue(signed.groupValues[1][0]), dates.singleOrNull(), label = "Price")
                    }
                }
            }
        }

        // Gain: "+695.72%", or a percentage after ROI / PNL / profit.
        val gain = lines.indices.firstNotNullOfOrNull { i ->
            val line = lines[i]
            val labelled = GAIN_LABEL.find(line)?.let { m ->
                ANY_PCT.find(line.substring(m.range.last + 1))?.groupValues?.get(1)
                    ?: lines.getOrNull(i + 1)?.let { ANY_PCT.find(it)?.groupValues?.get(1) }
            }
            (labelled ?: PLUS_PCT.find(line)?.groupValues?.get(1))?.let { raw -> parseNumber(raw.replace(" ", ""))?.let { it to i } }
        }
        if (gain != null && gain.first > 0) {
            val (pct, i) = gain
            claims += ProfitClaim(
                asset = assetFor(i),
                gainPct = if (leverage != null) pct / leverage else pct,
                leverage = leverage,
                side = side,
                since = dates.firstOrNull()?.takeIf { dates.size > 1 || it.isBefore(today) },
                label = if (leverage != null) "Gain ${fmtPct(pct)} at ${leverage}x" else "Gain ${fmtPct(pct)}",
            )
        }

        return claims.distinctBy { listOf(it.asset, it.price, it.gainPct, it.date) }.take(5)
    }

    /**
     * The price a message quotes for the coin it pushes, in USD: "now $0.0042", "0.0042 USDT",
     * "price: 0.0042". Null when it quotes none, or when the only dollar figure is an amount
     * ("buy $500 worth", "made $12,000").
     */
    fun quotedUsdPrice(text: String): Double? {
        for (line in text.lines()) {
            if (HYPOTHETICAL.containsMatchIn(line) || HOLDING.containsMatchIn(line)) continue
            val label = PRICE_LABEL.find(line)
            val after = label?.let { line.substring(it.range.last + 1) }
            val labelled = after?.let { a ->
                SIGNED_PRICE.find(a)?.takeIf { it.groupValues[1] == "$" }?.groupValues?.get(2)
                    ?: CODED_PRICE.find(a)?.takeIf { it.groupValues[2].startsWith("USD") }?.groupValues?.get(1)
                    ?: Regex("""^\W{0,3}($NUMBER)""").find(a)?.groupValues?.get(1)
            }
            // Unlabelled, only a figure under a dollar: that is a coin's price, not an amount.
            val small = SIGNED_PRICE.findAll(line).filter { it.groupValues[1] == "$" }.map { it.groupValues[2] }
                .plus(CODED_PRICE.findAll(line).filter { it.groupValues[2].startsWith("USD") }.map { it.groupValues[1] })
                .firstOrNull { (parseNumber(it) ?: 1.0) < 1.0 }
            (labelled ?: small)?.let { raw -> parseNumber(raw)?.takeIf { it > 0 }?.let { return it } }
        }
        return null
    }

    /** A coin offered at the seller's own price: "selling SKR at $0.02", "$GROK presale 0.004 USDT". */
    data class Offer(val asset: String, val priceUsd: Double)

    private val OFFER = Regex(
        """(?i)\b(otc|over[\s-]the[\s-]counter|pre-?sale|private\s+sale|seed\s+round|whitelist|allocation|selling|discount\w*|below\s+(the\s+)?market|under\s+(the\s+)?market|wholesale|bulk\s+(deal|price|buy))\b""",
    )
    private val OFFER_PRICE = Regex("""(?i)(?:\bat|\bfor|@|\bonly|\bprice:?)\s*(?:\$\s?($NUMBER)|($NUMBER)\s?(?:usdt|usdc|usd)\b|($NUMBER)\s?(?:each|per|/\s?(?:coin|token)))""")
    private val CASHTAG = Regex("""\$([A-Za-z][A-Za-z0-9]{1,9})\b""")
    private val STABLES = setOf("USDT", "USDC", "USD", "BUSD", "FDUSD", "DAI", "PYUSD", "EUR", "USDS")

    /**
     * The coin a message offers and the price it asks per coin, in USD, when the message reads as
     * an offer (OTC, presale, discount, "selling"). The price per coin is the smallest figure
     * offered, so "minimum $500, SKR at $0.02" reads $0.02. Stablecoins are the payment, not the offer.
     */
    fun offer(text: String): Offer? {
        if (!OFFER.containsMatchIn(text)) return null
        val asset = text.lines().firstNotNullOfOrNull { assetIn(it) }
            ?: CASHTAG.findAll(text).map { it.groupValues[1].uppercase(Locale.ROOT) }.firstOrNull { it !in STABLES }
            ?: return null
        if (asset in STABLES) return null
        val offered = OFFER_PRICE.findAll(text).mapNotNull { m -> parseNumber(m.groupValues.drop(1).first { it.isNotEmpty() }) }
            .filter { it > 0 }.minOrNull()
        val price = offered ?: quotedUsdPrice(text) ?: return null
        return Offer(asset, price)
    }

    /**
     * What to say when a message's price for a token is far from its live price on CoinGecko: a
     * pump group quoting a "launch price" that is already gone, or a fake chart. Within half or
     * double the live price says nothing, since small coins move that much in a day.
     */
    fun priceGap(quoted: Double, liveUsd: Double, symbol: String?): String? {
        if (liveUsd <= 0) return null
        val ratio = quoted / liveUsd
        if (ratio in 0.5..2.0) return null
        val coin = symbol?.let { "$$it" } ?: "this coin"
        val times = if (ratio > 1) ratio else 1 / ratio
        val how = if (times >= 10) "%.0f times".format(Locale.US, times) else "%.1f times".format(Locale.US, times)
        val side = if (ratio > 1) "lower" else "higher"
        return "The message says ${usd(quoted)}. CoinGecko's pools have $coin at ${usd(liveUsd)}, $how $side."
    }

    internal fun usd(p: Double): String = when {
        p >= 1 -> "$" + "%,.2f".format(Locale.US, p)
        else -> "$" + java.math.BigDecimal(p).round(java.math.MathContext(3)).stripTrailingZeros().toPlainString()
    }

    private fun fmtPct(p: Double) = "+" + (if (p >= 100) "%.0f" else "%.1f").format(Locale.US, p) + "%"

    /** The coin a line names: "SOLUSDT", "SOL/USDT", "BTC-PERP", "Solana", "$BONK". */
    internal fun assetIn(line: String): String? {
        for (word in Regex("""[A-Za-z$][A-Za-z0-9$/\-]*""").findAll(line)) {
            val w = word.value.trim('$')
            val upper = w.uppercase(Locale.ROOT)
            if (w.length >= 2 && w == upper || word.value.startsWith('$')) {
                val base = upper.split('/', '-').first()
                if (base in TICKERS) return base
                QUOTES.firstOrNull { base.endsWith(it) && base.length > it.length }?.let { q ->
                    val stem = base.removeSuffix(q)
                    if (stem in TICKERS) return stem
                }
            }
            NAMES[w.lowercase(Locale.ROOT)]?.let { return it }
        }
        return null
    }

    /** A price in [s]: with a currency sign or code, or, if [bare], the first plain number. */
    private fun priceIn(s: String, bare: Boolean = false): Pair<Double, String>? {
        SIGNED_PRICE.find(s)?.let { m -> parseNumber(m.groupValues[2])?.let { return it to CURRENCY_SIGNS.getValue(m.groupValues[1][0]) } }
        SIGN_AFTER.find(s)?.let { m -> parseNumber(m.groupValues[1])?.let { return it to CURRENCY_SIGNS.getValue(m.groupValues[2][0]) } }
        CODED_PRICE.find(s)?.let { m -> parseNumber(m.groupValues[1])?.let { return it to CURRENCY_CODES.getValue(m.groupValues[2]) } }
        if (!bare || s.contains('%') || Regex("""\d{1,2}:\d{2}""").containsMatchIn(s)) return null
        val m = Regex(NUMBER).find(s) ?: return null
        return parseNumber(m.value)?.takeIf { it > 0 }?.let { it to "usd" }
    }

    /** "68,420.50", "68 420.50", "68.420,50", "0,5", "182.4". */
    internal fun parseNumber(raw: String): Double? {
        val s = raw.trim().replace(" ", "")
        val lastDot = s.lastIndexOf('.')
        val lastComma = s.lastIndexOf(',')
        val normal = when {
            lastDot >= 0 && lastComma >= 0 -> if (lastComma > lastDot) s.replace(".", "").replace(',', '.') else s.replace(",", "")
            lastComma >= 0 -> if (s.length - lastComma - 1 == 3 && s.count { it == ',' } >= 1 && !s.startsWith("0,")) s.replace(",", "") else s.replace(',', '.')
            else -> s
        }
        return normal.toDoubleOrNull()
    }

    internal fun datesIn(line: String, today: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        fun add(y: Int?, m: Int, d: Int) {
            val year = y ?: today.year
            val date = runCatching { LocalDate.of(year, m, d) }.getOrNull() ?: return
            // "Dec 28" read on 3 Jan means last December.
            out += if (y == null && date.isAfter(today)) date.minusYears(1) else date
        }
        ISO_DATE.findAll(line).forEach { add(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }
        DMY_DATE.findAll(line).forEach {
            val a = it.groupValues[1].toInt()
            val b = it.groupValues[2].toInt()
            // 28/11/2026 is day-first; 11/28/2026 can only be month-first. 03/04 reads day-first.
            if (b > 12) add(it.groupValues[3].toInt(), a, b) else add(it.groupValues[3].toInt(), b, a)
        }
        MONTH_FIRST.findAll(line).forEach { add(it.groupValues[3].toIntOrNull(), monthOf(it.groupValues[1]), it.groupValues[2].toInt()) }
        DAY_FIRST.findAll(line).forEach { add(it.groupValues[3].toIntOrNull(), monthOf(it.groupValues[2]), it.groupValues[1].toInt()) }
        if (out.isEmpty()) SHORT_DATE_TIME.findAll(line).forEach { add(null, it.groupValues[1].toInt(), it.groupValues[2].toInt()) }
        return out.filter { !it.isAfter(today) && it.isAfter(today.minusYears(5)) }
    }

    private fun monthOf(s: String) = MONTHS.indexOf(s.lowercase(Locale.ROOT).take(3)) + 1

    val ISO: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
}
