package app.reved.guard

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray

/**
 * What Rede did for you, kept on the phone for five weeks: the weekly summary on Home and in a
 * weekly notification. Only the kind of event and its time are stored, never a message or link.
 */
enum class ProtectionEvent(val key: String) {
    LinkChecked("lc"), LinkCaught("lx"), ClaimsChecked("cc"), ClaimsCaught("cx"),
    PushyMessage("pm"), Warning("w"), CoolOff("co"), VaultCancel("vc"),
    TokenChecked("tc"), TokenCaught("tx"),
}

data class WeekSummary(val counts: Map<ProtectionEvent, Int>) {
    operator fun get(e: ProtectionEvent) = counts[e] ?: 0
    val checked get() = this[ProtectionEvent.LinkChecked] + this[ProtectionEvent.ClaimsChecked] + this[ProtectionEvent.TokenChecked]
    val caught get() = this[ProtectionEvent.LinkCaught] + this[ProtectionEvent.ClaimsCaught] + this[ProtectionEvent.PushyMessage] + this[ProtectionEvent.TokenCaught]
    val paused get() = this[ProtectionEvent.Warning] + this[ProtectionEvent.CoolOff] + this[ProtectionEvent.VaultCancel]

    val headline: String
        get() = when {
            caught > 0 -> "Rede caught $caught thing${s(caught)} this week"
            paused > 0 -> "Rede paused $paused payment${s(paused)} this week"
            checked > 0 -> "Rede checked $checked thing${s(checked)} this week. All clear."
            else -> "A quiet week. Nothing needed checking."
        }

    /** What Rede caught, one bullet each: these add up to the headline's count. */
    val caughtLines: List<String>
        get() {
            val links = this[ProtectionEvent.LinkCaught]
            val claims = this[ProtectionEvent.ClaimsCaught]
            val tokens = this[ProtectionEvent.TokenCaught]
            val pushy = this[ProtectionEvent.PushyMessage]
            return listOfNotNull(
                "$links fake site${s(links)} in your messages".takeIf { links > 0 },
                "$claims made-up profit${s(claims)}".takeIf { claims > 0 },
                "$tokens risky coin${s(tokens)} or wallet${s(tokens)}".takeIf { tokens > 0 },
                "$pushy pushy message${s(pushy)}".takeIf { pushy > 0 },
            )
        }

    /** One line per kind of thing that happened, most important first. */
    val lines: List<String>
        get() = caughtLines + listOfNotNull(
            "$paused pause${s(paused)} before a wallet or vault payment".takeIf { paused > 0 },
            "$checked check${s(checked)} against CoinGecko".takeIf { checked > 0 },
        )

    /** The quieter tally under the bullets. */
    val footer: String?
        get() = listOfNotNull(
            "$paused pause${s(paused)} before a payment".takeIf { paused > 0 },
            "$checked check${s(checked)} against CoinGecko".takeIf { checked > 0 },
        ).joinToString(" · ").ifBlank { null }

    private fun s(n: Int) = if (n == 1) "" else "s"

    companion object {
        const val WEEK_MS = 7 * 24 * 3_600_000L

        fun of(events: List<Pair<ProtectionEvent, Long>>, now: Long): WeekSummary =
            WeekSummary(events.filter { now - it.second in 0 until WEEK_MS }.groupingBy { it.first }.eachCount())
    }
}

class ProtectionLog(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("protection", Context.MODE_PRIVATE)

    fun add(event: ProtectionEvent, at: Long = System.currentTimeMillis()) = synchronized(LOCK) {
        val keep = events().filter { at - it.second < KEEP_MS }.takeLast(MAX - 1) + (event to at)
        val arr = JSONArray()
        keep.forEach { (e, t) -> arr.put("${e.key}:$t") }
        prefs.edit { putString("events", arr.toString()) }
    }

    fun events(): List<Pair<ProtectionEvent, Long>> {
        val arr = runCatching { JSONArray(prefs.getString("events", "[]")) }.getOrElse { JSONArray() }
        return (0 until arr.length()).mapNotNull { i ->
            val (k, t) = arr.getString(i).split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
            val e = ProtectionEvent.entries.firstOrNull { it.key == k } ?: return@mapNotNull null
            t.toLongOrNull()?.let { e to it }
        }
    }

    fun week(now: Long = System.currentTimeMillis()) = WeekSummary.of(events(), now)

    /** When the last weekly notification went out. */
    var lastWeekly: Long
        get() = prefs.getLong("lastWeekly", 0)
        set(v) = prefs.edit { putLong("lastWeekly", v) }

    /** Safety alerts already announced, so each one notifies once. */
    var seenAlerts: Set<String>
        get() = prefs.getStringSet("seenAlerts", emptySet()) ?: emptySet()
        set(v) = prefs.edit { putStringSet("seenAlerts", v) }

    companion object {
        private val LOCK = Any()
        private const val KEEP_MS = 35 * 24 * 3_600_000L
        private const val MAX = 500
    }
}
