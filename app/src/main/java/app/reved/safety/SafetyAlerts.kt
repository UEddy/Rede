package app.reved.safety

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import app.reved.BuildConfig
import app.reved.MainActivity
import app.reved.R
import app.reved.guard.GuardService
import app.reved.guard.GuardStore
import app.reved.guard.ProtectionLog
import app.reved.guard.WeekSummary
import app.reved.net.AlertsFeed
import app.reved.net.RevedApi
import app.reved.net.SafetyAlert

/**
 * Breach alerts and the weekly summary, both delivered as notifications. A breach notifies when
 * it touches an app on this phone, or when it's a big one on Solana; the rest wait on the Breach
 * alerts screen.
 */
object SafetyAlerts {
    fun installed(pm: PackageManager, pkg: String) = runCatching { pm.getPackageInfo(pkg, 0) }.isSuccess

    fun markOnPhone(feed: AlertsFeed, pm: PackageManager) =
        feed.copy(alerts = feed.alerts.map { a -> a.copy(onPhone = a.packages.any { installed(pm, it) }) })

    /** Called by the guard every half hour. The server reads the news every 15 minutes. */
    suspend fun checkForNew(context: Context) {
        val store = GuardStore(context)
        val log = ProtectionLog(context)
        val feed = runCatching { RevedApi { store.apiBase ?: BuildConfig.API_BASE }.alerts() }.getOrNull() ?: return
        val marked = markOnPhone(feed, context.packageManager)
        val seen = log.seenAlerts
        // On the first run, everything already out counts as seen: only news notifies.
        if (seen.isEmpty()) {
            log.seenAlerts = marked.alerts.map { it.id }.toSet() + "init"
            return
        }
        toNotify(marked.alerts, seen).forEach { a ->
            notify(context, a.id.hashCode(), "${a.who}: what to do", a.title + ". " + (a.steps.firstOrNull() ?: ""), alerts = true)
        }
        log.seenAlerts = seen + marked.alerts.map { it.id }
    }

    /**
     * New alerts worth a notification: one that hit an app on this phone, or a big one on Solana
     * (a hand-written alert, or headlines naming $1 million or more lost). A small exploit at a
     * protocol most people never used waits on the Breach alerts screen. At most three at once,
     * the ones on this phone first, so a busy news day doesn't bury the one that matters.
     */
    fun toNotify(alerts: List<SafetyAlert>, seen: Set<String>): List<SafetyAlert> =
        alerts.filter { it.id !in seen && (it.onPhone || it.solana && (!it.fromNews || (it.lossUsd ?: 0.0) >= BIG_LOSS_USD)) }
            .sortedByDescending { it.onPhone }.take(3)

    /** A Solana incident this big notifies every phone. */
    const val BIG_LOSS_USD = 1_000_000.0

    /** Once a week, what Rede did. Skipped when nothing happened at all. */
    fun weeklyIfDue(context: Context, now: Long = System.currentTimeMillis()) {
        val log = ProtectionLog(context)
        if (log.lastWeekly == 0L) {
            log.lastWeekly = now
            return
        }
        if (now - log.lastWeekly < WeekSummary.WEEK_MS) return
        log.lastWeekly = now
        val week = log.week(now)
        if (week.checked + week.caught + week.paused == 0) return
        notify(context, WEEKLY_ID, week.headline, week.lines.joinToString(" · "))
    }

    private fun notify(context: Context, id: Int, title: String, text: String, alerts: Boolean = false) {
        GuardService.createChannels(context)
        val open = PendingIntent.getActivity(
            context, id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .apply { if (alerts) putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_ALERTS) },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(context, GuardService.CHANNEL_NEWS)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    private const val WEEKLY_ID = 300
}
