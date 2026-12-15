package app.reved.chat

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.edit
import app.reved.BuildConfig
import app.reved.MainActivity
import app.reved.R
import app.reved.check.ProfitClaims
import app.reved.guard.GuardService
import app.reved.guard.GuardStore
import app.reved.guard.ProtectionEvent
import app.reved.guard.ProtectionLog
import app.reved.net.ClaimsResult
import app.reved.net.PlatformResult
import app.reved.net.RevedApi
import app.reved.net.TokenCheck
import java.util.Locale

/**
 * Checks what arrives in your chats without you pasting anything: every link is compared with
 * the exchanges CoinGecko tracks, and every "profit" quoted in a message is compared with
 * CoinGecko's price history. Only a link's site, a Solana address, or a coin with the price and
 * date someone quoted leaves the phone; the message itself never does.
 *
 * A link that imitates an exchange, or profits that never happened, raise a notification at once
 * and count as pressure, so opening a wallet in the next hour shows the warning.
 */
object ChatScanner {
    /** Sites everyone shares all day; checking them would only send their names around. */
    private val EVERYDAY = setOf(
        "google.com", "youtube.com", "youtu.be", "facebook.com", "fb.com", "instagram.com", "whatsapp.com",
        "wa.me", "x.com", "twitter.com", "tiktok.com", "wikipedia.org", "apple.com", "microsoft.com",
        "amazon.com", "netflix.com", "spotify.com", "linkedin.com", "github.com", "reddit.com",
        "coingecko.com", "solana.com", "solanamobile.com", "phantom.app", "phantom.com",
    )
    private const val RECHECK_MS = 24 * 3_600_000L
    private const val MAX_PER_HOUR = 30
    /** A message whose check failed (offline, or the server busy) is tried again for this long. */
    private const val RETRY_MS = 3_600_000L
    private const val MAX_RETRIES = 10

    /** Domains in [text] worth checking, at most three. */
    fun domainsToCheck(text: String): List<String> = PressureRules.links(text)
        .mapNotNull { domainOf(it) }
        .filter { d -> EVERYDAY.none { d == it || d.endsWith(".$it") } }
        .distinct()
        .take(3)

    internal fun domainOf(link: String): String? {
        val host = link.lowercase(Locale.ROOT)
            .removePrefix("https://").removePrefix("http://")
            .substringBefore('/').substringBefore('?').substringBefore('#').substringBefore(':')
            .removePrefix("www.")
        return host.takeIf { '.' in it && it.any { c -> c.isLetter() } }
    }

    /** What to tell the person about a link, or null to stay quiet. */
    fun linkAlert(r: PlatformResult, cryptoTalk: Boolean): String? = when {
        r.verdict == "impersonation" -> "${r.domain ?: "This link"} imitates ${r.imitatesName ?: "a real exchange"}."
        // A brand's name on a domain that isn't the brand's, in a chat about crypto: say whose name it borrows.
        r.verdict == "lookalike" && cryptoTalk && r.imitatesName != null ->
            "${r.domain} uses ${r.imitatesName}'s name, but isn't ${r.imitatesDomain ?: "its real site"}."
        // An unknown site is everyday life, unless the chat is about crypto and the site is new.
        r.verdict == "not_tracked" && cryptoTalk && (r.domainAgeDays ?: Int.MAX_VALUE) < 180 ->
            "${r.domain} isn't an exchange CoinGecko knows, and it was registered ${r.domainAgeDays} days ago."
        else -> null
    }

    private val address = Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")

    /**
     * Whether Check can do anything with what a message sent: a link, a Solana address or a price
     * offer. A slow scam's friendly line has none of these, so there is nothing to check.
     */
    fun checkable(text: String?): Boolean = text != null && (
        address.matches(text.trim()) || PressureRules.target(text) != null ||
            PressureRules.mints(text).isNotEmpty() || ProfitClaims.offer(text) != null
        )

    /** The message's own price for the token it pushes, if far from CoinGecko's live price. */
    fun tokenPriceGap(text: String, r: TokenCheck): String? {
        val live = r.priceUsd ?: return null
        val quoted = ProfitClaims.quotedUsdPrice(text) ?: return null
        return ProfitClaims.priceGap(quoted, live, r.symbol)
    }

    fun claimsAlert(r: ClaimsResult): String? {
        val bad = r.results.firstOrNull { it.verdict == "fake_price" || it.verdict == "inflated_gain" } ?: return null
        return bad.headline
    }

    /** Called by [ChatListener] for each new chat message, off the main thread. */
    suspend fun scan(
        context: Context, app: String, text: String, now: Long = System.currentTimeMillis(), force: Boolean = false,
        /** What the alert calls it: "WhatsApp message", "screenshot". */
        noun: String = "$app message",
        /** When a retried message first failed: it's dropped an hour after that, not retried for ever. */
        queuedAt: Long? = null,
    ) {
        val retrying = queuedAt != null
        val store = GuardStore(context)
        val prefs = context.getSharedPreferences("scan", Context.MODE_PRIVATE)
        val api = RevedApi({ store.apiBase ?: BuildConfig.API_BASE }, { store.session })
        val cryptoTalk = PressureRules.isCrypto(text)
        val log = ProtectionLog(context)

        // Messages whose check failed earlier go first, now the phone may be back online.
        if (!retrying) {
            val due = takeRetries(prefs, now)
            forget(prefs, now)
            due.forEach { scan(context, it.app, it.text, now, noun = it.noun, queuedAt = it.at) }
        }
        var failed = false

        fun allowed(): Boolean {
            val hour = now / 3_600_000L
            val used = if (prefs.getLong("hour", 0) == hour) prefs.getInt("used", 0) else 0
            if (used >= MAX_PER_HOUR) return false
            prefs.edit { putLong("hour", hour); putInt("used", used + 1) }
            return true
        }

        for (domain in domainsToCheck(text)) {
            if (!force && now - prefs.getLong("seen.$domain", 0) < RECHECK_MS || !allowed()) continue
            // Marked as seen only once the check has answered, so a failed one is tried again.
            val r = runCatching { api.platform(domain) }.getOrNull() ?: run { failed = true; null } ?: continue
            prefs.edit { putLong("seen.$domain", now) }
            val why = linkAlert(r, cryptoTalk)
            store.recordScan(app, domain, why ?: r.headline, now, flagged = why != null)
            log.add(ProtectionEvent.LinkChecked, now)
            why?.let {
                log.add(ProtectionEvent.LinkCaught, now)
                alert(context, store, app, noun, text, domain, it, now)
            }
        }

        // A token pushed in the chat, checked with CoinGecko's onchain data.
        for (mint in PressureRules.mints(text)) {
            if (!force && now - prefs.getLong("seen.$mint", 0) < RECHECK_MS || !allowed()) continue
            val r = runCatching { api.token(mint, store.currency ?: "usd") }.getOrNull() ?: run { failed = true; null } ?: continue
            prefs.edit { putLong("seen.$mint", now) }
            if (r.verdict == "not_a_token") continue
            // A wallet address ("send it here"): only a young wallet that many strangers pay is flagged.
            if (r.isWallet) {
                store.recordScan(app, "Wallet " + mint.take(4) + "…", r.headline, now, flagged = r.risky)
                log.add(ProtectionEvent.TokenChecked, now)
                if (r.risky) {
                    log.add(ProtectionEvent.TokenCaught, now)
                    alert(context, store, app, noun, text, mint, r.headline, now)
                }
                continue
            }
            val gap = tokenPriceGap(text, r)
            // A coin someone pushes in a chat with warning signs (a holder with a big share, faked
            // volume, a sharp pump or sell-off) gets a heads-up too, not only an outright risky one.
            val flagged = r.risky || r.verdict == "caution" || gap != null
            store.recordScan(app, r.symbol?.let { "$$it" } ?: mint.take(6), gap ?: r.headline, now, flagged = flagged)
            log.add(ProtectionEvent.TokenChecked, now)
            if (flagged) {
                log.add(ProtectionEvent.TokenCaught, now)
                alert(context, store, app, noun, text, mint, if (r.risky || gap == null) r.headline else gap, now)
            }
        }

        // A coin offered at the seller's price ("OTC", "presale", "discount"), against CoinGecko's live price.
        var offerCaught = false
        ProfitClaims.offer(text)?.let { o ->
            val key = "seen.offer.${o.asset}.${o.priceUsd}"
            if (!force && now - prefs.getLong(key, 0) < RECHECK_MS || !allowed()) return@let
            val r = runCatching { api.offer(o.asset, o.priceUsd, store.currency ?: "usd") }.getOrNull() ?: run { failed = true; null } ?: return@let
            prefs.edit { putLong(key, now) }
            store.recordScan(app, r.symbol?.let { "$$it" } ?: o.asset, r.headline, now, flagged = r.risky)
            log.add(ProtectionEvent.TokenChecked, now)
            if (r.risky) {
                offerCaught = true
                log.add(ProtectionEvent.TokenCaught, now)
                alert(context, store, app, noun, text, text, r.headline, now)
            }
        }

        val claims = if (offerCaught) emptyList() else ProfitClaims.parse(text)
        if (claims.isNotEmpty() && allowed()) {
            val r = runCatching { api.claims(claims) }.getOrNull()
            if (r == null) failed = true
            r?.results?.firstOrNull()?.let { first ->
                val why = claimsAlert(r)
                store.recordScan(app, first.symbol ?: first.read.asset, why ?: first.headline, now, flagged = why != null)
                log.add(ProtectionEvent.ClaimsChecked, now)
                why?.let {
                    log.add(ProtectionEvent.ClaimsCaught, now)
                    alert(context, store, app, noun, text, text, it, now)
                }
            }
        }

        if (failed && !force) queueRetry(prefs, Retry(app, noun, text, queuedAt ?: now))
    }

    internal data class Retry(val app: String, val noun: String, val text: String, val at: Long)

    /** Keeps a message whose check failed, on this phone only, to try again on the next scan. */
    internal fun queueRetry(prefs: android.content.SharedPreferences, r: Retry) {
        val list = readRetries(prefs).filterNot { it.text == r.text } + r
        writeRetries(prefs, list.takeLast(MAX_RETRIES))
    }

    /** The messages to try again now; ones older than an hour are dropped. */
    internal fun takeRetries(prefs: android.content.SharedPreferences, now: Long): List<Retry> {
        val list = readRetries(prefs)
        if (list.isEmpty()) return emptyList()
        writeRetries(prefs, emptyList())
        return list.filter { now - it.at < RETRY_MS }
    }

    /** Drops "seen" marks once they're past the recheck window, so they don't pile up. */
    internal fun forget(prefs: android.content.SharedPreferences, now: Long) {
        val stale = prefs.all.filter { (k, v) -> k.startsWith("seen.") && (v as? Long)?.let { now - it >= RECHECK_MS } != false }.keys
        if (stale.isNotEmpty()) prefs.edit { stale.forEach { remove(it) } }
    }

    private fun readRetries(prefs: android.content.SharedPreferences): List<Retry> = runCatching {
        val arr = org.json.JSONArray(prefs.getString("retry", "[]"))
        (0 until arr.length()).map { i ->
            arr.getJSONObject(i).let { Retry(it.getString("app"), it.getString("noun"), it.getString("text"), it.getLong("at")) }
        }
    }.getOrDefault(emptyList())

    private fun writeRetries(prefs: android.content.SharedPreferences, list: List<Retry>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(org.json.JSONObject().put("app", it.app).put("noun", it.noun).put("text", it.text).put("at", it.at)) }
        prefs.edit { putString("retry", arr.toString()) }
    }

    private fun alert(context: Context, store: GuardStore, app: String, noun: String, text: String, check: String, why: String, now: Long) =
        warn(context, store, app, noun, text, check, why, why, now, source = "Data provided by CoinGecko")

    /**
     * Raises the alert at once, as a heads-up notification, and counts the message as pressure for
     * the next hour so opening a wallet shows the pause. [reason] completes "A message in WhatsApp …"
     * on the pause screen; [say] is the notification's sentence.
     */
    internal fun warn(context: Context, store: GuardStore, app: String, noun: String, text: String, check: String, reason: String, say: String, now: Long, source: String? = null) {
        val why = say
        store.recordChat(app, PressureRules.quote(text), now, check, reason)
        GuardService.createChannels(context)
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_CHECK)
            .apply { if (checkable(check)) putExtra(MainActivity.EXTRA_CHECK, check) }
        val pending = PendingIntent.getActivity(context, check.hashCode(), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, GuardService.CHANNEL_WARNING)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle("Careful with that $noun")
            .setContentText(why)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$why Don't send or buy anything because of it. Tap to see what Rede found." + (source?.let { "\n$it" } ?: "")))
            .apply { source?.let { setSubText(it) } }
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(SCAN_ID + (check.hashCode() and 0xff), n) }
    }

    private const val SCAN_ID = 100
}
