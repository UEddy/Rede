package app.reved

import android.app.Application
import android.content.Context
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import app.reved.net.PlatformResult
import app.reved.net.RevedApi
import app.reved.net.TokenResult
import app.reved.net.WalletValue
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

/** A value that is loading, loaded or failed. */
sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

data class AppState(
    val address: String? = null,
    val signedIn: Boolean = false,
    /** Browsing the checks without a wallet. */
    val guest: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val currency: String = "usd",
    val wallet: Load<WalletValue> = Load.Idle,
    val platform: Load<PlatformResult> = Load.Idle,
    val token: Load<TokenResult> = Load.Idle,
    val apiBase: String = BuildConfig.API_BASE,
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()
    private val prefs = application.getSharedPreferences("reved", Context.MODE_PRIVATE)

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Reved", "https://${BuildConfig.SIWS_DOMAIN}", "favicon.png"),
            // Sign-in moves no funds, so it uses mainnet: some wallets (Phantom among them) stall on a
            // devnet request unless their testnet mode is on. The vault will ask for devnet separately.
            chain = "solana:mainnet",
            // Long enough to unlock the wallet with a PIN or fingerprint before it answers.
            associationTimeoutMs = 90_000,
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val _state = MutableStateFlow(
        AppState(
            currency = prefs.getString("currency", null) ?: localCurrency(),
            apiBase = prefs.getString("apiBase", null) ?: BuildConfig.API_BASE,
            signedIn = prefs.getString("session", null) != null,
        ),
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val api = RevedApi { _state.value.apiBase }
    private var walletJob: Job? = null

    init {
        seekerConnect.authorization
            .onEach { auth ->
                val address = auth?.accounts?.firstOrNull()?.address
                val changed = address != _state.value.address
                _state.update { it.copy(address = address, signedIn = it.signedIn && address != null) }
                if (address != null && changed) refreshWallet()
                if (address == null) _state.update { it.copy(wallet = Load.Idle) }
            }
            .launchIn(viewModelScope)
        viewModelScope.launch { runCatching { seekerConnect.restore() } }
    }

    /**
     * Connect and Sign-In With Solana in one wallet prompt. The signed message proves to the
     * Reved API that this phone controls the wallet; nothing is spent and no funds move.
     */
    fun signIn(host: ComponentActivity) = host.lifecycleScope.launch {
        _state.update { it.copy(busy = true, message = null) }
        var firstError: String? = null
        try {
            // The server issues the nonce, so a signed message can't be replayed later or made elsewhere.
            val nonce = try {
                api.nonce()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Reved's server isn't reachable. Check your connection and try again.") }
                return@launch
            }
            val now = Instant.now()
            val payload = SeekerSignInPayload(
                domain = BuildConfig.SIWS_DOMAIN,
                statement = STATEMENT,
                uri = "https://${BuildConfig.SIWS_DOMAIN}",
                version = "1",
                chainId = "mainnet",
                nonce = nonce,
                issuedAt = now.toString(),
                expirationTime = now.plus(10, ChronoUnit.MINUTES).toString(),
            )
            val result = try {
                val r = seekerConnect.signIn(host, payload)
                Signed(r.address, r.signedMessage, r.signature)
            } catch (e: SeekerConnectException) {
                if (e.code in USER_STOPPED) throw e
                firstError = "[${e.code}] ${e.message ?: ""}"
                // Some wallets connect but don't support one-step sign-in. Connect, then sign the
                // same standard Sign-In With Solana text as a plain message.
                signInByMessage(host, payload)
            }
            val b64 = { b: ByteArray -> Base64.encodeToString(b, Base64.NO_WRAP) }
            val session = runCatching { api.signIn(result.address, b64(result.signedMessage), b64(result.signature)) }
            session.onSuccess { s ->
                prefs.edit().putString("session", s.token).apply()
                _state.update { it.copy(signedIn = true, guest = false) }
                refreshWallet()
            }
            // Fail closed: no verified sign-in, no session.
            session.onFailure { e -> _state.update { it.copy(message = e.message ?: "Sign-in couldn't be verified.") } }
        } catch (e: SeekerConnectException) {
            val extra = if (BuildConfig.DEBUG && firstError != null) "\nFirst attempt: $firstError" else ""
            _state.update { it.copy(message = describe(e)?.plus(extra)) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(message = if (BuildConfig.DEBUG) "Sign-in failed: $e" else "Sign-in failed. Try again.") }
        } finally {
            _state.update { it.copy(busy = false) }
        }
    }

    private data class Signed(val address: String, val signedMessage: ByteArray, val signature: ByteArray)

    private suspend fun signInByMessage(host: ComponentActivity, p: SeekerSignInPayload): Signed {
        val auth = seekerConnect.connect(host)
        val address = checkNotNull(auth.accounts.firstOrNull()?.address) { "No account" }
        val text = buildString {
            append("${p.domain} wants you to sign in with your Solana account:\n$address\n\n${p.statement}\n\n")
            append("URI: ${p.uri}\nVersion: ${p.version}\nChain ID: ${p.chainId}\nNonce: ${p.nonce}\n")
            append("Issued At: ${p.issuedAt}\nExpiration Time: ${p.expirationTime}")
        }
        val bytes = text.encodeToByteArray()
        val signature = seekerConnect.signMessages(host, listOf(address), listOf(bytes)).single()
        return Signed(address, bytes, signature)
    }

    fun browseAsGuest() = _state.update { it.copy(guest = true, message = null) }

    fun leaveGuest() = _state.update { it.copy(guest = false) }

    fun disconnect() = viewModelScope.launch {
        runCatching { seekerConnect.disconnect() }
        prefs.edit().remove("session").apply()
        _state.update { it.copy(signedIn = false, wallet = Load.Idle) }
    }

    fun refreshWallet() {
        val address = _state.value.address ?: return
        walletJob?.cancel()
        walletJob = viewModelScope.launch {
            _state.update { it.copy(wallet = Load.Loading) }
            val r = runCatching { api.walletValue(address, _state.value.currency) }
            _state.update { s -> s.copy(wallet = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Couldn't price your wallet.") })) }
        }
    }

    fun checkPlatform(url: String) = viewModelScope.launch {
        if (url.isBlank()) return@launch
        _state.update { it.copy(platform = Load.Loading) }
        val r = runCatching { api.platform(url.trim()) }
        _state.update { s -> s.copy(platform = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Check failed.") })) }
    }

    fun checkToken(query: String) = viewModelScope.launch {
        if (query.isBlank()) return@launch
        _state.update { it.copy(token = Load.Loading) }
        val r = runCatching { api.token(query.trim()) }
        _state.update { s -> s.copy(token = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Check failed.") })) }
    }

    fun clearChecks() = _state.update { it.copy(platform = Load.Idle, token = Load.Idle) }

    fun setApiBase(url: String) {
        prefs.edit().putString("apiBase", url.trim()).apply()
        _state.update { it.copy(apiBase = url.trim()) }
        refreshWallet()
    }

    fun setCurrency(code: String) {
        prefs.edit().putString("currency", code.lowercase(Locale.ROOT)).apply()
        _state.update { it.copy(currency = code.lowercase(Locale.ROOT)) }
        refreshWallet()
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    private fun describe(e: SeekerConnectException): String? {
        val text = when (e.code) {
            SeekerConnectException.Code.NO_WALLET_FOUND -> "No Solana wallet found on this phone."
            SeekerConnectException.Code.AUTHORIZATION_DECLINED, SeekerConnectException.Code.REQUEST_DECLINED -> "You declined in your wallet."
            SeekerConnectException.Code.CANCELLED -> return null
            // Some wallets (Phantom among them) don't answer when they were already open in the background.
            SeekerConnectException.Code.ASSOCIATION_FAILED ->
                "Your wallet opened but didn't connect. Close it from your recent apps, then tap Sign in again."
            else -> "Your wallet didn't respond. Try again."
        }
        // Debug builds show the exact failure, so wallet problems can be diagnosed on a real phone.
        return if (BuildConfig.DEBUG) "$text\n[${e.code}] ${e.message ?: ""} ${e.cause?.javaClass?.simpleName ?: ""}: ${e.cause?.message ?: ""}\nWallets: ${mwaWallets()}" else text
    }

    /** Debug aid: which installed apps answer the Mobile Wallet Adapter link, and which one Android picks. */
    private fun mwaWallets(): String {
        val pm = getApplication<Application>().packageManager
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("solana-wallet:/v1/associate/local"))
            .addCategory(android.content.Intent.CATEGORY_BROWSABLE)
        val all = pm.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.distinct()
        val pick = pm.resolveActivity(intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        return "${all.joinToString().ifEmpty { "none" }} (opens: $pick)"
    }

    companion object {
        private const val STATEMENT = "Sign in to Reved. This doesn't cost anything and can't move your funds."
        private val USER_STOPPED = setOf(
            SeekerConnectException.Code.CANCELLED,
            SeekerConnectException.Code.AUTHORIZATION_DECLINED,
            SeekerConnectException.Code.REQUEST_DECLINED,
            SeekerConnectException.Code.NO_WALLET_FOUND,
            // The wallet never connected, so asking it again a different way would only fail the same way.
            SeekerConnectException.Code.ASSOCIATION_FAILED,
        )
        private val SUPPORTED = setOf(
            "usd", "eur", "gbp", "ngn", "inr", "brl", "idr", "php", "vnd", "try", "jpy", "krw", "cad", "aud", "mxn",
            "zar", "kes", "aed", "sgd", "thb", "myr", "pkr", "uah", "pln", "chf", "hkd", "twd", "ars", "clp", "cny",
        )

        fun localCurrency(): String = runCatching { Currency.getInstance(Locale.getDefault()).currencyCode.lowercase(Locale.ROOT) }
            .getOrNull()?.takeIf { it in SUPPORTED } ?: "usd"

    }
}
