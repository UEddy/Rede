package app.reved.guard

/** Why the guard is stepping in. */
sealed interface Reason {
    /** A phone call or a voice call in a chat app. */
    data object Call : Reason

    /** A call that has gone on for [GuardRules.LONG_CALL_MS] or more, which "support" and "bank" scams rely on. */
    data class LongCall(val sinceMs: Long) : Reason

    /**
     * A call ended in the last [GuardRules.AFTER_CALL_MS]: "hang up and send it now". [sinceMs] is
     * when that call started, if seen; after a long call this is a full pause, like the call was.
     */
    data class RecentCall(val endedMs: Long, val sinceMs: Long = 0) : Reason {
        val long: Boolean get() = sinceMs > 0 && endedMs - sinceMs >= GuardRules.LONG_CALL_MS
    }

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
    /** When the current call started, as far as the guard saw it; 0 when not on a call. */
    val callSince: Long = 0,
    /** When the last call ended, and when it had started; 0 if none was seen. */
    val callEndedAt: Long = 0,
    val lastCallSince: Long = 0,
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
    const val LONG_CALL_MS = 15 * 60_000L
    const val AFTER_CALL_MS = 10 * 60_000L

    fun reasons(s: Signals): List<Reason> = buildList {
        if (s.coolOffUntil > s.now) add(Reason.CoolingOff(s.coolOffUntil))
        when {
            s.inCall -> add(if (s.callSince > 0 && s.now - s.callSince >= LONG_CALL_MS) Reason.LongCall(s.callSince) else Reason.Call)
            s.simulatedCallUntil > s.now -> add(Reason.SimulatedCall)
            s.callEndedAt > 0 && s.now - s.callEndedAt in 0..AFTER_CALL_MS -> add(Reason.RecentCall(s.callEndedAt, s.lastCallSince))
        }
        s.remoteAccessLastUsed.filterValues { s.now - it in 0..REMOTE_WINDOW_MS }.keys.sorted()
            .forEach { add(Reason.RemoteAccess(it)) }
        if (s.chat != null && s.now - s.chatAt in 0..CHAT_WINDOW_MS) add(s.chat)
    }

    /** Reasons that are only about a call: during it, a long one, or one that just ended. */
    fun callOnly(reasons: List<Reason>): Boolean =
        reasons.isNotEmpty() && reasons.all { it == Reason.Call || it == Reason.SimulatedCall || it is Reason.LongCall || it is Reason.RecentCall }

    /**
     * A call with nothing else pointing to a scam: during it, or in the minutes after it. Whoever
     * is calling, even a saved contact (a scammer can be saved under any name), Rede still asks.
     * But "Continue" works straight away. A scam message, a remote-control app or a long call
     * (going on, or just ended) makes it a full pause.
     */
    fun isLight(reasons: List<Reason>): Boolean =
        callOnly(reasons) && reasons.none { it is Reason.LongCall || (it is Reason.RecentCall && it.long) }

    /**
     * How much of a call the person has said is fine: 0 nothing, 1 the light check, 2 the full
     * pause a long call brings, during it or just after. A call that needs more than they've
     * passed is asked about again.
     */
    fun callLevel(reasons: List<Reason>): Int =
        if (reasons.any { it is Reason.LongCall || (it is Reason.RecentCall && it.long) }) 2 else 1

    /**
     * What a "Continue" covers. Each warning sign has its own kind, so a pass given for a call
     * doesn't cover a scam message that lands a minute later, and a pass for one message doesn't
     * cover the next. A long call and the minutes after a call are new kinds too.
     */
    fun kind(r: Reason): String = when (r) {
        Reason.Call, Reason.SimulatedCall -> "call"
        is Reason.LongCall -> "longcall"
        is Reason.RecentCall -> "aftercall"
        is Reason.RemoteAccess -> "remote:${r.app}"
        is Reason.Chat -> "chat:${r.quote}"
        is Reason.CoolingOff -> "cooloff"
    }

    fun kinds(reasons: List<Reason>): Set<String> = reasons.mapTo(sortedSetOf(), ::kind)

    /**
     * Warn when a wallet comes to the front and there's a reason, unless the person already chose to
     * continue to this wallet in the last few minutes for these same signs, or already said this
     * call is fine and nothing else has turned up since. Any new sign brings the warning back. A
     * long call is asked about once more, as a full pause, then left alone. A running cool-off
     * can't be skipped either way.
     */
    fun shouldWarn(reasons: List<Reason>, passUntil: Long, now: Long, callPass: Int = 0, passed: Set<String> = emptySet()): Boolean {
        if (reasons.isEmpty()) return false
        if (reasons.any { it is Reason.CoolingOff }) return true
        if (callOnly(reasons) && callPass >= callLevel(reasons)) return false
        return passUntil <= now || !passed.containsAll(kinds(reasons))
    }

    /**
     * "Continue to my wallet" works at once on a light check, after 10 seconds on a full pause,
     * never while cooling off. A pause for signs the person already read and passed (the same
     * message, later in its hour) opens at once too: the wait is for reading, not a penalty.
     */
    fun continueAllowedAt(reasons: List<Reason>, shownAt: Long, seenBefore: Boolean = false): Long? = when {
        reasons.any { it is Reason.CoolingOff } -> null
        isLight(reasons) || seenBefore -> shownAt
        else -> shownAt + 10_000
    }
}
