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

class ApiException(val status: Int, message: String) : IOException(message)

/**
 * Client for the Reved API. The API holds the CoinGecko key; the app never sees it.
 * Plain HttpURLConnection + org.json keeps the APK small and dependency-free.
 */
class RevedApi(private val baseUrl: () -> String) {

    /** Needs the session from Sign-In With Solana: the API only values the wallet that signed in. */
    suspend fun walletValue(owner: String, currency: String, session: String?): WalletValue =
        WalletValue.from(request("GET", "/v1/wallet/value?owner=${enc(owner)}&currency=${enc(currency)}", null, session))

    suspend fun platform(url: String): PlatformResult = PlatformResult.from(get("/v1/platform?url=${enc(url)}"))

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
            })
        }
        return ClaimsResult.from(post("/v1/claims", JSONObject().put("claims", arr)), claims)
    }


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
        val conn = (URL(baseUrl().trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("accept", "application/json")
            if (session != null) setRequestProperty("authorization", "Bearer $session")
            if (body != null) {
                doOutput = true
                setRequestProperty("content-type", "application/json")
            }
        }
        try {
            if (body != null) conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299) {
                throw ApiException(code, json?.optString("error")?.takeIf { it.isNotBlank() } ?: "Reved couldn't reach its data ($code).")
            }
            json ?: throw ApiException(code, "Unexpected answer from the Reved API.")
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
) {
    companion object {
        fun from(j: JSONObject) = WalletValue(
            total = j.getDouble("total"),
            totalUsd = j.getDouble("totalUsd"),
            currency = j.getString("currency"),
            sol = j.getDouble("sol"),
            tokens = j.optJSONArray("holdings")?.length() ?: 0,
            unpriced = j.optInt("unpriced"),
        )
    }
}

enum class Tone { Safe, Caution, Danger, Neutral }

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
) {
    val tone: Tone
        get() = when (verdict) {
            "known_exchange" -> Tone.Safe
            "impersonation" -> Tone.Danger
            "not_tracked" -> Tone.Caution
            else -> Tone.Neutral
        }

    companion object {
        fun from(j: JSONObject): PlatformResult {
            val ex = j.optJSONObject("exchange")
            val im = j.optJSONObject("imitates")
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
