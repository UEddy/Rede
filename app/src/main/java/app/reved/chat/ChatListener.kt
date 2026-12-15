package app.reved.chat

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import app.reved.guard.GuardStore
import app.reved.guard.ProtectionEvent
import app.reved.guard.ProtectionLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import app.reved.guard.Packages

/**
 * Reads notifications from chat and email apps only, runs [PressureRules] on the phone, and keeps the
 * latest match for an hour so opening a wallet shows the warning. [ChatScanner] checks links and
 * quoted profits automatically; only a link's site, a Solana address, or a coin with the price
 * and date someone quoted leaves the phone, never the message.
 *
 * It also notices a remote-control app posting its "session active" notification.
 */
class ChatListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val store = GuardStore(this)
        Packages.REMOTE_ACCESS[sbn.packageName]?.let { app ->
            if (sbn.isOngoing) store.recordRemote(app, System.currentTimeMillis())
            return
        }
        val app = CHAT_APPS[sbn.packageName] ?: return
        val n = sbn.notification
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val text = latestText(n.extras) ?: return
        val now = System.currentTimeMillis()
        // Apps re-post a chat's notification as it grows; the same message is judged once.
        val seen = getSharedPreferences("chat_seen", MODE_PRIVATE)
        val id = (app + text).hashCode()
        if (seen.getInt("last", 0) == id && now - seen.getLong("at", 0) < 10 * 60_000) return
        seen.edit().putInt("last", id).putLong("at", now).apply()

        judge(this, store, app, conversationOf(n.extras), text, now)
        // Links and quoted profits are checked automatically, whether or not the message is pushy.
        if (store.enabled) scope.launch { ChatScanner.scan(this@ChatListener, app, text) }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /** Who the chat is with, or the group's name: only hashed, to keep each conversation's cues apart. */
    private fun conversationOf(extras: Bundle): String =
        extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
            ?: ""

    private fun latestText(extras: Bundle): String? {
        // Chat apps use MessagingStyle; the newest message is last.
        val messages = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, android.os.Parcelable::class.java)
        } else {
            @Suppress("DEPRECATION") extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }
        val last = messages?.lastOrNull() as? Bundle
        return last?.getCharSequence("text")?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
    }

    companion object {
        /** The only apps whose notifications Rede reads: chat and email. */
        val CHAT_APPS = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "org.telegram.messenger" to "Telegram",
            "org.thoughtcrime.securesms" to "Signal",
            "com.facebook.orca" to "Messenger",
            "com.instagram.android" to "Instagram",
            "com.twitter.android" to "X",
            "com.discord" to "Discord",
            "com.google.android.apps.messaging" to "Messages",
            "com.samsung.android.messaging" to "Messages",
            // Email: the notification carries the subject and the first lines, which is where the
            // fake "account frozen" notices and their links usually are.
            "com.google.android.gm" to "Gmail",
            "com.microsoft.office.outlook" to "Outlook",
            "com.samsung.android.email.provider" to "Samsung Email",
            "com.yahoo.mobile.client.android.mail" to "Yahoo Mail",
            "ch.protonmail.android" to "Proton Mail",
        )

        /**
         * One message that is a scam on its own, or the latest piece of a slow one: warns at once.
         * Returns whether it warned.
         */
        fun judge(context: Context, store: GuardStore, app: String, conversation: String, text: String, now: Long): Boolean {
            val match = PressureRules.check(text)
            val playbook = ChatMemory(context).observe(app, conversation, PressureRules.cues(text), now)
            if (match != null) {
                val kind = match.kinds.first()
                ChatScanner.warn(context, store, app, "$app message", text, match.target ?: match.quote, kind.label,
                    "This message ${kind.label}.", now)
            } else if (playbook != null) {
                ChatScanner.warn(context, store, app, "$app chat", text, PressureRules.target(text) ?: PressureRules.quote(text), playbook.reason,
                    "Over time this chat has added up: ${playbook.label}.", now)
            } else {
                return false
            }
            ProtectionLog(context).add(ProtectionEvent.PushyMessage)
            return true
        }

        fun enabled(context: Context) = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

        fun component(context: Context) = ComponentName(context, ChatListener::class.java)
    }
}
