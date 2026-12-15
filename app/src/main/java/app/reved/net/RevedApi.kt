package app.reved.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.reved.check.ProfitClaim
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.net.UnknownHostException
import app.reved.BuildConfig

class ApiException(val status: Int, message: String) : IOException(message)

/**
 * Client for the Rede API. The API holds the CoinGecko key; the app never sees it.
 * Plain HttpURLConnection + org.json keeps the APK small and dependency-free.
 */
/**
 * [checker] is the signed-in session, sent with checks so the server counts them per wallet, not
 * per network: many phones can share one address behind a carrier or a venue's Wi-Fi.
 */
class RevedApi(private val baseUrl: () -> String, private val checker: () -> String?) {
    constructor(baseUrl: () -> String) : this(baseUrl, { null })

    companion object {
        /** The website, which passes /v1 through to the API, for networks that can't reach workers.dev. */
        const val WEBSITE = "https://tryrede.vercel.app"
        /** Set once the API's own address failed to resolve, for every client in the app. */
        @Volatile var viaWebsite = false
    }


    /** Needs the session from Sign-In With Solana: the API only values the wallet that signed in. */
    suspend fun walletValue(owner: String, currency: String, session: String?): WalletValue =
        WalletValue.from(request("GET", "/v1/wallet/value?owner=${enc(owner)}&currency=${enc(currency)}", null, session))

    suspend fun seeker(owner: String, currency: String, session: String?): SeekerStatus =
        SeekerStatus.from(request("GET", "/v1/seeker?owner=${enc(owner)}&currency=${enc(currency)}", null, session))

    suspend fun platform(url: String): PlatformResult = PlatformResult.from(get("/v1/platform?url=${enc(url)}"))

    /** A Seeker owner's report of a site or a Solana address as a scam; answers how many have reported it. */
    suspend fun report(target: String): Int = post("/v1/report", JSONObject().put("target", target)).getInt("reports")

    /** F6: only the numbers read from a screenshot are sent, never the picture. */
    suspend fun claims(claims: List<ProfitClaim>): ClaimsResult {
        val arr = JSONArray()
        claims.forEach { c ->
            arr.put(JSONObject().apply {
                put("asset", c.asset)
                c.price?.let { put("price", it) }
                put("currency", c.currency)
                c.date?.let { put("date", it.toString()) }
                c.gainPct?.let { put("gainPct", it) }
                c.since?.let { put("since", it.toString()) }
                c.leverage?.let { put("leverage", it) }
                c.side?.let { put("side", it) }
            })
        }
        return ClaimsResult.from(post("/v1/claims", JSONObject().put("claims", arr)), claims)
    }


    // F8: the Cool-off Vault (Squads v4, devnet). The API builds and pays for each transaction;
    // this phone signs it as a vault member.

    /** F7: a Solana token someone is pushing, checked with CoinGecko's onchain data. */
    /** A coin offered in a chat at the seller's price: only the ticker and that price are sent. */
    suspend fun offer(asset: String, priceUsd: Double, currency: String): OfferCheck =
        OfferCheck.from(get("/v1/offer?asset=${enc(asset)}&price=${enc(java.math.BigDecimal(priceUsd).round(java.math.MathContext(6)).toPlainString())}&currency=${enc(currency)}"))

    suspend fun token(mint: String, currency: String): TokenCheck =
        TokenCheck.from(get("/v1/token?mint=${enc(mint)}&currency=${enc(currency)}"))

    suspend fun createVault(owner: String, trusted: String, session: String?, waitSeconds: Int = 120, ownerProof: String? = null): NewVault =
        request("POST", "/v1/vault", JSONObject().put("owner", owner).put("trusted", trusted).put("timeLock", waitSeconds).put("ownerProof", ownerProof), session).let {
            NewVault(it.getString("multisig"), it.optString("grant", "allowance"))
        }

    /** Vaults this Rede key guards, each with the withdrawals waiting on it. [sign] signs with that key. */
    suspend fun guarding(member: String, currency: String, sign: (ByteArray) -> ByteArray): List<Guarded> {
        val minute = System.currentTimeMillis() / 60_000
        val sig = java.util.Base64.getEncoder().encodeToString(sign("reved: $member checks its vaults at $minute".toByteArray()))
        val j = get("/v1/guarding?member=${enc(member)}&at=$minute&sig=${enc(sig)}&currency=${enc(currency)}")
        val vaults = j.optJSONArray("vaults") ?: JSONArray()
        val solPrice = j.takeIf { it.has("solPrice") && !it.isNull("solPrice") }?.getDouble("solPrice")
        val cur = j.optString("currency", currency)
        return List(vaults.length()) { i ->
            val v = vaults.getJSONObject(i)
            val ws = v.optJSONArray("waiting") ?: JSONArray()
            Guarded(v.getString("multisig"), List(ws.length()) { k -> VaultState.withdrawal(ws.getJSONObject(k)) }, solPrice, cur)
        }
    }

    /** Vaults this wallet owns, newest last: how a new phone finds its vault again. */
    suspend fun owned(owner: String, session: String?): List<String> {
        val vaults = request("GET", "/v1/owned?owner=${enc(owner)}", null, session).optJSONArray("vaults") ?: JSONArray()
        return List(vaults.length()) { vaults.getString(it) }
    }

    suspend fun vault(multisig: String, currency: String): VaultState = VaultState.from(get("/v1/vault/${enc(multisig)}?currency=${enc(currency)}"))

    suspend fun prepareWithdrawal(multisig: String, member: String, to: String, lamports: Long, session: String?): Prepared =
        Prepared.from(request("POST", "/v1/vault/${enc(multisig)}/withdraw", JSONObject().put("member", member).put("to", to).put("lamports", lamports), session))

    /** An unsigned transfer from your wallet into the vault; the wallet signs and sends it. */
    /** The wallet only signs; Rede pays the fee and sends it, like every other vault step. */
    suspend fun prepareDeposit(multisig: String, from: String, lamports: Long): Prepared =
        Prepared.from(post("/v1/vault/${enc(multisig)}/deposit", JSONObject().put("from", from).put("lamports", lamports)).put("index", 0))

    /** A transaction the wallet signed whole (Seeker Connect signTransactions). */
    /** [seal] lets the server accept a priority fee the wallet added. */
    suspend fun submitSigned(signedTx: String, seal: String? = null): String =
        post("/v1/vault/submit", JSONObject().put("signedTx", signedTx).put("seal", seal)).getString("signature")

    suspend fun prepareCancel(multisig: String, member: String, index: Int): Prepared =
        Prepared.from(post("/v1/vault/${enc(multisig)}/cancel", JSONObject().put("member", member).put("index", index)))

    suspend fun prepareExecute(multisig: String, member: String, index: Int): Prepared =
        Prepared.from(post("/v1/vault/${enc(multisig)}/execute", JSONObject().put("member", member).put("index", index)))

    /** A dry run on Solana: would this withdrawal go through now? Nobody signs, nothing is sent. */
    suspend fun tryExecute(multisig: String, member: String, index: Int): String =
        post("/v1/vault/${enc(multisig)}/execute/try", JSONObject().put("member", member).put("index", index)).getString("reason")

    suspend fun submit(p: Prepared, signature: ByteArray): String =
        post("/v1/vault/submit", JSONObject().put("tx", p.tx).put("signer", p.signer).put("signature", android.util.Base64.encodeToString(signature, android.util.Base64.NO_WRAP)))
            .getString("signature")

    /** Recent breaches, what to do, and the scam messages that follow them. */
    suspend fun alerts(): AlertsFeed = AlertsFeed.from(get("/v1/alerts"))

    suspend fun nonce(): String = get("/v1/auth/nonce").getString("nonce")

    suspend fun signIn(address: String, signedMessage: String, signature: String): Session {
        val body = JSONObject().put("address", address).put("signedMessage", signedMessage).put("signature", signature)
        val json = post("/v1/auth/siws", body)
        return Session(json.getString("address"), json.getString("token"), json.getString("expiresAt"))
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun get(path: String) = request("GET", path, null)

    private suspend fun post(path: String, body: JSONObject) = request("POST", path, body)

    private suspend fun request(method: String, path: String, body: JSONObject?, session: String? = null): JSONObject = withContext(Dispatchers.IO) {
        val base = baseUrl().trimEnd('/')
        if (base != BuildConfig.API_BASE.trimEnd('/')) return@withContext call(base, method, path, body, session)
        if (viaWebsite) return@withContext call(WEBSITE, method, path, body, session)
        try {
            call(base, method, path, body, session)
        } catch (e: UnknownHostException) {
            // Some carriers' DNS won't resolve workers.dev; the website passes the same API through.
            // Switch for good only once the website answers: if neither resolves, the phone is offline
            // or Rede is kept off the network, and the next try should start from workers.dev again.
            val answer = try { call(WEBSITE, method, path, body, session) } catch (_: UnknownHostException) { throw e }
            viaWebsite = true
            answer
        }
    }

    private fun call(base: String, method: String, path: String, body: JSONObject?, session: String?): JSONObject {
        val conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("accept", "application/json")
            (session ?: runCatching { checker() }.getOrNull())?.let { setRequestProperty("authorization", "Bearer $it") }
            if (body != null) {
                doOutput = true
                setRequestProperty("content-type", "application/json")
            }
        }
        return try {
            if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299) {
                throw ApiException(code, json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Rede couldn't reach its data ($code).")
            }
            json ?: throw ApiException(code, "Unexpected answer from the Rede API.")
        } finally {
            conn.disconnect()
        }
    }
}

private fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotEmpty() }
private fun JSONObject.dbl(key: String): Double? = if (!has(key) || isNull(key)) null else optDouble(key).takeIf { !it.isNaN() }
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }

data class Session(val address: String, val token: String, val expiresAt: String)

data class WalletValue(
    val total: Double,
    val totalUsd: Double,
    val currency: String,
    val sol: Double,
    val tokens: Int,
    val unpriced: Int,
    /** Real SKR in the wallet, and its value in [currency] (null if CoinGecko couldn't price it). */
    val skr: Double = 0.0,
    val skrValue: Double? = null,
) {
    companion object {
        fun from(j: JSONObject): WalletValue {
            val total = j.getDouble("total")
            val totalUsd = j.getDouble("totalUsd")
            val holdings = j.optJSONArray("holdings")
            val skr = holdings?.let { h -> (0 until h.length()).map { h.getJSONObject(it) }.firstOrNull { it.optString("mint") == SeekerStatus.SKR_MINT } }
            val skrUsd = skr?.takeIf { !it.isNull("valueUsd") }?.getDouble("valueUsd")
            return WalletValue(
                total = total,
                totalUsd = totalUsd,
                currency = j.getString("currency"),
                sol = j.getDouble("sol"),
                tokens = holdings?.length() ?: 0,
                unpriced = j.optInt("unpriced"),
                skr = skr?.optDouble("amount", 0.0) ?: 0.0,
                // Holdings are priced in USD; the total is in the person's currency.
                skrValue = skrUsd?.let { if (totalUsd > 0) it * total / totalUsd else null },
            )
        }
    }
}

/** A token in the wallet that calls itself SKR or Seeker but isn't the real SKR mint. */
data class FakeToken(val mint: String, val name: String, val symbol: String, val amount: Double)

/** The wallet's Seeker side: Genesis Token, SKR priced by CoinGecko, and any fake SKR. */
data class SeekerStatus(
    val genesisMint: String?,
    val memberNumber: Int?,
    val skrAmount: Double,
    val skrValue: Double?,
    val currency: String,
    val lookalikes: List<FakeToken>,
) {
    companion object {
        const val SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"

        fun from(j: JSONObject): SeekerStatus {
            val g = j.optJSONObject("genesis")
            val skr = j.getJSONObject("skr")
            val fakes = j.optJSONArray("lookalikes")
            return SeekerStatus(
                genesisMint = g?.getString("mint"),
                memberNumber = g?.takeIf { !it.isNull("memberNumber") }?.getInt("memberNumber"),
                skrAmount = skr.getDouble("amount"),
                skrValue = skr.takeIf { !it.isNull("value") }?.getDouble("value"),
                currency = skr.getString("currency"),
                lookalikes = (0 until (fakes?.length() ?: 0)).map { i ->
                    val f = fakes!!.getJSONObject(i)
                    FakeToken(f.getString("mint"), f.getString("name"), f.getString("symbol"), f.getDouble("amount"))
                },
            )
        }
    }
}

/**
 * A vault the server just made. [grant] says whether it put free test SOL in: "genesis" (for a
 * Seeker Genesis Token holder), "allowance" (today's free allowance), "used" (this wallet had
 * its free SOL already) or "none_left" (today's allowance is gone).
 */
data class NewVault(val multisig: String, val grant: String) {
    val funded get() = grant == "genesis" || grant == "allowance"
}

enum class Tone { Safe, Caution, Danger, Neutral }

/** One finding about a token, e.g. "It started trading 12 minutes ago." */
data class TokenSignal(val tone: Tone, val text: String)

/** Token answers open to reports when an older API doesn't say: unlisted coins and wallets that stand out. */
private val REPORTABLE_TOKENS = setOf("risky", "no_pools", "caution", "wallet_risky", "wallet_caution")

data class TokenCheck(
    val mint: String,
    val verdict: String,
    val headline: String,
    val symbol: String?,
    val name: String?,
    val signals: List<TokenSignal>,
    /** Price in USD from the token's pools on CoinGecko, right now. */
    val priceUsd: Double? = null,
    /** Seeker owners and SKR wallets that reported it as a scam. */
    val reports: Int = 0,
    /** Whether it's open to reports: not a listed coin, a program or a wallet nothing stands out about. */
    val reportable: Boolean = false,
) {
    val tone: Tone
        get() = when (verdict) {
            "risky", "no_pools", "wallet_risky" -> Tone.Danger
            "caution", "wallet_caution" -> Tone.Caution
            "established" -> Tone.Safe
            else -> Tone.Neutral
        }

    /** Worth an alert when it came up in a chat. */
    val risky get() = verdict == "risky" || verdict == "no_pools" || verdict == "wallet_risky"

    /** Not a token but a wallet someone handed over, checked with Solana and CoinGecko's wallet data. */
    val isWallet get() = verdict.startsWith("wallet")

    companion object {
        fun from(j: JSONObject): TokenCheck {
            val sig = j.optJSONArray("signals")
            return TokenCheck(
                mint = j.getString("mint"),
                verdict = j.getString("verdict"),
                headline = j.getString("headline"),
                symbol = j.str("symbol"),
                name = j.str("name"),
                signals = if (sig == null) emptyList() else List(sig.length()) {
                    val o = sig.getJSONObject(it)
                    val tone = when (o.getString("level")) { "danger" -> Tone.Danger; "caution" -> Tone.Caution; "info" -> Tone.Neutral; else -> Tone.Safe }
                    TokenSignal(tone, o.getString("text"))
                },
                priceUsd = j.dbl("priceUsd"),
                reports = j.optInt("reports"),
                reportable = j.optBoolean("reportable", j.getString("verdict") in REPORTABLE_TOKENS),
            )
        }
    }
}

data class PlatformResult(
    val verdict: String,
    val headline: String,
    val domain: String?,
    val reasons: List<String>,
    val exchangeName: String?,
    val trustScore: Double?,
    val yearEstablished: Int?,
    val imitatesName: String?,
    val imitatesDomain: String?,
    val domainAgeDays: Int?,
    val exchangesTracked: Int,
    /** "wallet" or "app" when the site is a wallet or Solana app on Rede's list. */
    val appKind: String? = null,
    /** Seeker owners and SKR wallets that reported it as a scam. */
    val reports: Int = 0,
    /** Whether it's open to reports: a site Rede calls fake, or an unknown one that uses no brand's name. */
    val reportable: Boolean = false,
) {
    val tone: Tone
        get() = when (verdict) {
            "known_exchange", "known_app" -> Tone.Safe
            "impersonation" -> Tone.Danger
            "lookalike", "not_tracked", "user_content" -> Tone.Caution
            else -> Tone.Neutral
        }

    companion object {
        fun from(j: JSONObject): PlatformResult {
            val ex = j.optJSONObject("exchange")
            val im = j.optJSONObject("imitates")
            val app = j.optJSONObject("app")
            return PlatformResult(
                verdict = j.getString("verdict"),
                headline = j.getString("headline"),
                domain = j.str("domain"),
                reasons = j.optJSONArray("reasons").strings(),
                exchangeName = ex?.str("name"),
                trustScore = ex?.dbl("trustScore"),
                yearEstablished = ex?.takeIf { !it.isNull("yearEstablished") }?.optInt("yearEstablished"),
                imitatesName = im?.str("name"),
                imitatesDomain = im?.str("domain"),
                domainAgeDays = if (j.has("domainAgeDays") && !j.isNull("domainAgeDays")) j.getInt("domainAgeDays") else null,
                exchangesTracked = j.optInt("exchangesTracked"),
                appKind = app?.str("kind"),
                reports = j.optInt("reports"),
                reportable = j.optBoolean("reportable", j.getString("verdict") == "impersonation" || (j.getString("verdict") == "not_tracked" && im == null)),
            )
        }
    }
}


data class ClaimCheck(
    val read: ProfitClaim,
    val verdict: String,
    val headline: String,
    val coinName: String?,
    val symbol: String?,
    val low: Double?,
    val high: Double?,
    val currency: String?,
    val from: String?,
    val to: String?,
    val changePct: Double?,
) {
    val tone: Tone get() = verdictTone(verdict)
}

data class ClaimsResult(val verdict: String, val results: List<ClaimCheck>) {
    val tone: Tone get() = verdictTone(verdict)

    companion object {
        fun from(j: JSONObject, sent: List<ProfitClaim>): ClaimsResult {
            val arr = j.optJSONArray("results") ?: JSONArray()
            val results = List(arr.length()) { i ->
                val r = arr.getJSONObject(i)
                val coin = r.optJSONObject("coin")
                val real = r.optJSONObject("real")
                ClaimCheck(
                    read = sent[i],
                    verdict = r.getString("verdict"),
                    headline = r.getString("headline"),
                    coinName = coin?.str("name"),
                    symbol = coin?.str("symbol")?.uppercase(),
                    low = real?.dbl("low"),
                    high = real?.dbl("high"),
                    currency = real?.str("currency"),
                    from = real?.str("from"),
                    to = real?.str("to"),
                    changePct = real?.dbl("changePct"),
                )
            }
            return ClaimsResult(j.getString("verdict"), results)
        }
    }
}

private fun verdictTone(v: String) = when (v) {
    "fake_price", "inflated_gain" -> Tone.Danger
    "unknown_asset" -> Tone.Caution
    "consistent" -> Tone.Safe
    else -> Tone.Neutral
}

/** A transaction the API built: sign [message] with [signer]'s key and hand [tx] back. */
data class Prepared(val index: Int, val tx: String, val message: ByteArray, val signer: String, val seal: String? = null) {
    companion object {
        fun from(j: JSONObject) = Prepared(
            j.getInt("index"), j.getString("tx"), android.util.Base64.decode(j.getString("message"), android.util.Base64.DEFAULT), j.getString("signer"),
            j.optString("seal").ifEmpty { null },
        )
    }
}

data class Withdrawal(
    val index: Int,
    /** pending, waiting, ready, sent, cancelled or rejected. */
    val status: String,
    val lamports: Long?,
    val to: String?,
    val readyAt: Long?,
    /** transfer (one Rede made), settings (a change to the vault itself) or other. */
    val kind: String = "transfer",
    /** For a settings change or other: what it would do, such as "shorten the wait to no wait". */
    val change: String? = null,
) {
    val isTransfer get() = kind == "transfer"
}

/** [solPrice] is CoinGecko's SOL price in [currency], for showing what a withdrawal is worth. */
data class Guarded(val multisig: String, val waiting: List<Withdrawal>, val solPrice: Double? = null, val currency: String = "usd")

data class VaultState(
    val multisig: String,
    val vault: String,
    val lamports: Long,
    val timeLock: Int,
    val owner: String?,
    val trusted: String?,
    val withdrawals: List<Withdrawal>,
    /** What the savings are worth in your currency, from CoinGecko. */
    val value: Double?,
    val currency: String?,
    /** The API's clock when it answered, to count down without trusting the phone's clock. */
    val serverNow: Long,
) {
    val sol: Double get() = lamports / 1e9

    companion object {
        fun from(j: JSONObject): VaultState {
            val members = j.optJSONArray("members") ?: JSONArray()
            fun member(role: String) = (0 until members.length()).map { members.getJSONObject(it) }.firstOrNull { it.optString("role") == role }?.optString("key")
            val ws = j.optJSONArray("withdrawals") ?: JSONArray()
            val value = j.optJSONObject("value")
            return VaultState(
                multisig = j.getString("multisig"),
                vault = j.getString("vault"),
                lamports = j.getLong("lamports"),
                timeLock = j.getInt("timeLock"),
                owner = member("owner"),
                trusted = member("trusted"),
                withdrawals = List(ws.length()) { i -> withdrawal(ws.getJSONObject(i)) },
                value = value?.dbl("amount"),
                currency = value?.str("currency"),
                serverNow = j.optLong("now"),
            )
        }

        fun withdrawal(w: JSONObject) = Withdrawal(
            w.getInt("index"), w.getString("status"),
            if (w.isNull("lamports")) null else w.getLong("lamports"),
            w.str("to"),
            if (w.isNull("readyAt")) null else w.getLong("readyAt"),
            w.optString("kind", "transfer"),
            w.str("change"),
        )
    }
}

data class SafetyAlert(
    val id: String,
    val date: String,
    val who: String,
    val title: String,
    val what: String,
    val steps: List<String>,
    val expect: List<String>,
    val packages: List<String>,
    val sources: List<Pair<String, String>>,
    /** One of the affected apps is installed on this phone. */
    val onPhone: Boolean = false,
    /** The one-line title for Home; falls back to the full title. */
    val short: String = title,
    /** It hit something on Solana, so it notifies on any Seeker, app or no app. */
    val solana: Boolean = false,
    /** Picked up from CoinGecko's news feed as it broke, not written by hand. */
    val fromNews: Boolean = false,
    /** The largest loss its headlines name, in dollars, if any. */
    val lossUsd: Double? = null,
)

data class AlertsFeed(val alerts: List<SafetyAlert>, val basics: List<String>) {
    companion object {
        fun from(j: JSONObject): AlertsFeed {
            val arr = j.optJSONArray("alerts") ?: JSONArray()
            return AlertsFeed(
                List(arr.length()) { i ->
                    val a = arr.getJSONObject(i)
                    val src = a.optJSONArray("sources") ?: JSONArray()
                    SafetyAlert(
                        a.getString("id"), a.getString("date"), a.getString("who"), a.getString("title"), a.getString("what"),
                        a.optJSONArray("steps").strings(), a.optJSONArray("expect").strings(), a.optJSONArray("packages").strings(),
                        List(src.length()) { k -> src.getJSONObject(k).let { it.getString("name") to it.getString("url") } },
                        short = a.optString("short").ifBlank { a.getString("title") },
                        solana = a.optBoolean("solana", false),
                        fromNews = a.optBoolean("fromNews", false),
                        lossUsd = a.optDouble("lossUsd").takeIf { !it.isNaN() },
                    )
                },
                j.optJSONArray("basics").strings(),
            )
        }
    }
}

/** CoinGecko's live price beside the price a chat offers a coin at ("OTC", "presale"). */
data class OfferCheck(val verdict: String, val symbol: String?, val headline: String, val belowPct: Int?) {
    /** Far under or far over the market, or a coin no market lists: bait. */
    val risky get() = verdict == "below_market" || verdict == "above_market" || verdict == "unlisted"

    /** Off the price, or a ticker several coins share: worth a second look, not an alarm. */
    val tone get() = when {
        risky -> Tone.Danger
        verdict == "off_market" || verdict == "unverified" -> Tone.Caution
        else -> Tone.Safe
    }

    companion object {
        fun from(j: JSONObject) = OfferCheck(
            verdict = j.getString("verdict"),
            symbol = j.optJSONObject("coin")?.optString("symbol")?.takeIf { it.isNotEmpty() },
            headline = j.getString("headline"),
            belowPct = if (j.has("belowPct")) j.getInt("belowPct") else null,
        )
    }
}
