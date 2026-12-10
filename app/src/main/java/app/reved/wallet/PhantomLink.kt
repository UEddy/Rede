package app.reved.wallet

import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import org.json.JSONObject

/**
 * Phantom's own deeplink protocol (phantom.app/ul/v1), used when Mobile Wallet Adapter can't reach
 * Phantom on a phone. Each request opens Phantom; Phantom answers by opening a reved:// link whose
 * data is encrypted to a key only this install holds.
 *
 * Keys and the session live in private SharedPreferences, so a reply still works if Android stopped
 * Reved while Phantom was in front.
 */
class PhantomLink(private val prefs: SharedPreferences) {

    sealed interface Reply {
        data class Connected(val address: String) : Reply
        data class Signed(val signature: ByteArray) : Reply
        data class Failed(val message: String, val declined: Boolean = false) : Reply
    }

    /** Asks Phantom to connect; it answers at [REDIRECT_CONNECT]. */
    fun connectUri(appUrl: String, cluster: String = "mainnet-beta"): Uri {
        val keys = NaclBox.keyPair()
        prefs.edit()
            .putString(K_SECRET, Base58.encode(keys.secretKey))
            .remove(K_SHARED).remove(K_SESSION).remove(K_ADDRESS)
            .apply()
        return Uri.parse("$BASE/connect").buildUpon()
            .appendQueryParameter("app_url", appUrl)
            .appendQueryParameter("dapp_encryption_public_key", Base58.encode(keys.publicKey))
            .appendQueryParameter("redirect_link", REDIRECT_CONNECT)
            .appendQueryParameter("cluster", cluster)
            .build()
    }

    /** Asks Phantom to sign [message] as readable text; it answers at [REDIRECT_SIGN]. */
    fun signMessageUri(message: ByteArray): Uri {
        val shared = Base58.decode(checkNotNull(prefs.getString(K_SHARED, null)) { "Not connected to Phantom" })
        val session = checkNotNull(prefs.getString(K_SESSION, null)) { "Not connected to Phantom" }
        val payload = JSONObject()
            .put("message", Base58.encode(message))
            .put("session", session)
            .put("display", "utf8")
            .toString().encodeToByteArray()
        val nonce = NaclBox.nonce()
        return Uri.parse("$BASE/signMessage").buildUpon()
            .appendQueryParameter("dapp_encryption_public_key", Base58.encode(publicKey()))
            .appendQueryParameter("nonce", Base58.encode(nonce))
            .appendQueryParameter("redirect_link", REDIRECT_SIGN)
            .appendQueryParameter("payload", Base58.encode(NaclBox.seal(payload, nonce, shared)))
            .build()
    }

    /** Reads a reved://phantom/… reply. Returns null for links that aren't Phantom replies. */
    fun handle(uri: Uri): Reply? {
        if (uri.scheme != SCHEME || uri.host != HOST) return null
        uri.getQueryParameter("errorCode")?.let { code ->
            // 4001 is Phantom's "user rejected the request".
            return Reply.Failed(uri.getQueryParameter("errorMessage") ?: "Phantom error $code", declined = code == "4001")
        }
        return runCatching {
            when (uri.path) {
                "/connect" -> {
                    val phantomKey = Base58.decode(uri.getQueryParameter("phantom_encryption_public_key")!!)
                    val secret = Base58.decode(prefs.getString(K_SECRET, null)!!)
                    val shared = NaclBox.sharedKey(phantomKey, secret)
                    val json = decrypt(uri, shared)
                    val address = json.getString("public_key")
                    prefs.edit()
                        .putString(K_SHARED, Base58.encode(shared))
                        .putString(K_SESSION, json.getString("session"))
                        .putString(K_ADDRESS, address)
                        .apply()
                    Reply.Connected(address)
                }
                "/sign" -> {
                    val shared = Base58.decode(prefs.getString(K_SHARED, null)!!)
                    Reply.Signed(Base58.decode(decrypt(uri, shared).getString("signature")))
                }
                else -> Reply.Failed("Unexpected reply from Phantom.")
            }
        }.getOrElse { Reply.Failed("Phantom's reply couldn't be read. Try again.") }
    }

    val address: String? get() = prefs.getString(K_ADDRESS, null)

    fun forget() = prefs.edit().remove(K_SECRET).remove(K_SHARED).remove(K_SESSION).remove(K_ADDRESS).apply()

    private fun publicKey() = NaclBox.keyPair(Base58.decode(prefs.getString(K_SECRET, null)!!)).publicKey

    private fun decrypt(uri: Uri, shared: ByteArray): JSONObject {
        val nonce = Base58.decode(uri.getQueryParameter("nonce")!!)
        val data = Base58.decode(uri.getQueryParameter("data")!!)
        val plain = checkNotNull(NaclBox.open(data, nonce, shared)) { "Reply failed authentication" }
        return JSONObject(plain.decodeToString())
    }

    companion object {
        const val PACKAGE = "app.phantom"
        private const val BASE = "https://phantom.app/ul/v1"
        private const val SCHEME = "reved"
        private const val HOST = "phantom"
        const val REDIRECT_CONNECT = "$SCHEME://$HOST/connect"
        const val REDIRECT_SIGN = "$SCHEME://$HOST/sign"
        private const val K_SECRET = "phantom.secret"
        private const val K_SHARED = "phantom.shared"
        private const val K_SESSION = "phantom.session"
        private const val K_ADDRESS = "phantom.address"

        fun isInstalled(pm: PackageManager): Boolean =
            runCatching { pm.getPackageInfo(PACKAGE, 0); true }.getOrDefault(false)
    }
}
