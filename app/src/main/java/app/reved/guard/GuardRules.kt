package app.reved.guard

/** Why the guard is stepping in. */
sealed interface Reason {
    /** A phone call or a voice call in a chat app. */
    data object Call : Reason

    /** "Simulate a call" from the Try-it panel. Labelled as a demo wherever it shows. */
    data object SimulatedCall : Reason

    /** A remote-control app was in use recently. */
    data class RemoteAccess(val app: String) : Reason

    /** A chat message matched a pressure pattern (F2). */
    data class Chat(val app: String, val quote: String, val why: String = "") : Reason

    /** The person started a cool-off and it hasn't ended. */
    data class CoolingOff(val untilMs: Long) : Reason
}

/** What the guard knows at the moment a wallet comes to the front. Everything here stays on the phone. */
data class Signals(
    val now: Long,
    val inCall: Boolean = false,
    val simulatedCallUntil: Long = 0,
    /** App name → when it was last in front. */
    val remoteAccessLastUsed: Map<String, Long> = emptyMap(),
    val chat: Reason.Chat? = null,
    val chatAt: Long = 0,
    val coolOffUntil: Long = 0,
)

/**
 * The guard's decisions, kept free of Android so they're unit-tested. Deterministic rules only:
 * every warning can say exactly why it appeared.
 */
object GuardRules {
    const val REMOTE_WINDOW_MS = 30 * 60_000L
    const val CHAT_WINDOW_MS = 60 * 60_000L
    const val PASS_MS = 5 * 60_000L
    const val COOL_OFF_MS = 10 * 60_000L
    const val SIMULATED_CALL_MS = 2 * 60_000L

    fun reasons(s: Signals): List<Reason> = buildList {
        if (s.coolOffUntil > s.now) add(Reason.CoolingOff(s.coolOffUntil))
        if (s.inCall) add(Reason.Call) else if (s.simulatedCallUntil > s.now) add(Reason.SimulatedCall)
        s.remoteAccessLastUsed.filterValues { s.now - it in 0..REMOTE_WINDOW_MS }.keys.sorted()
            .forEach { add(Reason.RemoteAccess(it)) }
        if (s.chat != null && s.now - s.chatAt in 0..CHAT_WINDOW_MS) add(s.chat)
    }

    /**
     * Warn when a wallet comes to the front and there's a reason, unless the person already chose to
     * continue to this wallet in the last few minutes. A running cool-off can't be skipped that way.
     */
    fun shouldWarn(reasons: List<Reason>, passUntil: Long, now: Long): Boolean {
        if (reasons.isEmpty()) return false
        if (reasons.any { it is Reason.CoolingOff }) return true
        return passUntil <= now
    }

    /** "Continue to my wallet" unlocks after a short pause, or not at all while cooling off. */
    fun continueAllowedAt(reasons: List<Reason>, shownAt: Long): Long? =
        if (reasons.any { it is Reason.CoolingOff }) null else shownAt + 10_000
}
