package app.reved.guard

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat

/** Reads the phone's state for [GuardRules]. Nothing it reads leaves the phone. */
class GuardSignals(private val context: Context, private val store: GuardStore = GuardStore(context)) {
    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)

    /**
     * A phone call, or a voice call in WhatsApp, Telegram, Discord and the like (they switch audio
     * to communication mode). Discord voice counts on purpose: fake "support" agents call there. A
     * phone that is only ringing, or a call being screened, doesn't count: nobody is talking yet.
     */
    fun inCall(): Boolean {
        val mode = audio.mode
        if (mode == AudioManager.MODE_RINGTONE) return false
        if (Build.VERSION.SDK_INT >= 30 && mode == AudioManager.MODE_CALL_SCREENING) return false
        if (mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION) return true
        if (Build.VERSION.SDK_INT >= 33 && (mode == AudioManager.MODE_CALL_REDIRECT || mode == AudioManager.MODE_COMMUNICATION_REDIRECT)) return true
        if (hasPhonePermission(context)) {
            return runCatching { context.getSystemService(TelecomManager::class.java).isInCall }.getOrDefault(false)
        }
        return false
    }

    private var remoteAt = 0L
    private var remote: Map<String, Long> = emptyMap()

    /** The usage-stats query is the costly part of a tick, so it runs at most every five seconds. */
    private fun remoteCached(now: Long): Map<String, Long> {
        if (now - remoteAt !in 0 until 5_000) {
            remote = remoteAccessLastUsed(now)
            remoteAt = now
        }
        return remote
    }

    /** When each installed remote-control app was last in front, within the warning window. */
    fun remoteAccessLastUsed(now: Long): Map<String, Long> {
        val seen = store.remoteSeen()
        if (!hasUsageAccess(context)) return seen
        val stats = usage.queryAndAggregateUsageStats(now - GuardRules.REMOTE_WINDOW_MS, now)
        val used = Packages.REMOTE_ACCESS.mapNotNull { (pkg, name) ->
            stats[pkg]?.lastTimeUsed?.takeIf { it > 0 }?.let { name to it }
        }.toMap()
        return (used.keys + seen.keys).associateWith { maxOf(used[it] ?: 0, seen[it] ?: 0) }
    }

    /** When this object last saw a call going on. Only the guard service's long-lived copy fills it in. */
    private var callSeenAt = 0L

    /**
     * Notes when a call starts and ends. Writes only on those changes. If the guard couldn't look
     * for [CALL_GAP_MS] (the phone slept), a call it hasn't seen in that time is taken to have
     * ended, and one going on now is a new call: back-to-back calls don't merge into one long one.
     */
    private fun callSince(inCall: Boolean, now: Long): Long {
        var since = store.callSince
        val missed = callSeenAt != 0L && now - callSeenAt > CALL_GAP_MS
        if (since != 0L && (!inCall || missed)) {
            store.lastCallSince = since
            store.callEndedAt = if (missed) callSeenAt else now
            store.callSince = 0
            since = 0
        }
        if (inCall) {
            if (since == 0L) since = now.also { store.callSince = it }
            callSeenAt = now
        }
        return since
    }

    /** Updates when the current call started and the last one ended. Cheap: one audio-mode read. */
    fun noteCall(now: Long = System.currentTimeMillis()) {
        callSince(inCall(), now)
    }

    fun current(now: Long = System.currentTimeMillis()): Signals {
        val call = inCall()
        return Signals(
            now = now,
            inCall = call,
            callSince = callSince(call, now),
            callEndedAt = store.callEndedAt,
            lastCallSince = store.lastCallSince,
            simulatedCallUntil = store.simulatedCallUntil,
            remoteAccessLastUsed = remoteCached(now),
            chat = store.chatReason(),
            chatAt = store.chatAt,
            coolOffUntil = store.coolOffUntil,
        )
    }

    /** Follows which app is in front, from usage events since the last call. */
    class Foreground(private val usage: UsageStatsManager) {
        private var since = System.currentTimeMillis() - 60_000
        var current: String? = null
            private set

        fun poll(now: Long = System.currentTimeMillis()): String? {
            val events = usage.queryEvents(since, now)
            val e = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) current = e.packageName
                since = maxOf(since, e.timeStamp + 1)
            }
            return current
        }
    }

    companion object {
        // Long enough that a phone asleep for a few minutes mid-call keeps one call, not two.
        const val CALL_GAP_MS = 5 * 60_000L

        fun hasUsageAccess(context: Context): Boolean {
            val ops = context.getSystemService(AppOpsManager::class.java)
            val mode = if (Build.VERSION.SDK_INT >= 29) {
                ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            } else {
                @Suppress("DEPRECATION")
                ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            }
            return mode == AppOpsManager.MODE_ALLOWED
        }

        fun hasOverlay(context: Context) = Settings.canDrawOverlays(context)

        fun hasPhonePermission(context: Context) =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

        fun hasNotifications(context: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
}
