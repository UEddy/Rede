package app.reved.guard

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** The guard's settings and timers, shared by the app, the service and the warning screen. */
class GuardStore(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("guard", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(v) = prefs.edit { putBoolean("enabled", v) }

    var simulatedCallUntil: Long
        get() = prefs.getLong("simulatedCallUntil", 0)
        set(v) = prefs.edit { putLong("simulatedCallUntil", v) }

    var coolOffUntil: Long
        get() = prefs.getLong("coolOffUntil", 0)
        set(v) = prefs.edit { putLong("coolOffUntil", v) }

    /** When the current call started (0 when there's no call), so a call keeps its start across service restarts. */
    var callSince: Long
        get() = prefs.getLong("callSince", 0)
        set(v) = prefs.edit { putLong("callSince", v) }

    /** When the last call ended, and when that call had started. */
    var callEndedAt: Long
        get() = prefs.getLong("callEndedAt", 0)
        set(v) = prefs.edit { putLong("callEndedAt", v) }
    var lastCallSince: Long
        get() = prefs.getLong("lastCallSince", 0)
        set(v) = prefs.edit { putLong("lastCallSince", v) }

    /** The start of the call the person said was fine, and how far: see [GuardRules.callLevel]. */
    var callPassFor: Long
        get() = prefs.getLong("callPassFor", 0)
        set(v) = prefs.edit { putLong("callPassFor", v) }
    var callPassLevel: Int
        get() = prefs.getInt("callPassLevel", 0)
        set(v) = prefs.edit { putInt("callPassLevel", v) }

    /** The call that ended, when the person said the minutes after it were fine. Kept apart from
     *  the pass during the call: "hang up and send it now" is how many scams end, so a call they
     *  trusted still gets the after-call check. */
    var afterPassFor: Long
        get() = prefs.getLong("afterPassFor", 0)
        set(v) = prefs.edit { putLong("afterPassFor", v) }
    var afterPassLevel: Int
        get() = prefs.getInt("afterPassLevel", 0)
        set(v) = prefs.edit { putInt("afterPassLevel", v) }

    /** How much of the current call, or of the minutes after the last one, the person has passed. */
    val callPass: Int get() = when {
        callSince != 0L -> if (callPassFor == callSince) callPassLevel else 0
        lastCallSince != 0L && afterPassFor == lastCallSince -> afterPassLevel
        else -> 0
    }

    fun passCall(level: Int) {
        val call = callSince
        if (call != 0L) {
            prefs.edit { putLong("callPassFor", call); putInt("callPassLevel", maxOf(level, if (callPassFor == call) callPassLevel else 0)) }
        } else if (lastCallSince != 0L) {
            val call = lastCallSince
            prefs.edit { putLong("afterPassFor", call); putInt("afterPassLevel", maxOf(level, if (afterPassFor == call) afterPassLevel else 0)) }
        }
    }

    /** Until when [wallet] opens without the pause, after "Continue" on it; other wallets still pause. */
    fun passUntil(wallet: String): Long =
        if (prefs.getString("passWallet", null) == wallet) prefs.getLong("passUntil", 0) else 0

    /** The warning signs the last "Continue" covered: see [GuardRules.kind]. */
    val passedKinds: Set<String> get() = prefs.getStringSet("passKinds", null)?.toSet() ?: emptySet()

    fun pass(wallet: String, until: Long, kinds: Set<String>) = prefs.edit {
        putString("passWallet", wallet); putLong("passUntil", until); putStringSet("passKinds", kinds.toSet())
    }

    /** Forgets every "Continue" and any open wallet request of Rede's, so a demo always shows its warning. */
    fun clearPasses() = prefs.edit {
        remove("passWallet"); remove("passUntil"); remove("passKinds"); remove("callPassFor"); remove("callPassLevel"); remove("afterPassFor"); remove("afterPassLevel")
        remove("selfRequestUntil")
    }

    /** Until when the wallet in front is answering Rede's own request (sign-in or a vault step). */
    var selfRequestUntil: Long
        get() = prefs.getLong("selfRequestUntil", 0)
        set(v) = prefs.edit { putLong("selfRequestUntil", v) }

    var trustedName: String
        get() = prefs.getString("trustedName", "") ?: ""
        set(v) = prefs.edit { putString("trustedName", v.trim()) }

    var trustedPhone: String
        get() = prefs.getString("trustedPhone", "") ?: ""
        set(v) = prefs.edit { putString("trustedPhone", v.trim()) }

    /** The signed-in wallet, so the warning can show what's at stake. */
    var address: String?
        get() = prefs.getString("address", null)
        set(v) = prefs.edit { if (v == null) remove("address") else putString("address", v) }

    /** The API session, so the warning can price the signed-in wallet. */
    // Kept in memory too, so a phone whose Keystore refuses still works until the app restarts.
    @Volatile private var sessionCache: String? = null

    /** The API session token, stored sealed by Android Keystore ([Sealed]), never as plain text. */
    var session: String?
        get() {
            sessionCache?.let { return it }
            val stored = prefs.getString("session", null) ?: return null
            // A token saved in plain text by an older version is sealed the first time it's read.
            val token = if (stored.startsWith(Sealed.PREFIX)) Sealed.open(stored) else stored.also { session = it }
            if (token == null) prefs.edit { remove("session") }
            sessionCache = token
            return token
        }
        set(v) {
            sessionCache = v
            val sealed = v?.let(Sealed::seal)
            prefs.edit { if (sealed == null) remove("session") else putString("session", sealed) }
        }

    var currency: String
        get() = prefs.getString("currency", "usd") ?: "usd"
        set(v) = prefs.edit { putString("currency", v) }

    var apiBase: String?
        get() = prefs.getString("apiBase", null)
        set(v) = prefs.edit { if (v == null) remove("apiBase") else putString("apiBase", v) }

    /** The latest chat message that matched a pressure pattern (F2), kept on the phone for an hour. */
    var chatAt: Long
        get() = prefs.getLong("chatAt", 0)
        set(v) = prefs.edit { putLong("chatAt", v) }

    fun recordChat(app: String, quote: String, at: Long, target: String? = null, why: String? = null) = prefs.edit {
        putString("chatApp", app); putString("chatQuote", quote); putLong("chatAt", at)
        if (target == null) remove("chatTarget") else putString("chatTarget", target)
        if (why == null) remove("chatWhy") else putString("chatWhy", why)
    }

    /** The link or token address in that message, for "Check what they sent me". */
    val chatTarget: String? get() = prefs.getString("chatTarget", null)

    /** A link, token or profit claim checked automatically from a chat, for the Check tab. */
    fun recordScan(app: String, what: String, headline: String, at: Long, flagged: Boolean = false) = prefs.edit {
        putString("scanLast", "$app · $what: $headline"); putLong("scanAt", at); putInt("scanCount", prefs.getInt("scanCount", 0) + 1)
        val entry = AutoScan(app, what, headline, at, flagged)
        putString("scanHistory", (listOf(entry) + scans).take(MAX_SCANS).joinToString("\n") { it.encode() })
    }

    /** The latest automatic checks, newest first. */
    val scans: List<AutoScan>
        get() = prefs.getString("scanHistory", null)?.lines()?.mapNotNull(AutoScan::decode) ?: emptyList()

    val lastScan: String? get() = prefs.getString("scanLast", null)
    val scanCount: Int get() = prefs.getInt("scanCount", 0)

    /** A remote-control app showed a live-session notification. */
    fun recordRemote(app: String, at: Long) = prefs.edit { putLong("remote.$app", at) }

    fun remoteSeen(): Map<String, Long> = Packages.REMOTE_ACCESS.values.mapNotNull { app ->
        prefs.getLong("remote.$app", 0).takeIf { it > 0 }?.let { app to it }
    }.toMap()

    fun chatReason(): Reason.Chat? {
        val app = prefs.getString("chatApp", null) ?: return null
        val quote = prefs.getString("chatQuote", null) ?: return null
        return Reason.Chat(app, quote, prefs.getString("chatWhy", null) ?: "")
    }

    fun clearChat() = prefs.edit { remove("chatApp"); remove("chatQuote"); remove("chatAt"); remove("chatTarget"); remove("chatWhy") }

    fun listen(onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }.also { prefs.registerOnSharedPreferenceChangeListener(it) }

    fun listenScans(onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key -> if (key == "scanHistory") onChange() }
            .also { prefs.registerOnSharedPreferenceChangeListener(it) }

    fun unlisten(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)
}

/** One thing Rede checked by itself as a message arrived. */
data class AutoScan(val app: String, val what: String, val headline: String, val at: Long, val flagged: Boolean) {
    internal fun encode() = listOf(app, what, headline, at.toString(), if (flagged) "1" else "0")
        .joinToString(SEP) { it.replace(SEP, " ").replace("\n", " ") }

    companion object {
        private const val SEP = "\u001F"
        internal fun decode(line: String): AutoScan? {
            val f = line.split(SEP)
            if (f.size != 5) return null
            return AutoScan(f[0], f[1], f[2], f[3].toLongOrNull() ?: return null, f[4] == "1")
        }
    }
}

private const val MAX_SCANS = 12
