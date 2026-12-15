package app.reved

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.activity.ComponentActivity
import java.io.IOException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import android.graphics.BitmapFactory
import app.reved.check.ProfitClaim
import app.reved.check.ProfitClaims
import app.reved.check.ScreenshotReader
import app.reved.net.ApiException
import app.reved.net.AlertsFeed
import app.reved.net.ClaimsResult
import app.reved.guard.WeekSummary
import app.reved.safety.SafetyAlerts
import app.reved.net.Prepared
import app.reved.net.VaultState
import app.reved.vault.DeviceKey
import app.reved.vault.GuardianWatch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.reved.ui.screens.CheckMode
import app.reved.net.PlatformResult
import app.reved.net.OfferCheck
import app.reved.net.TokenCheck
import app.reved.net.RevedApi
import app.reved.net.SeekerStatus
import app.reved.net.WalletValue
import app.reved.chat.ChatListener
import app.reved.chat.ChatMemory
import app.reved.chat.ChatScanner
import app.reved.chat.PressureRules
import app.reved.guard.GuardRules
import app.reved.guard.GuardService
import app.reved.guard.GuardSignals
import app.reved.guard.AutoScan
import app.reved.check.PictureWatcher
import app.reved.guard.GuardStore
import app.reved.guard.Packages
import app.reved.guard.ProtectionEvent
import app.reved.guard.ProtectionLog
import app.reved.wallet.PhantomLink
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import app.reved.wallet.Base58
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.SeekerConnectPresenter
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale
import org.json.JSONObject

/** A value that is loading, loaded or failed. */
sealed interface Load<out T> {
    data object Idle : Load<Nothing>
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

data class AppState(
    val address: String? = null,
    /** The slow-scam demo: how many of its messages have arrived, or null when it isn't running. */
    val slowDemo: Int? = null,
    val signedIn: Boolean = false,
    /** Browsing the checks without a wallet. */
    val guest: Boolean = false,
    val busy: Boolean = false,
    val message: String? = null,
    val currency: String = "usd",
    val wallet: Load<WalletValue> = Load.Idle,
    val seeker: Load<SeekerStatus> = Load.Idle,
    val platform: Load<PlatformResult> = Load.Idle,
    val token: Load<TokenCheck> = Load.Idle,
    /** A Seeker owner's report of the site or address on screen: what the server said. */
    val report: Load<String> = Load.Idle,
    /** A pasted message offering a coin ("OTC", "presale"), against CoinGecko's live price. */
    val offer: Load<OfferCheck> = Load.Idle,
    val screenshot: Load<ScreenshotCheck> = Load.Idle,
    val vault: VaultUi = VaultUi(),
    /** Breaches to know about, newest first, marked when they touch an app on this phone. */
    val alerts: Load<AlertsFeed> = Load.Idle,
    /** What Rede did in the last seven days. */
    val week: WeekSummary = WeekSummary(emptyMap()),
    val apiBase: String = BuildConfig.API_BASE,
    val guard: GuardStatus = GuardStatus(),
    /** Something to check, handed over from the warning ("Check what they sent me"). */
    val checkPrefill: CheckPrefill? = null,
)

/** F8: the Cool-off Vault as the Vault tab shows it. */
data class VaultUi(
    /** Your vault, once made. */
    val multisig: String? = null,
    val state: Load<VaultState> = Load.Idle,
    /** Someone else's vault, opened from their "please cancel" link: you're their trusted person. */
    val guarded: Load<VaultState> = Load.Idle,
    val busy: Boolean = false,
    val message: String? = null,
    /** This phone's vault key, which a friend adds to make you their trusted person. */
    val myKey: String? = null,
    /** The trusted person is the stand-in key on this phone, so the cancel can be tried alone. */
    val demoTrusted: Boolean = false,
    /** API clock minus phone clock, in seconds, so the countdown matches the chain. */
    val clockOffset: Long = 0,
    /** Who owns the vault: your wallet (signs through Seeker Connect), or a Rede key on this phone. */
    val owner: String? = null,
    val ownerIsWallet: Boolean = false,
    /** Your wallet wouldn't connect on devnet, so Rede offers its own key instead. */
    val walletNeedsDevnet: Boolean = false,
)

data class CheckPrefill(val text: String, val mode: CheckMode = CheckMode.Site)

/** F6: what Rede read from a screenshot and what CoinGecko's history says about it. */
data class ScreenshotCheck(val read: List<ProfitClaim>, val result: ClaimsResult?, val source: String)

/** What the guard setup and the Home card show. */
data class GuardStatus(
    val on: Boolean = false,
    val usageAccess: Boolean = false,
    val overlay: Boolean = false,
    val notifications: Boolean = false,
    val phone: Boolean = false,
    /** Notification access for chat pressure (F2). */
    val chats: Boolean = false,
    /** New screenshots and saved chat pictures are read automatically (photo access allowed). */
    val pictures: Boolean = false,
    /** The latest pushy message, as "App: quote", while it still counts. */
    val lastChat: String? = null,
    val wallets: List<String> = emptyList(),
    /** Package → name of installed remote-control apps (F3). */
    val remoteAccess: Map<String, String> = emptyMap(),
    val trustedName: String = "",
    val trustedPhone: String = "",
    val simulatedCallUntil: Long = 0,
    val coolOffUntil: Long = 0,
    /** The latest link or profit claim checked automatically from a chat, and how many so far. */
    val lastScan: String? = null,
    val scanCount: Int = 0,
    /** The latest automatic checks, newest first. */
    val scans: List<AutoScan> = emptyList(),
) {
    /** Messages are checked as they arrive only with the guard on and chat access allowed. */
    val autoChecks get() = on && chats

    val ready get() = usageAccess && overlay
}

const val SAMPLE_SCREENSHOT = "sample_profits.png"
private const val K_VAULT = "vault.multisig"
private const val K_VAULT_DEMO = "vault.demoTrusted"

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()
    private val prefs = application.getSharedPreferences("reved", Context.MODE_PRIVATE)
    private val protection = ProtectionLog(application)
    private val myKey by lazy { DeviceKey.mine(getApplication()) }
    private val standIn by lazy { DeviceKey.demoTrusted(getApplication()) }

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Rede", "https://${BuildConfig.SIWS_DOMAIN}", "favicon.png"),
            // Sign-in moves no funds, so it uses mainnet: some wallets (Phantom among them) stall on a
            // devnet request unless their testnet mode is on. The vault will ask for devnet separately.
            chain = "solana:mainnet",
            // Long enough to unlock the wallet with a PIN or fingerprint before it answers.
            associationTimeoutMs = 90_000,
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        // Keep the "connecting" sheet, but report failures in Rede's own words: the built-in
        // failure dialog says "We can't find your Seeker" even on phones that aren't Seekers.
        object : SeekerConnectPresenter by dialogs {
            override fun interactionFailed(e: SeekerConnectException) = Unit
        },
    )
    /**
     * The vault lives on devnet, so it talks to the wallet on its own connection: the sign-in one
     * stays on mainnet. Your wallet owns the vault and signs every withdrawal here.
     */
    private val vaultWallet = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("Rede", "https://${BuildConfig.SIWS_DOMAIN}", "favicon.png"),
            chain = "solana:devnet",
            associationTimeoutMs = 90_000,
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application, "reved.vault.wallet"),
        object : SeekerConnectPresenter by dialogs {
            override fun interactionFailed(e: SeekerConnectException) = Unit
        },
    )
    private val phantom = PhantomLink(prefs)
    private val guardStore = GuardStore(application)

    /** Rede itself is opening the wallet: the guard shouldn't pause its own request, even during a call. */
    /**
     * Runs one of Rede's own wallet requests (sign-in, a vault step) without the pause covering
     * the wallet that answers it. The guard stands down only while the request is open, plus a
     * few seconds to switch back: a fixed window would leave the wallet unguarded after it.
     */
    private suspend fun <T> asWallet(block: suspend () -> T): T {
        guardStore.selfRequestUntil = System.currentTimeMillis() + WALLET_REQUEST_MAX_MS
        try {
            return block()
        } finally {
            guardStore.selfRequestUntil = System.currentTimeMillis() + 5_000
        }
    }

    /** A message checked in the background shows up on the Check tab while the app is open. */
    private val scanListener = guardStore.listenScans {
        _state.update { it.copy(guard = it.guard.copy(lastScan = guardStore.lastScan, scanCount = guardStore.scanCount, scans = guardStore.scans)) }
    }

    override fun onCleared() {
        guardStore.unlisten(scanListener)
        super.onCleared()
    }

    // Older versions kept the session token in plain text here; it moves into GuardStore, sealed.
    private val migrated = prefs.getString("session", null)?.let {
        guardStore.session = it
        prefs.edit().remove("session").apply()
    }

    private val _state = MutableStateFlow(
        AppState(
            currency = prefs.getString("currency", null) ?: localCurrency(),
            apiBase = prefs.getString("apiBase", null) ?: BuildConfig.API_BASE,
            signedIn = guardStore.session != null,
            address = prefs.getString(K_SESSION_ADDRESS, null)?.takeIf { guardStore.session != null },
        ),
    )
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val api = RevedApi({ _state.value.apiBase }, { guardStore.session })
    private var walletJob: Job? = null

    init {
        // The session belongs to the address that signed in, so that address wins while it lasts.
        // Seeker Connect's authorization starts out empty after the app restarts; that isn't a
        // sign-out. Only disconnect() or an expired session signs you out.
        seekerConnect.authorization
            .onEach { auth ->
                val address = (if (_state.value.signedIn) prefs.getString(K_SESSION_ADDRESS, null) else null)
                    ?: auth?.accounts?.firstOrNull()?.address
                    ?: phantom.address
                    ?: _state.value.address
                val changed = address != _state.value.address
                _state.update { it.copy(address = address) }
                if (address != null && changed) refreshWallet()
                if (address == null) _state.update { it.copy(wallet = Load.Idle) }
            }
            .launchIn(viewModelScope)
        if (_state.value.signedIn && _state.value.address != null) refreshWallet()
        viewModelScope.launch { runCatching { seekerConnect.restore() } }
        loadVault()
        loadAlerts()
        // The guard and its warning screen run outside this screen, so they read these from GuardStore.
        state.map { Triple(if (it.signedIn) it.address else null, it.currency, it.apiBase) }
            .distinctUntilChanged()
            .onEach { (address, currency, base) ->
                guardStore.address = address
                guardStore.currency = currency
                guardStore.apiBase = base
            }
            .launchIn(viewModelScope)
        refreshGuard()
    }

    /** Re-reads permissions and settings; called whenever Rede comes back to the front. */
    fun refreshGuard() {
        val app = getApplication<Application>()
        val status = GuardStatus(
            on = guardStore.enabled,
            usageAccess = GuardSignals.hasUsageAccess(app),
            overlay = GuardSignals.hasOverlay(app),
            notifications = GuardSignals.hasNotifications(app),
            phone = GuardSignals.hasPhonePermission(app),
            chats = ChatListener.enabled(app),
            pictures = PictureWatcher.allowed(app),
            lastChat = guardStore.chatReason()?.takeIf { System.currentTimeMillis() - guardStore.chatAt < GuardRules.CHAT_WINDOW_MS }
                ?.let { "${it.app}: “${it.quote}”" },
            wallets = Packages.wallets(app.packageManager, app.packageName).values.sorted(),
            remoteAccess = Packages.remoteAccess(app.packageManager),
            trustedName = guardStore.trustedName,
            trustedPhone = guardStore.trustedPhone,
            simulatedCallUntil = guardStore.simulatedCallUntil,
            coolOffUntil = guardStore.coolOffUntil,
            lastScan = guardStore.lastScan,
            scanCount = guardStore.scanCount,
            scans = guardStore.scans,
        )
        _state.update { it.copy(guard = status, week = protection.week()) }
        // Keep the service in step with the switch (it may have been stopped by the system).
        if (status.on && status.ready) GuardService.start(app)
    }

    fun setGuard(on: Boolean) {
        val app = getApplication<Application>()
        // "Turn the guard off" is the first thing a caller would ask for, so a lock you chose
        // holds until it runs out.
        val lockedFor = guardStore.coolOffUntil - System.currentTimeMillis()
        if (!on && lockedFor > 0) {
            _state.update { it.copy(message = "You locked your wallets for ${lockedFor / 60_000 + 1} more minutes. The guard stays on until then.") }
            refreshGuard()
            return
        }
        if (on) GuardService.start(app) else GuardService.stop(app)
        refreshGuard()
    }

    fun setTrusted(name: String, phone: String) {
        guardStore.trustedName = name
        guardStore.trustedPhone = phone
        refreshGuard()
    }

    /** Try-it panel: acts as if a call is on for two minutes. Labelled as a demo on the warning. */
    fun simulateCall() {
        // Without the guard running nothing watches the wallet, so the call would show nothing.
        if (!_state.value.guard.on) setGuard(true)
        guardStore.clearPasses()
        guardStore.simulatedCallUntil = System.currentTimeMillis() + GuardRules.SIMULATED_CALL_MS
        refreshGuard()
    }

    /** Try-it panel: runs the real chat rules on a sample scam message. Labelled "Demo chat". */
    /** Runs the sample message through the same path a real chat takes, link check included. */
    fun trySampleChat() = viewModelScope.launch {
        val m = PressureRules.check(SAMPLE_CHAT) ?: return@launch
        guardStore.clearPasses()
        guardStore.recordChat("Demo chat", m.quote, System.currentTimeMillis(), m.target, m.kinds.first().label)
        refreshGuard()
        ChatScanner.scan(getApplication(), "Demo chat", SAMPLE_CHAT, force = true)
        refreshGuard()
    }

    /**
     * Try-it panel: a slow scam, three messages a few seconds apart. None is a scam alone, so
     * only the conversation memory can catch it, on the third.
     */
    fun trySlowChat() = viewModelScope.launch {
        val app = getApplication<Application>()
        val memory = ChatMemory(app)
        memory.forget("Demo chat", "Lina")
        guardStore.clearPasses()
        _state.update { it.copy(slowDemo = 0) }
        SLOW_CHAT.forEachIndexed { i, text ->
            delay(if (i == 0) 300 else 2_500)
            _state.update { it.copy(slowDemo = i + 1) }
            withContext(Dispatchers.Default) { ChatListener.judge(app, guardStore, "Demo chat", "Lina", text, System.currentTimeMillis()) }
            refreshGuard()
        }
    }

    fun clearChat() {
        guardStore.clearChat()
        refreshGuard()
    }

    /** "Check what they sent me": opens Check with the link from the pushy message, and runs it. */
    fun checkFromChat() {
        val target = guardStore.chatTarget?.takeIf { System.currentTimeMillis() - guardStore.chatAt < GuardRules.CHAT_WINDOW_MS && ChatScanner.checkable(it) } ?: return
        _state.update { it.copy(checkPrefill = CheckPrefill(target)) }
        checkPlatform(target)
    }

    fun previewWarning(context: Context) = GuardService.showWarning(context, "your wallet", preview = true)

    /**
     * Connect and Sign-In With Solana in one wallet prompt. The signed message proves to the
     * Rede API that this phone controls the wallet; nothing is spent and no funds move.
     */
    fun signIn(host: ComponentActivity) = host.lifecycleScope.launch {
        _state.update { it.copy(busy = true, message = null) }
        var firstError: String? = null
        try {
            // The server issues the nonce, so a signed message can't be replayed later or made elsewhere.
            val nonce = try {
                api.nonce()
            } catch (e: Exception) {
                _state.update { it.copy(message = "Rede's server isn't reachable. Check your connection and try again.") }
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
            // On this phone Phantom needed its own link earlier today: go straight there. The
            // choice lasts a day and ends at sign-out, so one hiccup doesn't skip Seeker Connect
            // (and the Seeker's own wallet) for good.
            val routeAge = System.currentTimeMillis() - prefs.getLong(K_ROUTE_AT, 0)
            if (routeAge !in 0 until ROUTE_MS) prefs.edit().remove(K_ROUTE).remove(K_ROUTE_AT).apply()
            if (prefs.getString(K_ROUTE, null) == ROUTE_PHANTOM && phantomInstalled()) {
                startPhantomSignIn(host, payload)
                return@launch
            }
            val result = try {
                val r = asWallet { seekerConnect.signIn(host, payload) }
                Signed(r.address, r.signedMessage, r.signature)
            } catch (e: SeekerConnectException) {
                // Mobile Wallet Adapter couldn't reach the wallet. Phantom has its own link that
                // doesn't need that connection, so use it and remember the choice for next time.
                if (e.code == SeekerConnectException.Code.ASSOCIATION_FAILED && phantomInstalled()) {
                    prefs.edit().putString(K_ROUTE, ROUTE_PHANTOM).putLong(K_ROUTE_AT, System.currentTimeMillis()).apply()
                    startPhantomSignIn(host, payload)
                    return@launch
                }
                if (e.code in USER_STOPPED) throw e
                firstError = "[${e.code}] ${e.message ?: ""}"
                // Some wallets connect but don't support one-step sign-in. Connect, then sign the
                // same standard Sign-In With Solana text as a plain message.
                signInByMessage(host, payload)
            }
            verify(host, result)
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

    /** Sends the signed message to the API. Fail closed: no verified sign-in, no session. */
    private suspend fun verify(host: ComponentActivity, result: Signed) {
        val b64 = { b: ByteArray -> Base64.encodeToString(b, Base64.NO_WRAP) }
        // The wallet hands the signature back while it is still on screen. Many phones keep apps
        // behind another one off the network, so wait until Rede is in front, and try again if
        // the network wasn't ready yet.
        withTimeoutOrNull(60_000) { host.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) } }
        var session = runCatching { api.signIn(result.address, b64(result.signedMessage), b64(result.signature)) }
        for (wait in listOf(1_500L, 3_000L)) {
            val e = session.exceptionOrNull()
            if (e !is IOException || e is ApiException) break
            delay(wait)
            session = runCatching { api.signIn(result.address, b64(result.signedMessage), b64(result.signature)) }
        }
        session.onSuccess { s ->
            prefs.edit().putString(K_SESSION_ADDRESS, result.address).apply()
            guardStore.session = s.token
            _state.update { it.copy(address = result.address, signedIn = true, guest = false) }
            refreshWallet()
            // A vault another wallet owns isn't this wallet's to run.
            val v = _state.value.vault
            if (v.ownerIsWallet && v.owner != null && v.owner != result.address) forgetWalletVault()
            // A new phone: the wallet that just signed in may already own a vault.
            if (_state.value.vault.multisig == null) viewModelScope.launch { findOwnedVault(); refreshVault() }
        }
        session.onFailure { e ->
            val text = if (e is IOException && e !is ApiException) "Rede couldn't reach its server. Check that Rede is allowed to use mobile data and Wi-Fi, then try again."
            else e.message ?: "Sign-in couldn't be verified."
            _state.update { it.copy(message = text) }
        }
    }

    private data class Signed(val address: String, val signedMessage: ByteArray, val signature: ByteArray)

    private suspend fun signInByMessage(host: ComponentActivity, p: SeekerSignInPayload): Signed {
        val auth = asWallet { seekerConnect.connect(host) }
        val address = checkNotNull(auth.accounts.firstOrNull()?.address) { "No account" }
        val bytes = siwsText(address, p).encodeToByteArray()
        val signature = asWallet { seekerConnect.signMessages(host, listOf(address), listOf(bytes)).single() }
        return Signed(address, bytes, signature)
    }

    // Phantom's own link: connect, then sign the Sign-In With Solana text. Each step leaves Rede
    // and comes back through MainActivity.onNewIntent, so the pending sign-in is kept in prefs.

    private fun phantomInstalled() = PhantomLink.isInstalled(getApplication<Application>().packageManager)

    private fun startPhantomSignIn(host: ComponentActivity, p: SeekerSignInPayload) {
        prefs.edit()
            .putString(K_PENDING, JSONObject().put("nonce", p.nonce).put("issuedAt", p.issuedAt).put("expirationTime", p.expirationTime).toString())
            .apply()
        _state.update { it.copy(message = null) }
        openPhantom(host, phantom.connectUri("https://${BuildConfig.SIWS_DOMAIN}"))
    }

    private fun openPhantom(host: ComponentActivity, uri: Uri) {
        val intent = Intent(Intent.ACTION_VIEW, uri).setPackage(PhantomLink.PACKAGE)
        try {
            host.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            // Older Phantom builds may not claim the link directly; the browser hands it over.
            host.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }
    }

    /** Called by MainActivity for reved://phantom/… links. */
    fun onWalletLink(host: ComponentActivity, uri: Uri) {
        val reply = phantom.handle(uri) ?: return
        val pending = prefs.getString(K_PENDING, null)?.let(::JSONObject)
        when (reply) {
            is PhantomLink.Reply.Failed -> {
                prefs.edit().remove(K_PENDING).apply()
                _state.update { it.copy(busy = false, message = if (reply.declined) "You declined in Phantom." else reply.message) }
            }
            is PhantomLink.Reply.Connected -> {
                if (pending == null) return
                val text = siwsText(reply.address, signInPayload(pending))
                prefs.edit().putString(K_PENDING, pending.put("address", reply.address).put("text", text).toString()).apply()
                openPhantom(host, phantom.signMessageUri(text.encodeToByteArray()))
            }
            is PhantomLink.Reply.Signed -> {
                if (pending == null || !pending.has("text")) return
                prefs.edit().remove(K_PENDING).apply()
                host.lifecycleScope.launch {
                    _state.update { it.copy(busy = true, message = null) }
                    try {
                        verify(host, Signed(pending.getString("address"), pending.getString("text").encodeToByteArray(), reply.signature))
                    } finally {
                        _state.update { it.copy(busy = false) }
                    }
                }
            }
        }
    }

    private fun signInPayload(p: JSONObject) = SeekerSignInPayload(
        domain = BuildConfig.SIWS_DOMAIN,
        statement = STATEMENT,
        uri = "https://${BuildConfig.SIWS_DOMAIN}",
        version = "1",
        chainId = "mainnet",
        nonce = p.getString("nonce"),
        issuedAt = p.getString("issuedAt"),
        expirationTime = p.getString("expirationTime"),
    )

    /** The standard Sign-In With Solana text (the same layout wallets produce for one-step sign-in). */
    private fun siwsText(address: String, p: SeekerSignInPayload) = buildString {
        append("${p.domain} wants you to sign in with your Solana account:\n$address\n\n${p.statement}\n\n")
        append("URI: ${p.uri}\nVersion: ${p.version}\nChain ID: ${p.chainId}\nNonce: ${p.nonce}\n")
        append("Issued At: ${p.issuedAt}\nExpiration Time: ${p.expirationTime}")
    }

    fun browseAsGuest() = _state.update { it.copy(guest = true, message = null) }

    fun leaveGuest() = _state.update { it.copy(guest = false) }

    fun disconnect() = viewModelScope.launch {
        runCatching { seekerConnect.disconnect() }
        // The devnet connection keeps its own authorization; forget it too, so the next wallet starts fresh.
        runCatching { vaultWallet.disconnect() }
        phantom.forget()
        prefs.edit().remove(K_SESSION_ADDRESS).remove(K_ROUTE).remove(K_ROUTE_AT).apply()
        guardStore.session = null
        _state.update { it.copy(address = null, signedIn = false, wallet = Load.Idle, seeker = Load.Idle) }
        // A vault the wallet owns goes with the wallet; signing in again finds it on-chain.
        // A vault a Rede key on this phone owns stays, since that key is still here.
        if (_state.value.vault.ownerIsWallet) forgetWalletVault()
    }

    private fun forgetWalletVault() {
        prefs.edit().remove(K_VAULT).remove(K_VAULT_OWNER).remove(K_VAULT_WALLET).remove(K_VAULT_DEMO).apply()
        updateVault { VaultUi(myKey = it.myKey) }
    }

    fun refreshWallet() {
        val address = _state.value.address ?: return
        walletJob?.cancel()
        walletJob = viewModelScope.launch {
            _state.update { it.copy(wallet = Load.Loading) }
            val r = runCatching { api.walletValue(address, _state.value.currency, guardStore.session) }
            // An expired or missing session: ask for a fresh sign-in rather than showing a broken card.
            if ((r.exceptionOrNull() as? ApiException)?.status == 401) {
                prefs.edit().remove(K_SESSION_ADDRESS).apply()
                guardStore.session = null
                _state.update { it.copy(signedIn = false, wallet = Load.Idle, message = "Please sign in again.") }
                return@launch
            }
            _state.update { s -> s.copy(wallet = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Couldn't price your wallet.") })) }
            if (r.isSuccess) loadSeeker(address)
        }
    }

    /** Seeker Genesis Token, SKR and fake SKR for the signed-in wallet. Quietly hidden if it fails. */
    private suspend fun loadSeeker(address: String) {
        val r = runCatching { api.seeker(address, _state.value.currency, guardStore.session) }
        _state.update { s -> s.copy(seeker = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "") })) }
    }

    fun checkPlatform(url: String) = viewModelScope.launch {
        if (url.isBlank()) return@launch
        // A pasted message that offers a coin at the seller's price: check that price, not a site.
        val offer = url.trim().takeIf { it.contains(' ') }?.let { ProfitClaims.offer(it) }
        if (offer != null) {
            _state.update { it.copy(platform = Load.Idle, token = Load.Idle, offer = Load.Loading, report = Load.Idle) }
            val r = runCatching { api.offer(offer.asset, offer.priceUsd, _state.value.currency) }
            r.getOrNull()?.let {
                protection.add(ProtectionEvent.TokenChecked)
                if (it.risky) protection.add(ProtectionEvent.TokenCaught)
            }
            _state.update { s -> s.copy(offer = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Check failed.") })) }
            return@launch
        }
        // A bare Solana address is a token someone wants you to buy, not a website.
        val mint = url.trim().takeIf { it.matches(Regex("""[1-9A-HJ-NP-Za-km-z]{32,44}""")) }
        if (mint != null) {
            _state.update { it.copy(platform = Load.Idle, token = Load.Loading, offer = Load.Idle, report = Load.Idle) }
            val t = runCatching { api.token(mint, _state.value.currency) }
            t.getOrNull()?.let {
                protection.add(ProtectionEvent.TokenChecked)
                if (it.risky) protection.add(ProtectionEvent.TokenCaught)
            }
            _state.update { s -> s.copy(token = t.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Check failed.") })) }
            return@launch
        }
        _state.update { it.copy(platform = Load.Loading, token = Load.Idle, offer = Load.Idle, report = Load.Idle) }
        val r = runCatching { api.platform(url.trim()) }
        r.getOrNull()?.let {
            protection.add(ProtectionEvent.LinkChecked)
            if (it.verdict == "impersonation") protection.add(ProtectionEvent.LinkCaught)
        }
        _state.update { s -> s.copy(platform = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Check failed.") })) }
    }

    /** F6: read a shared or picked screenshot on the phone, then check its numbers. */
    fun checkScreenshot(uri: Uri) = checkPicture("your screenshot") { ScreenshotReader.read(getApplication(), uri) }

    /** The bundled example, so anyone can see the check work without a scam screenshot to hand. */
    fun checkSampleScreenshot() = checkPicture("the sample screenshot") {
        val bmp = getApplication<Application>().assets.open(SAMPLE_SCREENSHOT).use { BitmapFactory.decodeStream(it) }
        ScreenshotReader.read(bmp)
    }

    private fun checkPicture(source: String, read: suspend () -> String) = viewModelScope.launch {
        _state.update { it.copy(screenshot = Load.Loading) }
        val text = runCatching { read() }.getOrElse {
            _state.update { s -> s.copy(screenshot = Load.Failed("Rede couldn't read that picture.")) }
            return@launch
        }
        checkClaimsIn(text, source)
    }

    /** Claims written in a message ("bought SOL at $8, up 900%"), shared to Rede as text. */
    fun checkClaimsText(text: String) = viewModelScope.launch { checkClaimsIn(text, "the message") }

    private suspend fun checkClaimsIn(text: String, source: String) {
        val claims = ProfitClaims.parse(text)
        if (claims.isEmpty()) {
            _state.update { it.copy(screenshot = Load.Ready(ScreenshotCheck(emptyList(), null, source))) }
            return
        }
        _state.update { it.copy(screenshot = Load.Loading) }
        val r = runCatching { api.claims(claims) }
        r.getOrNull()?.let {
            protection.add(ProtectionEvent.ClaimsChecked)
            if (it.verdict == "fake_price" || it.verdict == "inflated_gain") protection.add(ProtectionEvent.ClaimsCaught)
        }
        _state.update { s ->
            s.copy(screenshot = r.fold({ Load.Ready(ScreenshotCheck(claims, it, source)) }, { Load.Failed(it.message ?: "Check failed.") }))
        }
    }

    /** Text shared to Rede: a link goes to the site check, numbers to the profits check. */
    fun checkShared(text: String) {
        val claims = ProfitClaims.parse(text)
        val link = PressureRules.target(text)
        val mint = PressureRules.mints(text).firstOrNull()
            ?: text.trim().takeIf { it.matches(Regex("""[1-9A-HJ-NP-Za-km-z]{32,44}""")) }
        if (mint != null) {
            _state.update { it.copy(checkPrefill = CheckPrefill(mint)) }
            checkPlatform(mint)
        } else if (link == null && claims.isNotEmpty()) {
            _state.update { it.copy(checkPrefill = CheckPrefill(text, CheckMode.Screenshot)) }
            checkClaimsText(text)
        } else if (link != null) {
            _state.update { it.copy(checkPrefill = CheckPrefill(link)) }
            checkPlatform(link)
        } else {
            // No link and no prices: nothing to look up, and message text stays on the phone.
            _state.update {
                it.copy(
                    checkPrefill = CheckPrefill(""),
                    platform = Load.Failed("There's no link or price in that text. Share a link, a website or a profit screenshot."),
                )
            }
        }
    }

    fun showScreenshotMode() = _state.update { it.copy(checkPrefill = CheckPrefill("", CheckMode.Screenshot)) }

    fun clearChecks() = _state.update { it.copy(platform = Load.Idle, token = Load.Idle, offer = Load.Idle, screenshot = Load.Idle, report = Load.Idle) }

    /** Reports the site or address on screen as a scam, for Seeker owners (a Genesis Token or 1,000 SKR). */
    fun report(target: String) = viewModelScope.launch {
        if (_state.value.report is Load.Loading) return@launch
        _state.update { it.copy(report = Load.Loading) }
        val r = runCatching { api.report(target) }
        _state.update { s ->
            s.copy(report = r.fold(
                { n -> Load.Ready("Reported. ${if (n == 1) "You're the first to report it, and people who check it now see that." else "It has $n reports now, and people who check it see them."}") },
                { Load.Failed(it.message ?: "Couldn't send the report.") },
            ))
        }
    }

    fun setApiBase(url: String) {
        prefs.edit().putString("apiBase", url.trim()).apply()
        _state.update { it.copy(apiBase = url.trim()) }
        refreshWallet()
    }

    fun setCurrency(code: String) {
        prefs.edit().putString("currency", code.lowercase(Locale.ROOT)).apply()
        _state.update { it.copy(currency = code.lowercase(Locale.ROOT)) }
        refreshWallet()
        refreshVault()
    }

    fun loadAlerts() = viewModelScope.launch {
        val r = runCatching { api.alerts() }
        r.getOrNull()?.let { feed ->
            val marked = withContext(Dispatchers.Default) { SafetyAlerts.markOnPhone(feed, getApplication<Application>().packageManager) }
            _state.update { it.copy(alerts = Load.Ready(marked)) }
        } ?: _state.update { if (it.alerts is Load.Ready) it else it.copy(alerts = Load.Failed("Couldn't load the latest alerts.")) }
    }

    // F8: the Cool-off Vault.


    private fun updateVault(f: (VaultUi) -> VaultUi) = _state.update { it.copy(vault = f(it.vault)) }

    fun loadVault() = viewModelScope.launch {
        val key = runCatching { withContext(Dispatchers.Default) { myKey.address } }.getOrNull()
        updateVault {
            it.copy(
                myKey = key,
                multisig = prefs.getString(K_VAULT, null),
                demoTrusted = prefs.getBoolean(K_VAULT_DEMO, false),
                owner = prefs.getString(K_VAULT_OWNER, null),
                ownerIsWallet = prefs.getBoolean(K_VAULT_WALLET, false),
            )
        }
        if (_state.value.vault.multisig == null) findOwnedVault()
        refreshVault()
    }

    /** A new or reset phone: the wallet still owns its vault, so look it up by the signed-in wallet. */
    private suspend fun findOwnedVault() {
        val owner = _state.value.address?.takeIf { _state.value.signedIn } ?: return
        val multisig = runCatching { api.owned(owner, guardStore.session).lastOrNull() }.getOrNull() ?: return
        prefs.edit().putString(K_VAULT, multisig).putString(K_VAULT_OWNER, owner)
            .putBoolean(K_VAULT_WALLET, true).putBoolean(K_VAULT_DEMO, false).apply()
        updateVault { it.copy(multisig = multisig, owner = owner, ownerIsWallet = true, demoTrusted = false, message = "Found your vault from your wallet.") }
    }

    fun refreshVault() = viewModelScope.launch {
        val multisig = _state.value.vault.multisig ?: return@launch
        val r = runCatching { api.vault(multisig, _state.value.currency) }
        updateVault { v ->
            r.fold(
                { v.copy(state = Load.Ready(it), clockOffset = it.serverNow - System.currentTimeMillis() / 1000) },
                { if (v.state is Load.Ready) v.copy(message = it.message) else v.copy(state = Load.Failed(it.message ?: "Couldn't reach the vault.")) },
            )
        }
    }

    /**
     * Makes the vault on devnet, owned by your wallet. If the wallet won't connect on devnet, Rede
     * says how to fix it and offers a key of its own instead ([useRevedKey]). Without a friend's key,
     * a stand-in on this phone plays your trusted person.
     */
    fun createVault(host: ComponentActivity, trustedKey: String, useRevedKey: Boolean = false, waitSeconds: Int = 120) = vaultAction {
        val trusted = trustedKey.trim().ifEmpty { standIn.address }
        val owner = if (useRevedKey) {
            myKey.address
        } else {
            val auth = try {
                asWallet { vaultWallet.connect(host) }
            } catch (e: SeekerConnectException) {
                if (e.code == SeekerConnectException.Code.CANCELLED) return@vaultAction null
                updateVault { it.copy(walletNeedsDevnet = true) }
                throw IllegalStateException(DEVNET_HELP)
            }
            val picked = auth.accounts.firstOrNull()?.address ?: throw IllegalStateException(DEVNET_HELP)
            // Sign-in (mainnet) and the vault (devnet) are two wallet prompts; a different account
            // in the second would be refused by the server, so say so here, in plain words.
            val signedInAs = prefs.getString(K_SESSION_ADDRESS, null)
            if (signedInAs != null && picked != signedInAs) {
                runCatching { vaultWallet.disconnect() }
                throw IllegalStateException(
                    "Your wallet offered ${picked.take(4)}\u2026${picked.takeLast(4)}, but you signed in with " +
                        "${signedInAs.take(4)}\u2026${signedInAs.takeLast(4)}. Make the vault again and pick that account.",
                )
            }
            picked
        }
        // Rede's own key agrees, in a signature, to own a vault made by the signed-in wallet.
        val signedIn = prefs.getString(K_SESSION_ADDRESS, null)
        val proof = if (useRevedKey && signedIn != null) {
            Base64.encodeToString(myKey.sign("reved: $owner owns a vault for $signedIn".toByteArray()), Base64.NO_WRAP)
        } else {
            null
        }
        val made = api.createVault(owner, trusted, guardStore.session, waitSeconds, proof)
        val multisig = made.multisig
        prefs.edit()
            .putString(K_VAULT, multisig).putBoolean(K_VAULT_DEMO, trustedKey.isBlank())
            .putString(K_VAULT_OWNER, owner).putBoolean(K_VAULT_WALLET, !useRevedKey)
            .apply()
        updateVault { it.copy(multisig = multisig, demoTrusted = trustedKey.isBlank(), owner = owner, ownerIsWallet = !useRevedKey, walletNeedsDevnet = false) }
        GuardianWatch.schedule(getApplication())
        val who = if (useRevedKey) "Your vault is ready." else "Your vault is ready, and your wallet owns it."
        when (made.grant) {
            "genesis" -> "$who Your Seeker Genesis Token got it 0.05 test SOL."
            "skr" -> "$who The SKR in your wallet got it 0.05 test SOL."
            "allowance" -> "$who There's 0.05 test SOL in it."
            "used" -> "$who It starts empty: this wallet had its free test SOL already. Add devnet SOL from your wallet."
            else -> "$who It starts empty: today's free test SOL is used up. Add devnet SOL from your wallet (free at faucet.solana.com)."
        }
    }

    fun startWithdrawal(host: ComponentActivity, amountSol: String, to: String) = vaultAction {
        val v = _state.value.vault
        val multisig = v.multisig ?: return@vaultAction null
        val sol = amountSol.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: throw IllegalArgumentException("Enter an amount of SOL.")
        val dest = to.trim().ifEmpty { _state.value.address ?: throw IllegalArgumentException("Enter where to send it.") }
        val owner = v.owner ?: myKey.address
        ownerSigns(host) { api.prepareWithdrawal(multisig, owner, dest, Math.round(sol * 1e9), guardStore.session) }
        alertTrustedSoon()
        "Withdrawal started. It waits before it can be sent."
    }

    fun sendWithdrawal(host: ComponentActivity, index: Int) = vaultAction {
        val v = _state.value.vault
        val multisig = v.multisig ?: return@vaultAction null
        ownerSigns(host) { api.prepareExecute(multisig, v.owner ?: myKey.address, index) }
        "Sent."
    }

    /**
     * "Try to send it now": Solana runs the send without anyone signing and gives its answer. The
     * wallet isn't asked to sign a transaction the program will refuse.
     */
    fun trySendEarly(index: Int) = vaultAction {
        val v = _state.value.vault
        val multisig = v.multisig ?: return@vaultAction null
        api.tryExecute(multisig, v.owner ?: myKey.address, index)
    }

    /** Cancel on your own vault: as yourself, or as the stand-in trusted person on this phone. */
    fun cancelWithdrawal(host: ComponentActivity, index: Int, asTrusted: Boolean) = vaultAction {
        val v = _state.value.vault
        val multisig = v.multisig ?: return@vaultAction null
        if (asTrusted) {
            signAndSend(api.prepareCancel(multisig, standIn.address, index), standIn)
        } else {
            ownerSigns(host) { api.prepareCancel(multisig, v.owner ?: myKey.address, index) }
        }
        protection.add(ProtectionEvent.VaultCancel)
        "Cancelled. The SOL stays in the vault."
    }

    /**
     * Adds devnet SOL from your wallet to the vault. The wallet only signs and Rede sends it: Phantom
     * in Testnet mode never answered a request to sign and send. When your wallet owns the vault,
     * the SOL comes from it, so the wallet opens once instead of twice.
     */
    fun deposit(host: ComponentActivity, amountSol: String) = vaultAction {
        val multisig = _state.value.vault.multisig ?: return@vaultAction null
        val sol = amountSol.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 } ?: throw IllegalArgumentException("Enter an amount of SOL.")
        val v = _state.value.vault
        val from = v.owner?.takeIf { v.ownerIsWallet } ?: run {
            asWallet { vaultWallet.connect(host).accounts.firstOrNull()?.address ?: throw IllegalStateException(DEVNET_HELP) }
        }
        val lamports = Math.round(sol * 1e9)
        val before = runCatching { api.vault(multisig, _state.value.currency).lamports }.getOrNull()
            ?: (_state.value.vault.state as? Load.Ready)?.value?.lamports
        walletSigns(host, api.prepareDeposit(multisig, from, lamports))
        val added = "Added $sol SOL. It can only leave through a withdrawal that waits."
        // Rede answers only once Solana confirmed it, so with no balance to compare, that is enough.
        if (before == null) return@vaultAction added.also { refreshVault() }
        // Wait until the vault's balance shows it too, as the screen reads it from there.
        repeat(20) {
            delay(1500)
            val now = runCatching { api.vault(multisig, _state.value.currency).lamports }.getOrNull()
            if (now != null && now >= before + lamports) {
                return@vaultAction added
            }
        }
        "Your wallet sent $sol SOL, but the vault doesn't show it yet. Devnet can be slow: check back in a minute."
    }

    /** A friend's "please check this withdrawal" link: you're their trusted person. */
    fun openGuarded(multisig: String) = viewModelScope.launch {
        updateVault { it.copy(guarded = Load.Loading) }
        val r = runCatching { api.vault(multisig, _state.value.currency) }
        updateVault { v -> v.copy(guarded = r.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "Couldn't open that vault.") })) }
    }

    fun cancelGuarded(index: Int) = viewModelScope.launch {
        val g = (_state.value.vault.guarded as? Load.Ready)?.value ?: return@launch
        updateVault { it.copy(busy = true, message = null) }
        val r = runCatching { signAndSend(api.prepareCancel(g.multisig, myKey.address, index), myKey) }
        updateVault { it.copy(busy = false, message = r.fold({ "You cancelled it. Their SOL stays in their vault." }, { it.message })) }
        openGuarded(g.multisig)
    }

    /** The owner signs: the wallet through Seeker Connect on devnet, or the Rede key on this phone. */
    private suspend fun ownerSigns(host: ComponentActivity, prepare: suspend () -> Prepared): String {
        if (!_state.value.vault.ownerIsWallet) return signAndSend(prepare(), myKey)
        // A transaction is only good for about a minute. If the wallet took longer, build a fresh one
        // and ask once more instead of failing.
        return try {
            walletSigns(host, prepare())
        } catch (e: Exception) {
            if (e.message?.contains("took too long") != true) throw e
            walletSigns(host, prepare())
        }
    }

    private suspend fun walletSigns(host: ComponentActivity, p: Prepared): String {
        val tx = android.util.Base64.decode(p.tx, android.util.Base64.NO_WRAP)
        val signed = try {
            asWallet { vaultWallet.signTransactions(host, listOf(tx)).single() }
        } catch (e: SeekerConnectException) {
            // Mobile Wallet Adapter 2 lets a wallet support only "sign and send". The transaction
            // already carries Rede's fee-payer signature, so such a wallet can sign and send it.
            if (e.code != SeekerConnectException.Code.WALLET_ERROR) throw IllegalStateException(describe(e) ?: "You cancelled in your wallet.")
            return walletSignsAndSends(host, tx) ?: throw IllegalStateException(describe(e) ?: "Your wallet couldn't sign that.")
        }
        return api.submitSigned(android.util.Base64.encodeToString(signed, android.util.Base64.NO_WRAP), p.seal)
    }

    /** The wallet signs and sends [tx] itself; null if it can't do that either. */
    private suspend fun walletSignsAndSends(host: ComponentActivity, tx: ByteArray): String? = try {
        val options = SeekerSignAndSendOptions(null, "confirmed", null, null, true)
        Base58.encode(asWallet { vaultWallet.signAndSendTransactions(host, listOf(tx), options) }.single())
    } catch (e: SeekerConnectException) {
        if (e.code in USER_STOPPED) throw IllegalStateException(describe(e) ?: "You cancelled in your wallet.")
        null
    }

    private suspend fun signAndSend(p: Prepared, key: DeviceKey): String {
        val signature = withContext(Dispatchers.Default) { key.sign(p.message) }
        return api.submit(p, signature)
    }

    /**
     * The trusted person's phone checks on its own; with the stand-in on this phone, look a few
     * times now so its alert shows while the withdrawal is fresh on devnet.
     */
    private fun alertTrustedSoon() {
        val app = getApplication<Application>()
        GuardianWatch.schedule(app)
        viewModelScope.launch(Dispatchers.IO) {
            repeat(5) {
                delay(4_000)
                runCatching { GuardianWatch.check(app) }
            }
        }
    }

    private fun vaultAction(action: suspend () -> String?) = viewModelScope.launch {
        updateVault { it.copy(busy = true, message = null) }
        val r = runCatching { action() }
        // A cancelled coroutine (the screen closed) must stop here, not show as an error.
        r.exceptionOrNull()?.let { if (it is kotlinx.coroutines.CancellationException) throw it }
        updateVault { it.copy(busy = false, message = r.fold({ it }, { e -> e.message ?: "That didn't work." })) }
        refreshVault()
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun dismissVaultMessage() = updateVault { it.copy(message = null) }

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
        private const val STATEMENT = "Sign in to Rede. This doesn't cost anything and can't move your funds."
        /** Wrong number, then warmth, then a trading uncle: the opening of a pig-butchering scam. */
        val SLOW_CHAT = listOf(
            "Hi, is this Daniel? Sorry, I think I saved the wrong number. I'm Lina, nice to meet you anyway",
            "You seem really kind. I feel like I've known you for years, I'm so glad I texted the wrong number haha",
            "My uncle works at a trading firm, he taught me a lot about crypto",
        )
        /** The longest a wallet request may hold the guard off, if the wallet never answers. */
        private const val WALLET_REQUEST_MAX_MS = 120_000L
        const val SAMPLE_CHAT = "Binance support: your account is frozen. Pay the 0.5 SOL unlock fee within 30 minutes at binance-support.net/verify"
        private const val K_ROUTE = "wallet.route"
        private const val K_ROUTE_AT = "wallet.route.at"
        private const val ROUTE_MS = 24 * 3_600_000L
        private const val K_VAULT_OWNER = "vault.owner"
        private const val K_VAULT_WALLET = "vault.ownerIsWallet"
        const val K_SESSION_ADDRESS = "session.address"
        const val DEVNET_HELP = "Your wallet didn't connect on devnet, where the vault runs. In Phantom, turn on Testnet mode " +
            "(Settings, Developer settings), then try again. Or make the vault with a Rede key on this phone."
        private const val ROUTE_PHANTOM = "phantom"
        private const val K_PENDING = "phantom.pending"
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
