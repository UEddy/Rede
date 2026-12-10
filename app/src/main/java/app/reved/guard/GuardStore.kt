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

    var passUntil: Long
        get() = prefs.getLong("passUntil", 0)
        set(v) = prefs.edit { putLong("passUntil", v) }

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

    fun recordChat(app: String, quote: String, at: Long) = prefs.edit {
        putString("chatApp", app); putString("chatQuote", quote); putLong("chatAt", at)
    }

    fun chatReason(): Reason.Chat? {
        val app = prefs.getString("chatApp", null) ?: return null
        val quote = prefs.getString("chatQuote", null) ?: return null
        return Reason.Chat(app, quote)
    }

    fun clearChat() = prefs.edit { remove("chatApp"); remove("chatQuote"); remove("chatAt") }

    fun listen(onChange: () -> Unit): SharedPreferences.OnSharedPreferenceChangeListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> onChange() }.also { prefs.registerOnSharedPreferenceChangeListener(it) }

    fun unlisten(l: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(l)
}
