package app.reved.guard

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Turns the guard back on after a restart or an app update, if it was on before. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (GuardStore(context).enabled) runCatching { GuardService.start(context) }
    }
}
