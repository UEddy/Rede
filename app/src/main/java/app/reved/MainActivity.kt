package app.reved

import app.reved.ui.components.Settle
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.core.tween
import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.viewModels
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.reved.ui.components.NavItem
import app.reved.ui.components.PillNav
import app.reved.ui.components.NavScrim
import app.reved.ui.components.TopScrim
import app.reved.consent.Consent
import app.reved.ui.screens.AgreeScreen
import app.reved.ui.screens.AlertsScreen
import app.reved.ui.screens.CheckMode
import app.reved.ui.screens.CheckScreen
import app.reved.ui.screens.GuardScreen
import app.reved.ui.screens.HomeScreen
import app.reved.ui.screens.VaultScreen
import app.reved.ui.screens.WelcomeScreen
import app.reved.ui.screens.YouScreen
import app.reved.ui.theme.RevedTheme
import app.reved.vault.GuardianWatch
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    /** A tab another screen asked for (the warning's "Check what they sent me"). */
    private val tabRequest = mutableStateOf<Int?>(null)

    override fun onResume() {
        super.onResume()
        vm.refreshGuard()
        GuardianWatch.schedule(this)
        lifecycleScope.launch(Dispatchers.IO) { runCatching { GuardianWatch.check(applicationContext) } }
    }

    private fun handle(intent: Intent?) {
        if (intent?.action == Intent.ACTION_SEND) {
            shared(intent)
            return
        }
        val data = intent?.data
        // A friend's "please cancel" link: open their vault as their trusted person.
        if (data?.scheme == "reved" && data.host == "vault") {
            data.getQueryParameter("m")?.let { vm.openGuarded(it) }
            if (!vm.state.value.signedIn) vm.browseAsGuest()
            tabRequest.value = TAB_VAULT
            return
        }
        data?.let { vm.onWalletLink(this, it) }
        if (intent?.getIntExtra(EXTRA_TAB, -1) == TAB_ALERTS) {
            if (!vm.state.value.signedIn) vm.browseAsGuest()
            vm.loadAlerts()
            tabRequest.value = TAB_ALERTS
            return
        }
        if (intent?.getIntExtra(EXTRA_TAB, -1) == TAB_CHECK) {
            if (!vm.state.value.signedIn) vm.browseAsGuest()
            tabRequest.value = TAB_CHECK
            // From a chat alert: the link or message Rede already checked in the background.
            val check = intent.getStringExtra(EXTRA_CHECK)
            if (check != null) vm.checkShared(check) else vm.checkFromChat()
        }
    }

    /** Something shared to Rede from another app: a screenshot, a link or a message. */
    private fun shared(intent: Intent) {
        if (!vm.state.value.signedIn) vm.browseAsGuest()
        tabRequest.value = TAB_CHECK
        val image = if (intent.type?.startsWith("image/") == true) {
            if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } else {
            null
        }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        when {
            image != null -> {
                vm.showScreenshotMode()
                vm.checkScreenshot(image)
            }
            !text.isNullOrBlank() -> vm.checkShared(text)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A wallet reply can arrive as the launch intent if Android stopped Rede while the wallet was open.
        if (savedInstanceState == null) handle(intent)
        enableEdgeToEdge()
        setContent {
            RevedTheme {
                val vm: MainViewModel = viewModel()
                val state by vm.state.collectAsStateWithLifecycle()
                var agreed by remember { mutableStateOf(Consent.agreed(this@MainActivity)) }
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                ) {
                    if (!agreed) {
                        AgreeScreen {
                            Consent.agree(this@MainActivity)
                            agreed = true
                        }
                    } else if (!state.guest && (state.address == null || !state.signedIn)) {
                        WelcomeScreen(state.busy, state.message, onGuest = vm::browseAsGuest) { vm.signIn(this@MainActivity) }
                    } else {
                        RevedApp(state, vm)
                    }
                }
                SeekerConnectDialogs(vm.dialogs)
            }
        }
    }

    @Composable
    private fun RevedApp(state: AppState, vm: MainViewModel) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var mode by rememberSaveable { mutableStateOf(CheckMode.Site) }
        var guardOpen by rememberSaveable { mutableStateOf(false) }
        var alertsOpen by rememberSaveable { mutableStateOf(false) }
        val requested = tabRequest.value
        LaunchedEffect(requested) {
            if (requested != null) {
                tab = requested
                guardOpen = false
                alertsOpen = requested == TAB_ALERTS
                if (requested == TAB_ALERTS) tab = 0
                tabRequest.value = null
            }
        }
        LaunchedEffect(state.checkPrefill) {
            state.checkPrefill?.let { mode = it.mode }
        }
        BackHandler(enabled = tab != 0 || guardOpen || alertsOpen) {
            when {
                guardOpen -> guardOpen = false
                alertsOpen -> alertsOpen = false
                else -> tab = 0
            }
        }

        val insets = WindowInsets.safeDrawing.asPaddingValues()
        val dir = LocalLayoutDirection.current
        val padding = PaddingValues(
            start = insets.calculateStartPadding(dir),
            end = insets.calculateEndPadding(dir),
            top = insets.calculateTopPadding() + 8.dp,
            bottom = insets.calculateBottomPadding() + 116.dp,
        )

        Box(Modifier.fillMaxSize()) {
            AnimatedContent(
                tab,
                transitionSpec = {
                    // A short slide toward the tab you picked, so switching has a direction.
                    val dir = if (targetState > initialState) 1 else -1
                    (fadeIn(tween(260, delayMillis = 60)) + slideInHorizontally(tween(320, easing = Settle)) { it / 12 * dir }) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally(tween(220, easing = Settle)) { -it / 16 * dir })
                },
                label = "tab",
            ) { t ->
                when (t) {
                    0 -> if (alertsOpen) {
                        AlertsScreen(state.alerts, padding, onBack = { alertsOpen = false })
                    } else if (guardOpen) {
                        GuardScreen(
                            state.guard, padding,
                            onBack = { guardOpen = false },
                            onSwitch = vm::setGuard,
                            onTrusted = vm::setTrusted,
                            onSimulateCall = vm::simulateCall,
                            onPreview = { vm.previewWarning(this@MainActivity) },
                            onPermissionResult = vm::refreshGuard,
                            onSampleChat = vm::trySampleChat,
                            slowDemo = state.slowDemo,
                            onSlowChat = vm::trySlowChat,
                            onClearChat = vm::clearChat,
                        )
                    } else {
                        HomeScreen(state, padding, onRefresh = vm::refreshWallet, onCheck = { mode = it; tab = 1 }, onSignIn = vm::leaveGuest, onGuard = { guardOpen = true }, onAlerts = { alertsOpen = true; vm.loadAlerts() })
                    }
                    1 -> CheckScreen(state, mode, padding, onMode = { mode = it }, onCheckSite = vm::checkPlatform,
                        onScreenshot = vm::checkScreenshot, onSampleScreenshot = vm::checkSampleScreenshot,
                        onTurnOnAuto = { guardOpen = true; tab = 0 }, onClear = vm::clearChecks, onReport = vm::report)
                    2 -> VaultScreen(
                        state, padding,
                        onCreate = { key, revedKey, wait -> vm.createVault(this@MainActivity, key, revedKey, wait) },
                        onDeposit = { vm.deposit(this@MainActivity, it) },
                        onWithdraw = { amount, to -> vm.startWithdrawal(this@MainActivity, amount, to) },
                        onSend = { vm.sendWithdrawal(this@MainActivity, it) },
                        onTryEarly = { vm.trySendEarly(it) },
                        onCancel = { index, asTrusted -> vm.cancelWithdrawal(this@MainActivity, index, asTrusted) },
                        onCancelGuarded = vm::cancelGuarded,
                        onRefresh = vm::refreshVault,
                        onDismissMessage = vm::dismissVaultMessage,
                    )
                    else -> YouScreen(state, padding, onCurrency = vm::setCurrency, onApiBase = vm::setApiBase, onSignOut = { vm.disconnect(); vm.leaveGuest() })
                }
            }
            NavScrim(Modifier.align(Alignment.BottomCenter))
            TopScrim(Modifier.align(Alignment.TopCenter))
            PillNav(
                items = listOf(
                    NavItem("Home", Icons.Rounded.Home),
                    NavItem("Check", Icons.Rounded.Search),
                    NavItem("Vault", Icons.Rounded.Lock),
                    NavItem("You", Icons.Rounded.Person),
                ),
                selected = tab,
                onSelect = { tab = it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp),
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_CHECK = 1
        const val TAB_VAULT = 2
        /** Home with the breach alerts open, from an alert notification. */
        const val TAB_ALERTS = 10
        const val EXTRA_CHECK = "check"
    }
}
