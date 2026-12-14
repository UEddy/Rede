package app.reved.vault

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import app.reved.BuildConfig
import app.reved.MainActivity
import app.reved.R
import app.reved.guard.GuardService
import app.reved.guard.GuardStore
import app.reved.net.RevedApi
import app.reved.net.Withdrawal
import app.reved.ui.components.formatMoney
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * For the trusted person: when someone who named you starts a withdrawal from their vault, your
 * phone tells you, without them having to send anything. It asks the Rede API which vaults your
 * Rede key guards and whether a withdrawal is waiting on one.
 */
object GuardianWatch {
    private const val JOB_ID = 4_201
    private const val NOTIFY_BASE = 500

    /** Checks now; quiet unless there's a withdrawal this phone hasn't told you about yet. */
    suspend fun check(context: Context) {
        val store = GuardStore(context)
        val api = RevedApi { store.apiBase ?: BuildConfig.API_BASE }
        val seen = context.getSharedPreferences("guardian_seen", Context.MODE_PRIVATE)
        // Your own key, and the stand-in trusted person a solo try-out puts on this phone.
        val keys = listOf(DeviceKey.mine(context) to false, DeviceKey.demoTrusted(context) to true)
        var guards = false
        for ((key, standIn) in keys) {
            if (!key.exists) continue
            val vaults = api.guarding(key.address, GuardStore(context).currency ?: "usd", key::sign)
            guards = guards || vaults.isNotEmpty()
            for (vault in vaults) {
                for (w in vault.waiting) {
                    val id = "${vault.multisig}:${w.index}"
                    if (seen.contains(id)) continue
                    seen.edit().putLong(id, System.currentTimeMillis()).apply()
                    notify(context, vault.multisig, w, standIn, NOTIFY_BASE + (id.hashCode() and 0xFF), vault.solPrice, vault.currency)
                }
            }
        }
        seen.edit().putBoolean(GUARDS, guards).putLong(CHECKED_AT, System.currentTimeMillis()).apply()
    }

    /**
     * Whether the guard's loop should ask now. A phone that guards a vault asks every minute; one
     * that guards none (most phones) asks every half hour, in case someone names it, or every
     * minute for a day after its key was shared. Opening Rede also asks at once.
     */
    fun due(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (!anyKey(context)) return false
        val p = context.getSharedPreferences("guardian_seen", Context.MODE_PRIVATE)
        return p.getBoolean(GUARDS, false) || now - p.getLong(SHARED_AT, 0) < SHARED_MS ||
            now - p.getLong(CHECKED_AT, 0) >= IDLE_MS
    }

    /** The key was just sent to someone: they'll likely name this phone soon, so ask every minute for a day. */
    fun shared(context: Context, now: Long = System.currentTimeMillis()) =
        context.getSharedPreferences("guardian_seen", Context.MODE_PRIVATE).edit().putLong(SHARED_AT, now).apply()

    /** "0.8 SOL (about $152)": the amount, and what it's worth at CoinGecko's price when known. */
    internal fun alertAmount(lamports: Long?, solPrice: Double?, currency: String): String {
        val sol = lamports?.let { String.format(Locale.US, "%.3f SOL", it / 1e9).replace(Regex("""\.?0+ SOL$"""), " SOL") } ?: return "SOL"
        val worth = solPrice?.takeIf { it > 0 }?.let { formatMoney(lamports / 1e9 * it, currency) } ?: return sol
        return "$sol (about $worth)"
    }

    private const val GUARDS = "~guards"
    private const val CHECKED_AT = "~checkedAt"
    private const val IDLE_MS = 30 * 60_000L
    private const val SHARED_AT = "~sharedAt"
    private const val SHARED_MS = 24 * 3_600_000L

    /** Whether there's a key on this phone that could be someone's trusted person. */
    fun anyKey(context: Context) = DeviceKey.mine(context).exists || DeviceKey.demoTrusted(context).exists

    private fun notify(context: Context, multisig: String, w: Withdrawal, standIn: Boolean, id: Int, solPrice: Double? = null, currency: String = "usd") {
        GuardService.createChannels(context)
        val amount = alertAmount(w.lamports, solPrice, currency)
        val open = PendingIntent.getActivity(
            context, id,
            Intent(Intent.ACTION_VIEW, Uri.parse("reved://vault?m=$multisig"), context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // A settings change (dropping the trusted person, shortening the wait) is what a scammer
        // would ask for next, so it gets the same alert as a withdrawal.
        val what = if (w.isTransfer) "$amount is set to leave" else "A change is waiting on"
        val change = if (w.isTransfer) "" else " It would ${w.change ?: "change the vault's settings"}."
        val text = if (standIn) {
            "$what your vault.$change This is the alert your trusted person's phone gets, without you sending anything. They can cancel it before the wait ends."
        } else {
            "$what a vault you guard.$change If they might be under pressure, open Rede and cancel it before the wait ends."
        }
        val n = NotificationCompat.Builder(context, GuardService.CHANNEL_WARNING)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle(if (w.isTransfer) "A withdrawal is waiting" else "A change to a vault is waiting")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            // The amount's value comes from CoinGecko's price.
            .apply { if (w.isTransfer && solPrice != null && solPrice > 0) setSubText("Data provided by CoinGecko") }
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(id, n) }
    }

    /** Asks Android to run [check] about every 15 minutes while there's a network. Safe to call often. */
    fun schedule(context: Context) {
        if (!anyKey(context)) return
        val js = context.getSystemService(JobScheduler::class.java) ?: return
        if (js.getPendingJob(JOB_ID) != null) return
        js.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, Job::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPeriodic(15 * 60_000L)
                .setPersisted(true)
                .build(),
        )
    }

    class Job : JobService() {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        override fun onStartJob(params: JobParameters): Boolean {
            scope.launch {
                runCatching { check(this@Job) }
                jobFinished(params, false)
            }
            return true
        }

        override fun onStopJob(params: JobParameters) = true
    }
}
