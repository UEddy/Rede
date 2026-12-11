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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * For the trusted person: when someone who named you starts a withdrawal from their vault, your
 * phone tells you, without them having to send anything. It asks the reved API which vaults your
 * reved key guards and whether a withdrawal is waiting on one.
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
        for ((key, standIn) in keys) {
            if (!key.exists) continue
            for (vault in api.guarding(key.address, key::sign)) {
                for (w in vault.waiting) {
                    val id = "${vault.multisig}:${w.index}"
                    if (seen.contains(id)) continue
                    seen.edit().putLong(id, System.currentTimeMillis()).apply()
                    notify(context, vault.multisig, w, standIn, NOTIFY_BASE + (id.hashCode() and 0xFF))
                }
            }
        }
    }

    /** Whether there's a key on this phone that could be someone's trusted person. */
    fun anyKey(context: Context) = DeviceKey.mine(context).exists || DeviceKey.demoTrusted(context).exists

    private fun notify(context: Context, multisig: String, w: Withdrawal, standIn: Boolean, id: Int) {
        GuardService.createChannels(context)
        val amount = w.lamports?.let { String.format(Locale.US, "%.3f SOL", it / 1e9).replace(Regex("""\.?0+ SOL$"""), " SOL") } ?: "SOL"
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
            "$what a vault you guard.$change If they might be under pressure, open reved and cancel it before the wait ends."
        }
        val n = NotificationCompat.Builder(context, GuardService.CHANNEL_WARNING)
            .setSmallIcon(R.drawable.ic_guard)
            .setContentTitle(if (w.isTransfer) "A withdrawal is waiting" else "A change to a vault is waiting")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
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
