package app.reved.chat

import android.content.Context
import androidx.core.content.edit
import app.reved.chat.PressureRules.Kind
import java.security.MessageDigest

/**
 * Remembers which quiet tactics each conversation has used, so a scam that takes months is caught
 * when its pieces line up. Pig-butchering scammers chat for 3 to 11 months before money comes up
 * (Oak & Shafiq, SOUPS 2025), so cues are kept for a year.
 *
 * Only the kind of cue and its time are stored, under a one-way hash of the app and chat name.
 * Never the message, the name or the number.
 */
class ChatMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("chat_memory", Context.MODE_PRIVATE)

    /**
     * Adds what [cues] says about the conversation and returns the playbook it now matches, if
     * that's news: the same playbook isn't reported twice in a week.
     */
    fun observe(app: String, conversation: String, cues: List<Kind>, now: Long = System.currentTimeMillis()): Playbook? {
        if (cues.isEmpty()) return null
        val key = keyOf(app, conversation)
        val seen = load(key, now).toMutableMap()
        cues.forEach { seen[it] = now }
        val playbook = Playbook.match(seen.keys)
        val lastName = prefs.getString("$key.p", null)
        val lastAt = prefs.getLong("$key.pAt", 0)
        val fresh = playbook != null && (playbook.name != lastName || now - lastAt > WEEK_MS)
        prefs.edit {
            putString(key, seen.entries.joinToString(",") { "${it.key.name}:${it.value}" })
            if (fresh) { putString("$key.p", playbook!!.name); putLong("$key.pAt", now) }
        }
        trim()
        return if (fresh) playbook else null
    }

    /** Drops what this conversation has added up to, so a demo can start again. */
    fun forget(app: String, conversation: String) {
        val key = keyOf(app, conversation)
        prefs.edit { remove(key); remove("$key.p"); remove("$key.pAt") }
    }

    private fun load(key: String, now: Long): Map<Kind, Long> = prefs.getString(key, null)?.split(',')?.mapNotNull {
        val (k, t) = it.split(':').takeIf { p -> p.size == 2 } ?: return@mapNotNull null
        val kind = runCatching { Kind.valueOf(k) }.getOrNull() ?: return@mapNotNull null
        val at = t.toLongOrNull()?.takeIf { now - it < KEEP_MS } ?: return@mapNotNull null
        kind to at
    }?.toMap() ?: emptyMap()

    /** Keeps the store small: the conversations heard from least recently go first. */
    private fun trim() {
        val convos = prefs.all.keys.filter { '.' !in it }
        if (convos.size <= MAX_CONVERSATIONS) return
        val newest = { k: String -> prefs.getString(k, "")!!.split(',').maxOfOrNull { it.substringAfter(':').toLongOrNull() ?: 0 } ?: 0 }
        val drop = convos.sortedBy(newest).take(convos.size - MAX_CONVERSATIONS)
        prefs.edit { drop.forEach { remove(it); remove("$it.p"); remove("$it.pAt") } }
    }

    companion object {
        private const val KEEP_MS = 365L * 24 * 3_600_000
        private const val WEEK_MS = 7L * 24 * 3_600_000
        private const val MAX_CONVERSATIONS = 300

        fun keyOf(app: String, conversation: String): String {
            val d = MessageDigest.getInstance("SHA-256").digest("$app|${conversation.trim().lowercase()}".toByteArray())
            return d.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}

/**
 * The known slow playbooks, as combinations of quiet cues. Each is a scam pattern reported by
 * victims or regulators; any one cue alone is ordinary life.
 */
enum class Playbook(val label: String, val reason: String) {
    PigButchering(
        "a new contact who got friendly is now steering you toward investing, the pattern of pig-butchering scams",
        "comes from a new contact who got friendly and is now steering you toward investing",
    ),
    InvestmentGrooming(
        "someone is building you up to invest through their platform or group",
        "is building you up to invest through their platform or group",
    ),
    RomanceMoney(
        "someone you only know online, and who is very affectionate, is asking for money",
        "comes from someone you only know online who is very affectionate and now asks for money",
    ),
    JobToDeposit(
        "an unsolicited job offer is moving toward a platform, the pattern of task scams",
        "comes from an unsolicited job offer that is moving toward a platform",
    ),
    NewNumberMoney(
        "someone writing from a new number is now asking for money, the pattern of \"hi mum\" scams",
        "comes from someone on a new number who is now asking for money",
    ),
    GuiltAfterMoney(
        "guilt is being used after talk of money or investing",
        "uses guilt after talk of money or investing",
    ),
    ManyTactics(
        "this chat has used several tactics scammers use",
        "comes from a chat that has used several tactics scammers use",
    );

    companion object {
        private val rapport = setOf(Kind.StrangerOpener, Kind.Affection, Kind.MoveChat)
        private val invest = setOf(Kind.InvestPivot, Kind.PlatformPush, Kind.Exclusive, Kind.ProfitShow, Kind.Reinvest)
        private val investStrong = setOf(Kind.InvestPivot, Kind.Exclusive, Kind.ProfitShow, Kind.Reinvest)

        fun match(cues: Set<Kind>): Playbook? = when {
            cues.any { it in rapport } && cues.any { it in invest } -> PigButchering
            Kind.InvestPivot in cues && cues.count { it in invest } >= 2 && cues.any { it in investStrong - Kind.InvestPivot || it == Kind.PlatformPush } -> InvestmentGrooming
            Kind.RemoteJob in cues && (Kind.PlatformPush in cues || Kind.MoneyAsk in cues) -> JobToDeposit
            Kind.MoneyAsk in cues && (Kind.Affection in cues || Kind.NoCalls in cues) && (cues.size >= 3 || Kind.NoCalls in cues) -> RomanceMoney
            Kind.NewContact in cues && Kind.MoneyAsk in cues -> NewNumberMoney
            Kind.Guilt in cues && cues.any { it in invest || it == Kind.MoneyAsk } -> GuiltAfterMoney
            cues.size >= 4 -> ManyTactics
            else -> null
        }
    }
}
