package app.reved.guard

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.reved.MainActivity
import app.reved.R
import app.reved.check.PictureWatcher
import app.reved.safety.SafetyAlerts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import app.reved.vault.GuardianWatch

/**
 * Watches for a wallet coming to the front while someone may be pushing you (a call, a
 * remote-control app, a pushy chat), and puts the warning over it. It checks the open app only
 * while the screen is on, and follows calls always.
 */
class GuardService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var store: GuardStore
    private lateinit var signals: GuardSignals
    private var wallets: Map<String, String> = emptyMap()
    private var walletsAt = 0L
    private var lastShownAt = 0L
    private lateinit var pictures: PictureWatcher

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        store = GuardStore(this)
        signals = GuardSignals(this, store)
        createChannels(this)
        ServiceCompat.startForeground(
            this, ONGOING_ID, ongoing(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        // New screenshots and saved chat pictures, read on the phone, if the person allowed photos.
        pictures = PictureWatcher(this, scope).also { it.start() }
        val foreground = GuardSignals.Foreground(getSystemService(UsageStatsManager::class.java))
        val power = getSystemService(PowerManager::class.java)
        scope.launch {
            // Look often only while something is pushing you. With no call, remote-control app or
            // pushy chat, nothing can trigger a warning, so the loop skips the app check and slows down.
            while (isActive) {
                // Calls are followed with the screen off too (it goes dark against your ear), so a
                // call's start and end are known when you look at the phone again.
                runCatching { signals.noteCall() }
                val watching = power.isInteractive && GuardSignals.hasUsageAccess(this@GuardService) &&
                    runCatching { tick(foreground) }.getOrDefault(false)
                delay(if (watching) 700 else 2_000)
            }
        }
        // For a trusted person: a withdrawal waiting on a vault this phone guards, within about a minute.
        scope.launch {
            while (isActive) {
                if (GuardianWatch.due(this@GuardService)) runCatching { GuardianWatch.check(this@GuardService) }
                delay(60_000)
            }
        }
        // Breach alerts every half hour, and the weekly summary when it's due.
        scope.launch {
            while (isActive) {
                runCatching { SafetyAlerts.checkForNew(this@GuardService) }
                runCatching { SafetyAlerts.weeklyIfDue(this@GuardService) }
                delay(30 * 60_000L)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!store.enabled) stopSelf()
        // Photo access may have just been allowed; starting twice only re-registers.
        pictures.stop(); pictures.start()
        return START_STICKY
    }

    override fun onDestroy() {
        pictures.stop()
        scope.cancel()
        super.onDestroy()
    }

    /** Returns whether there's a reason to watch closely right now. */
    private fun tick(foreground: GuardSignals.Foreground): Boolean {
        val now = System.currentTimeMillis()
        val reasons = GuardRules.reasons(signals.current(now))
        if (reasons.isEmpty()) return false
        if (now - walletsAt > 60_000) {
            wallets = Packages.wallets(packageManager, packageName)
            walletsAt = now
        }
        val wallet = foreground.poll(now)?.let { wallets[it] } ?: return true
        if (now - lastShownAt < 4_000) return true
        if (store.selfRequestUntil > now) return true
        if (!GuardRules.shouldWarn(reasons, store.passUntil(wallet), now, store.callPass, store.passedKinds)) return true
        lastShownAt = now
        showWarning(this, wallet)
        return true
    }

    private fun ongoing(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_GUARD)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle("Rede is watching your back")
            .setContentText("It steps in if your wallet opens while someone may be pushing you.")
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }

    companion object {
        private const val ONGOING_ID = 1
        private const val WARNING_ID = 2
        const val CHANNEL_GUARD = "guard"
        const val CHANNEL_WARNING = "warnings"
        const val CHANNEL_NEWS = "news"

        fun start(context: Context) {
            GuardStore(context).enabled = true
            ContextCompat.startForegroundService(context, Intent(context, GuardService::class.java))
        }

        fun stop(context: Context) {
            GuardStore(context).enabled = false
            context.stopService(Intent(context, GuardService::class.java))
        }

        fun createChannels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_GUARD, "Guard running", NotificationManager.IMPORTANCE_MIN))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_WARNING, "Warnings", NotificationManager.IMPORTANCE_HIGH))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_NEWS, "Breach alerts and weekly summary", NotificationManager.IMPORTANCE_DEFAULT))
        }

        /**
         * Puts the warning over the wallet. "Display over other apps" lets Rede open it from the
         * background; without it, a heads-up notification opens it instead.
         */
        fun showWarning(context: Context, wallet: String, preview: Boolean = false) {
            if (!preview) ProtectionLog(context).add(ProtectionEvent.Warning)
            val intent = Intent(context, WarningActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(WarningActivity.EXTRA_WALLET, wallet)
                .putExtra(WarningActivity.EXTRA_PREVIEW, preview)
            if (GuardSignals.hasOverlay(context) || preview) {
                context.startActivity(intent)
                return
            }
            val pending = PendingIntent.getActivity(context, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(context, CHANNEL_WARNING)
                .setSmallIcon(R.drawable.ic_guard)
                .setContentTitle("Pause before you send anything")
                .setContentText("You opened $wallet while someone may be pushing you. Tap to see why.")
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_ALARM)
                .setContentIntent(pending)
                .setFullScreenIntent(pending, true)
                .setAutoCancel(true)
                .build()
            runCatching { context.getSystemService(NotificationManager::class.java).notify(WARNING_ID, n) }
        }
    }
}
