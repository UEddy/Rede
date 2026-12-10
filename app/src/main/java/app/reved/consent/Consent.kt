package app.reved.consent

import android.content.Context

/**
 * Whether the person agreed to the current terms of use and privacy note. Stored on the phone with
 * the version and time. When [VERSION] goes up, the app asks again.
 */
object Consent {
    /** Matches "Version 1" at the top of TERMS.md. */
    const val VERSION = 3

    private fun prefs(context: Context) = context.getSharedPreferences("consent", Context.MODE_PRIVATE)

    fun agreed(context: Context): Boolean = prefs(context).getInt("version", 0) >= VERSION

    fun agree(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putInt("version", VERSION).putLong("agreedAt", now).apply()
    }
}
