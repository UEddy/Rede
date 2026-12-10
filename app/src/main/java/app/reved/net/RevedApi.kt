package app.reved.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

    suspend fun walletValue(owner: String, currency: String): WalletValue =
        WalletValue.from(get("/v1/wallet/value?owner=${enc(owner)}&currency=${enc(currency)}"))

    suspend fun platform(url: String): PlatformResult = PlatformResult.from(get("/v1/platform?url=${enc(url)}"))

    suspend fun token(query: String): TokenResult = TokenResult.from(get("/v1/token?q=${enc(query)}"))

    suspend fun nonce(): String = get("/v1/auth/nonce").getString("nonce")

    suspend fun signIn(address: String, signedMessage: String, signature: String): Session {
        val body = JSONObject().put("address", address).put("signedMessage", signedMessage).put("signature", signature)
        val json = post("/v1/auth/siws", body)
        return Session(json.getString("address"), json.getString("token"), json.getString("expiresAt"))
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun get(path: String) = request("GET", path, null)

    private suspend fun post(path: String, body: JSONObject) = request("POST", path, body)

    private suspend fun request(method: String, path: String, body: JSONObject?): JSONObject = withContext(Dispatchers.IO) {
        val conn = (URL(baseUrl().trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("accept", "application/json")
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

data class Signal(val id: String, val severity: String, val text: String) {
    val tone: Tone
        get() = when (severity) {
            "danger" -> Tone.Danger
            "warning" -> Tone.Caution
            else -> Tone.Safe
        }
}

data class TokenResult(
    val verdict: String,
    val headline: String,
    val name: String?,
    val symbol: String?,
    val address: String?,
    val image: String?,
    val listed: Boolean,
    val liquidityUsd: Double?,
    val holders: Long?,
    val gtScore: Double?,
    val realAddress: String?,
    val realName: String?,
    val signals: List<Signal>,
) {
    val tone: Tone
        get() = when (verdict) {
            "listed" -> Tone.Safe
            "caution" -> Tone.Caution
            "impostor", "high_risk" -> Tone.Danger
            else -> Tone.Neutral
        }

    companion object {
        fun from(j: JSONObject): TokenResult {
            val t = j.optJSONObject("token")
            val real = j.optJSONObject("real")
            val sig = j.optJSONArray("signals")
            return TokenResult(
                verdict = j.getString("verdict"),
                headline = j.getString("headline"),
                name = t?.str("name"),
                symbol = t?.str("symbol"),
                address = t?.str("address"),
                image = t?.str("image"),
                listed = t?.str("coingeckoId") != null,
                liquidityUsd = t?.dbl("liquidityUsd"),
                holders = t?.takeIf { !it.isNull("holders") && it.has("holders") }?.optLong("holders"),
                gtScore = t?.dbl("gtScore"),
                realAddress = real?.str("address"),
                realName = real?.str("name"),
                signals = if (sig == null) emptyList() else List(sig.length()) {
                    val s = sig.getJSONObject(it)
                    Signal(s.getString("id"), s.getString("severity"), s.getString("text"))
                },
            )
        }
    }
}
