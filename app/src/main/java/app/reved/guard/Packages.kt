package app.reved.guard

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/** Apps reved watches for (wallets) and warns about (remote control). All also listed in <queries>. */
object Packages {
    /** Wallets and exchange apps that hold crypto. Any app that answers Mobile Wallet Adapter counts too. */
    val WALLETS = mapOf(
        "app.phantom" to "Phantom",
        "com.solflare.mobile" to "Solflare",
        "app.backpack.mobile" to "Backpack",
        "com.wallet.crypto.trustapp" to "Trust Wallet",
        "io.metamask" to "MetaMask",
        "org.toshi" to "Coinbase Wallet",
        "com.coinbase.android" to "Coinbase",
        "exodusmovement.exodus" to "Exodus",
        "com.binance.dev" to "Binance",
        "com.okinc.okex.gp" to "OKX",
        "com.bybit.app" to "Bybit",
    )

    /**
     * Exchanges and multi-chain wallets: the value reved shows is the Solana wallet you signed in
     * with, not what's in these, so the warning says so.
     */
    val NOT_THE_SIGNED_IN_WALLET = setOf("Trust Wallet", "MetaMask", "Coinbase Wallet", "Coinbase", "Exodus", "Binance", "OKX", "Bybit")

    /** Apps that let someone else see and control this phone, which phone scammers ask people to install. */
    val REMOTE_ACCESS = mapOf(
        "com.anydesk.anydeskandroid" to "AnyDesk",
        "com.teamviewer.quicksupport.market" to "TeamViewer QuickSupport",
        "com.teamviewer.host.market" to "TeamViewer Host",
        "com.carriez.flutter_hbb" to "RustDesk",
        "com.sand.airdroid" to "AirDroid",
    )

    fun installed(pm: PackageManager, pkg: String) =
        runCatching { pm.getPackageInfo(pkg, 0); true }.getOrDefault(false)

    /** Installed wallets: the known list plus every app that answers solana-wallet: links. */
    fun wallets(pm: PackageManager, self: String): Map<String, String> {
        val mwa = Intent(Intent.ACTION_VIEW, Uri.parse("solana-wallet:/v1/associate/local"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val dynamic = pm.queryIntentActivities(mwa, 0).map { it.activityInfo.packageName }
            .filter { it != self }
            .associateWith { pkg ->
                WALLETS[pkg] ?: runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
            }
        return WALLETS.filterKeys { installed(pm, it) } + dynamic
    }

    fun remoteAccess(pm: PackageManager): Map<String, String> = REMOTE_ACCESS.filterKeys { installed(pm, it) }
}
