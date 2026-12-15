package app.reved

import app.reved.CheckPrefill
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import app.reved.guard.AutoScan
import app.reved.check.ProfitClaim
import app.reved.check.ProfitClaims
import app.reved.net.Tone
import app.reved.net.TokenSignal
import app.reved.net.TokenCheck
import app.reved.net.ClaimCheck
import app.reved.net.ClaimsResult
import app.reved.guard.ProtectionEvent
import app.reved.guard.WeekSummary
import app.reved.net.AlertsFeed
import app.reved.net.FakeToken
import app.reved.net.SeekerStatus
import app.reved.ui.screens.SeekerCard
import app.reved.net.SafetyAlert
import app.reved.ui.screens.AgreeScreen
import app.reved.ui.screens.AlertsScreen
import app.reved.net.OfferCheck
import app.reved.net.PlatformResult
import app.reved.net.VaultState
import app.reved.net.Withdrawal
import app.reved.ui.screens.VaultScreen
import java.time.LocalDate
import app.reved.net.WalletValue
import app.reved.ui.components.NavItem
import app.reved.ui.components.PillNav
import app.reved.ui.components.NavScrim
import app.reved.ui.components.TopScrim
import app.reved.ui.screens.CheckMode
import app.reved.ui.screens.CheckScreen
import app.reved.ui.screens.HomeScreen
import app.reved.ui.screens.GuardScreen
import app.reved.guard.Reason
import app.reved.guard.WarningScreen
import app.reved.guard.SentCheck
import app.reved.Load
import app.reved.ui.screens.WelcomeScreen
import app.reved.ui.theme.RevedTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders key screens to PNG on the JVM (no emulator): ./gradlew :app:recordRoborazziDebug */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h914dp-xxhdpi")
class ScreenshotTest {
    @get:Rule val compose = createComposeRule()

    private val address = "FYJAsn9TGJmA3WDBYfchsV6pj39rJSsB4JCm95NcVhy3"
    private val signedIn = AppState(
        address = address,
        signedIn = true,
        currency = "usd",
        wallet = Load.Ready(WalletValue(4638.87, 4638.87, "usd", 72.043, 6, 1)),
        guard = GuardStatus(on = true, usageAccess = true, overlay = true, notifications = true, wallets = listOf("Phantom", "Solflare")),
    )
    private val clock = 1_800_000_000_000L
    private val stake: Load<WalletValue> = Load.Ready(WalletValue(4638.87, 4638.87, "usd", 72.043, 6, 1, skr = 2500.0, skrValue = 21.12))
    private val fakeBinance = PlatformResult(
        "impersonation", "Fake: this imitates Binance.", "binance-support.net",
        // The live API's answer for binance-support.net on 10 Dec 2026.
        listOf("It looks like Binance (binance.com) but it is a different website."),
        null, null, null, "Binance", "binance.com", 182, 898,
    )
    // What Rede reads from assets/sample_profits.png, and the live API's answers (10 and 11 Dec 2026).
    private val entry = ProfitClaim("SOL", 182.40, date = LocalDate.of(2026, 12, 8), label = "Entry Price")
    private val mark = ProfitClaim("SOL", 245.85, since = LocalDate.of(2026, 12, 8), label = "Mark Price")
    private val gain = ProfitClaim("SOL", gainPct = 34.786, since = LocalDate.of(2026, 12, 8), leverage = 20, label = "Gain +696% at 20x")
    private val sampleCheck = ScreenshotCheck(
        listOf(entry, mark, gain),
        ClaimsResult(
            "fake_price",
            listOf(
                ClaimCheck(entry, "fake_price", "SOL never traded at \$182.40 in that period. The real range was \$58.76 to \$60.69, so the screen shows 3 times the real price.",
                    "Solana", "SOL", 58.759, 60.686, "usd", "2026-12-08", "2026-12-09", 1.03),
                ClaimCheck(mark, "fake_price", "SOL hasn't traded at \$245.85 since 2026-12-08: the range was \$56.05 to \$62.88, so the screen shows 3.9 times the real price.",
                    "Solana", "SOL", 56.045, 62.879, "usd", "2026-12-08", "2026-12-11", -5.11),
                ClaimCheck(gain, "inflated_gain", "The screen shows +696% at 20x, which needs SOL to rise 34.8%, but SOL actually moved +1.0% since 2026-12-08.",
                    "Solana", "SOL", 58.759, 62.879, "usd", "2026-12-08", "2026-12-10", 1.00),
            ),
        ),
        "the sample screenshot",
    )
    private val vaultNow = 1_800_000_000L
    private val vault = VaultState(
        multisig = "4fYNw3dojWmQ4dXtSGE9epjRGy9pFSx62YypT7avPYvA",
        vault = "Gu8HPcqY4c7hCN8T9N2aa1nEC6hvGWHd2cE2tqmb8Ued",
        lamports = 50_000_000,
        timeLock = 120,
        owner = "FYJAsn9TGJmA3WDBYfchsV6pj39rJSsB4JCm95NcVhy3",
        trusted = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM",
        withdrawals = listOf(Withdrawal(1, "waiting", 30_000_000, "3Xz9kQf1vJcY9wN2T8Gm6bVq7HcRk5PdLs4eMaU1nZwy", vaultNow + 83)),
        value = 3.22, // 0.05 SOL at the same price as Home (4,638.87 for 72.043 SOL)
        currency = "usd",
        serverNow = vaultNow,
    )
    // Three of the API's alerts (server/src/alerts.ts), SafePal marked as installed, and Hylo on Solana.
    private val alerts = AlertsFeed(
        listOf(
            SafetyAlert(
                "hylo-2026-earn-pool", "2026-12-11", "Hylo",
                "Hylo, a Solana stablecoin protocol, lost about \$5.2 million to an exploit",
                "An attacker used flash loans to push up the price of hyloSOL for a few seconds and drained about 9.86 million hyUSD from Hylo's Earn Pool, netting about \$5.2 million. hyUSD fell below \$1. Hylo paused the protocol and offered the attacker a 10% bounty to return the rest.",
                listOf(
                    "If you hold hyUSD or hyloSOL, or had funds in the Earn Pool, follow Hylo's official account for what happens next.",
                    "Hylo won't send you a refund link. A \"claim your compensation\" page asks you to sign a transaction that empties your wallet.",
                ),
                listOf("\"Hylo compensation\" or \"hyUSD refund\" claim sites"),
                emptyList(),
                listOf("The Block" to "https://theblock.co", "Cointelegraph" to "https://cointelegraph.com"),
                short = "Hylo exploited on Solana",
                solana = true,
            ),
            SafetyAlert(
                "safepal-2026-orders", "2026-11-28", "SafePal",
                "SafePal customers' names and addresses leaked, and scammers are using them",
                "A flaw in SafePal's order tracking exposed the names, addresses and contact details of people who bought SafePal devices. It was disclosed in August with 39,798 orders and widened in November by 37,542 older orders. SafePal says seed phrases and private keys were not exposed.",
                listOf(
                    "Your wallet itself is not affected. Don't move funds because a message tells you to.",
                    "Treat any letter, email or call about your SafePal as fake, even if it has your real name and address.",
                    "Never scan a QR code from a letter or type your recovery phrase anywhere. SafePal will never ask for it.",
                ),
                listOf("Printed letters with a QR code asking you to \"verify\" or \"upgrade\" your device"),
                listOf("io.safepal.wallet"),
                listOf("The Block" to "https://www.theblock.co", "CoinDesk" to "https://www.coindesk.com"),
                onPhone = true,
                short = "SafePal customer data leaked",
            ),
            SafetyAlert(
                "binance-2026-hot-wallet", "2026-10-29", "Binance", "Binance hot wallets hacked; withdrawals paused, then restored",
                "Attackers sent billions of dollars out of Binance's hot wallets on 29 October.", listOf("There is nothing to claim and no fee to pay."),
                listOf("\"Binance compensation\" links"), listOf("com.binance.dev"), listOf("Bloomberg" to "https://www.bloomberg.com"),
            ),
        ),
        listOf("No real support team asks for your recovery phrase. Anyone who does is stealing."),
    )
    private val week = WeekSummary(
        mapOf(ProtectionEvent.LinkChecked to 9, ProtectionEvent.LinkCaught to 1, ProtectionEvent.PushyMessage to 1, ProtectionEvent.ClaimsChecked to 2, ProtectionEvent.Warning to 1),
    )
    private val pad = PaddingValues(top = 40.dp, bottom = 116.dp)

    private fun shot(name: String, dark: Boolean = false, before: () -> Unit = {}, content: @Composable () -> Unit) {
        compose.setContent {
            RevedTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
        // Let entrance motion finish (screens with a ticking clock never go idle on their own).
        compose.mainClock.advanceTimeBy(1_500)
        before()
        compose.onRoot().captureRoboImage("../docs/screens/$name.png")
        dumpTargets(name)
    }

    /** Where each tappable thing sits, in the picture's pixels, for the walkthrough video (tools/walkthrough.py). */
    private fun dumpTargets(name: String) {
        val out = org.json.JSONArray()
        compose.onAllNodes(androidx.compose.ui.test.hasClickAction()).fetchSemanticsNodes().forEach { node ->
            val c = node.config
            val texts = c.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.Text) { null }?.map { it.text }.orEmpty()
            val described = c.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription) { null }.orEmpty()
            val text = (texts + described).joinToString(" ")
            val b = node.boundsInRoot
            out.put(org.json.JSONObject().put("text", text).put("l", b.left).put("t", b.top).put("r", b.right).put("b", b.bottom))
        }
        java.io.File("build/walkthrough/$name.json").apply { parentFile?.mkdirs() }.writeText(out.toString(1))
    }

    @Composable
    private fun Nav(selected: Int) {
        Box(Modifier.fillMaxSize()) {
            NavScrim(Modifier.align(Alignment.BottomCenter))
            TopScrim(Modifier.align(Alignment.TopCenter))
            PillNav(
                listOf(
                    NavItem("Home", Icons.Rounded.Home),
                    NavItem("Check", Icons.Rounded.Search),
                    NavItem("Vault", Icons.Rounded.Lock),
                    NavItem("You", Icons.Rounded.Person),
                ),
                selected,
                {},
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            )
        }
    }

    // The same screens on other phones: a small 5" phone, a Galaxy S10, and an S10 with large text.
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun welcomeSmallPhone() = shot("sizes/welcome_360x640") { WelcomeScreen(busy = false, message = null) {} }

    @Test @Config(qualifiers = "w360dp-h760dp-xxxhdpi")
    fun welcomeS10() = shot("sizes/welcome_s10") { WelcomeScreen(busy = false, message = null) {} }

    @Test @Config(qualifiers = "w360dp-h760dp-xxxhdpi", fontScale = 1.3f)
    fun welcomeS10LargeText() = shot("sizes/welcome_s10_large_text") { WelcomeScreen(busy = false, message = null) {} }

    @Test @Config(qualifiers = "w360dp-h760dp-xxxhdpi", fontScale = 1.3f)
    fun homeS10LargeText() = shot("sizes/home_s10_large_text") {
        HomeScreen(signedIn, pad, {}, {})
        Nav(0)
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun checkSmallPhone() = shot("sizes/check_site_360x640") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill("binance-support.net"), platform = Load.Ready(fakeBinance)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    @Test fun homeRemoteAccess() = shot("05_home_remote_access") {
        HomeScreen(signedIn.copy(guard = signedIn.guard.copy(remoteAccess = mapOf("com.anydesk.anydeskandroid" to "AnyDesk"))), pad, {}, {})
        Nav(0)
    }

    @Test fun guardSetup() = shot("06_guard_setup") {
        GuardScreen(
            GuardStatus(
                usageAccess = true, notifications = true, chats = true, wallets = listOf("Phantom"), trustedName = "Ada", trustedPhone = "+234 803 000 0000",
                lastChat = "Demo chat: “Binance support: your account is frozen. Pay the 0.5 SOL unlock fee…”",
                lastScan = "Demo chat · binance-support.net: Fake: this imitates Binance.", scanCount = 1,
            ),
            pad, {}, {}, { _, _ -> }, {}, {}, {},
        )
        Nav(0)
    }

    // Scrolled so the wallet card sits whole above the buttons.
    // At rest, as it first appears: the whole pause fits above the buttons on a 411 dp phone.
    @Test fun warning() = shot("07_warning", dark = true, before = { compose.mainClock.advanceTimeBy(1_000) }) {
        WarningScreen(
            "Phantom", listOf(Reason.Call, Reason.RemoteAccess("AnyDesk")), stake, "Ada", clock - 3_000,
            {}, {}, {}, {}, clock = { clock },
        )
    }

    // Scrolled to the coin card, the part this screen adds: the message quotes 0.012 USDT, and
    // CoinGecko's pools price $GRO at 0.0041.
    @Test fun warningChat() = shot("08_warning_chat", dark = true, before = { compose.mainClock.advanceTimeBy(1_000) }) {
        WarningScreen(
            "Solflare", listOf(Reason.Chat("Telegram", "Last chance, \$GRO at 0.012 USDT before it lists on Binance tonight. CA: 7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU", "rushes you to buy a coin before a deadline")), stake, "Ada", clock - 12_000,
            {}, {}, {}, {}, clock = { clock },
            sent = Load.Ready(SentCheck("The coin in that message", "\$GRO", "Risky: \$GRO is 11 minutes old and has \$170 in its pools. Don't buy it because someone is rushing you.", Tone.Danger, onchain = true,
                // ChatScanner.tokenPriceGap for that message, with the pool price below.
                also = listOfNotNull(ProfitClaims.priceGap(0.012, 0.0041, "GRO")))),
        )
    }

    @Test fun warningCoolOff() = shot("09_warning_cool_off", dark = true) {
        WarningScreen("Phantom", listOf(Reason.CoolingOff(clock + 7 * 60_000 + 12_000)), stake, "Ada", clock, {}, {}, {}, {}, clock = { clock })
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun warningSmallPhone() = shot("sizes/warning_360x640", dark = true) {
        WarningScreen("Phantom", listOf(Reason.Call), stake, "Ada", clock - 3_000, {}, {}, {}, {}, clock = { clock })
    }

    @Test fun agree() = shot("00_agree") { AgreeScreen {} }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun agreeSmallPhone() = shot("sizes/agree_360x640") { AgreeScreen {} }

    @Test fun welcome() = shot("01_welcome") { WelcomeScreen(busy = false, message = null) {} }

    @Test fun welcomeDark() = shot("01_welcome_dark", dark = true) { WelcomeScreen(busy = false, message = null) {} }

    @Test fun home() = shot("02_home") {
        HomeScreen(signedIn, pad, {}, {})
        Nav(0)
    }

    @Test fun homeDark() = shot("02_home_dark", dark = true) {
        HomeScreen(signedIn, pad, {}, {})
        Nav(0)
    }

    @Test fun checkSite() = shot("03_check_site") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill("binance-support.net"), platform = Load.Ready(fakeBinance)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    /** A Seeker owner (2,500 SKR) sees other owners' reports, and can add their own. */
    @Test fun checkReport() = shot("21_check_report", before = {
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.75f, endY = bottom * 0.35f, durationMillis = 800) }
        compose.mainClock.advanceTimeBy(1_500)
    }) {
        val reported = fakeBinance.copy(
            reasons = fakeBinance.reasons + "Reported as a scam by 2 Seeker owners with a Genesis Token and 1 wallet holding 1,000 SKR. Reports are what people saw, not proof, and one person can hold several SKR wallets.",
            reports = 3,
        )
        CheckScreen(signedIn.copy(seeker = Load.Ready(seeker), checkPrefill = CheckPrefill("binance-support.net"), platform = Load.Ready(reported)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    /** The Check tab after a few messages arrived: nothing was pasted. */
    @Test fun checkAutomatic() = shot("18_check_automatic") {
        val now = System.currentTimeMillis()
        val scans = listOf(
            AutoScan("WhatsApp", "binance-support.net", "binance-support.net imitates Binance.", now - 3 * 60_000, true),
            AutoScan("Telegram", "\$GRO", "Risky: \$GRO is 11 minutes old, \$170 in its pools.", now - 42 * 60_000, true),
            AutoScan("Gmail", "kraken.com", "This is the real Kraken website.", now - 5 * 3_600_000, false),
            AutoScan("SMS", "phantom-wallet-support.app", "phantom-wallet-support.app imitates Phantom.", now - 26 * 3_600_000, true),
            AutoScan("WhatsApp", "\$BONK", "BONK is an established coin, traded for 3 years.", now - 49 * 3_600_000, false),
        )
        val guard = signedIn.guard.copy(chats = true, scans = scans, scanCount = 23)
        CheckScreen(signedIn.copy(guard = guard), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    /** A token pushed in a chat: the real result for a pump.fun token, recorded 11 minutes after launch. */
    private val gro = TokenCheck(
        mint = "4tiefphNHJ5yX42SL8sbXVtMK9y2VZ5F48QN7j6rpump",
        verdict = "risky",
        headline = "Risky: \$GRO is 11 minutes old and has \$170 in its pools.",
        symbol = "GRO",
        name = "Get Rich Once",
        signals = listOf(
            TokenSignal(Tone.Danger, "It started trading 11 minutes ago."),
            TokenSignal(Tone.Danger, "Only \$170 sits in its pools. A few sellers would crash the price."),
            TokenSignal(Tone.Caution, "Only 16 wallets made 232 trades in the last day. That looks like a few wallets trading with each other to fake interest."),
            TokenSignal(Tone.Caution, "It fell 75% in the last day."),
        ),
    )

    // The screen scrolls itself to a fresh verdict, as after tapping "Check it".
    @Test fun checkToken() = shot("17_check_token") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill(gro.mint), token = Load.Ready(gro)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    /** A wallet address handed over in a chat, as the server words a young wallet many strangers pay. */
    private val collector = TokenCheck(
        mint = "9wFFyRfZBsuAha4YcuxcXLKwMxJR43S7fPfQLusDBzvT",
        verdict = "wallet_risky",
        headline = "Risky: This wallet is 10 days old and 8 different wallets have sent it money.",
        symbol = null,
        name = null,
        signals = listOf(
            TokenSignal(Tone.Danger, "A new wallet that many strangers pay is what a scam's collection wallet looks like."),
            TokenSignal(Tone.Caution, "Its first transaction was 10 days ago, and it has 12 in all."),
            TokenSignal(Tone.Danger, "8 different wallets sent it $1 or more in the last 30 days."),
            TokenSignal(Tone.Neutral, "CoinGecko shows no trading from it, so it isn't a trader's wallet, whatever profits it's said to make."),
            TokenSignal(Tone.Caution, "A real exchange or app shows its deposit address inside the app. Nobody honest sends one in a chat and rushes you to pay."),
        ),
    )

    @Test fun checkWallet() = shot("20_check_wallet") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill(collector.mint), token = Load.Ready(collector)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    // A pasted OTC offer: SKR at $0.002 when CoinGecko has it at $0.00845 (live, 12 Dec 2026).
    @Test fun checkOffer() = shot("19_check_offer") {
        val offer = OfferCheck(
            "below_market", "SKR",
            "Risky: This offer is 76% under CoinGecko's price for \$SKR: \$0.002 against \$0.00845. Anyone holding real \$SKR could sell it for more on an exchange, so a deal like this takes your SOL and sends nothing.",
            76,
        )
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill("Selling SKR OTC at \$0.002, 75% under Jupiter. Pay in SOL first, min 1M SKR"), offer = Load.Ready(offer)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    @Test fun checkScreenshot() = shot("04_check_screenshot") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true), screenshot = Load.Ready(sampleCheck)), CheckMode.Screenshot, pad, {}, {})
        Nav(1)
    }

    @Test fun checkScreenshotStart() = shot("04_check_screenshot_start") {
        CheckScreen(signedIn, CheckMode.Screenshot, pad, {}, {})
        Nav(1)
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun checkScreenshotSmallPhone() = shot("sizes/check_screenshot_360x640") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true), screenshot = Load.Ready(sampleCheck)), CheckMode.Screenshot, pad, {}, {})
        Nav(1)
    }

    @Test fun vaultEmpty() = shot("10_vault_start") {
        VaultScreen(signedIn.copy(guard = signedIn.guard.copy(trustedName = "Ada")), pad, clock = { vaultNow })
        Nav(2)
    }

    @Test fun vaultWaiting() = shot("11_vault_waiting") {
        val v = VaultUi(multisig = vault.multisig, state = Load.Ready(vault), demoTrusted = true, myKey = vault.owner, owner = "FYJAsn9TGJmA3WDBYfchsV6pj39rJSsB4JCm95NcVhy3", ownerIsWallet = true)
        VaultScreen(signedIn.copy(vault = v, guard = signedIn.guard.copy(trustedName = "Ada")), pad, clock = { vaultNow })
        Nav(2)
    }

    /** For the store: scrolled so the waiting withdrawal and its buttons sit whole above the nav. */
    @Test fun vaultWaitingScrolled() = shot("sizes/vault_waiting_scrolled", before = {
        compose.onRoot().performTouchInput { swipeUp(startY = bottom * 0.75f, endY = bottom * 0.45f, durationMillis = 800) }
        compose.mainClock.advanceTimeBy(1_500)
    }) {
        val v = VaultUi(multisig = vault.multisig, state = Load.Ready(vault), demoTrusted = true, myKey = vault.owner, owner = "FYJAsn9TGJmA3WDBYfchsV6pj39rJSsB4JCm95NcVhy3", ownerIsWallet = true)
        VaultScreen(signedIn.copy(vault = v, guard = signedIn.guard.copy(trustedName = "Ada")), pad, clock = { vaultNow })
        Nav(2)
    }

    // Dark mode on a real phone once showed black text on the amber card; this keeps it in view.
    @Test fun vaultWaitingDark() = shot("11_vault_waiting_dark", dark = true) {
        val v = VaultUi(multisig = vault.multisig, state = Load.Ready(vault), demoTrusted = true, myKey = vault.owner, owner = "FYJAsn9TGJmA3WDBYfchsV6pj39rJSsB4JCm95NcVhy3", ownerIsWallet = true)
        VaultScreen(signedIn.copy(vault = v, guard = signedIn.guard.copy(trustedName = "Ada")), pad, clock = { vaultNow })
        Nav(2)
    }

    @Test fun checkTokenDark() = shot("17_check_token_dark", dark = true) {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill(gro.mint), token = Load.Ready(gro)), CheckMode.Site, pad, {}, {})
        Nav(1)
    }

    @Test fun vaultGuarded() = shot("12_vault_trusted_person") {
        val v = VaultUi(guarded = Load.Ready(vault), myKey = vault.trusted)
        VaultScreen(signedIn.copy(vault = v), pad, clock = { vaultNow })
        Nav(2)
    }

    @Test fun homeWeek() = shot("13_home_week_and_alerts") {
        HomeScreen(signedIn.copy(week = week, alerts = Load.Ready(alerts)), pad, {}, {})
        Nav(0)
    }

    @Test fun alertsScreen() = shot("14_breach_alerts") {
        AlertsScreen(Load.Ready(alerts), pad) {}
        Nav(0)
    }

    // A real Seeker owner's Genesis Token (member #122027), and the "Seeker | Solana Mobile" look-alike.
    private val seeker = SeekerStatus("FmGvLp8Z611FkUcYHos4bC6Ze8THaqbzBkL18pRMbvbG", 122027, 2500.0, 21.12, "usd", emptyList())

    @Test fun homeSeeker() = shot("15_home_seeker") {
        HomeScreen(signedIn.copy(seeker = Load.Ready(seeker)), pad, {}, {})
        Nav(0)
    }

    @Test fun seekerFakeSkr() = shot("16_fake_skr") {
        val fake = seeker.copy(lookalikes = listOf(FakeToken("ExQRYF7ha2C7dgJ9f1keMXwHpnJWub1A7jNJTQKDpump", "Seeker | Solana Mobile", "SKR", 900_000.0)))
        HomeScreen(signedIn.copy(seeker = Load.Ready(fake)), pad, {}, {})
        Nav(0)
    }

    // For the store: tall, with no nav, so make_screenshots.py can crop past the header to the part that matters.
    private val storePad = PaddingValues(top = 40.dp, bottom = 40.dp)

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun storeToken() = shot("store/token", dark = true) {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true, trustedName = "Ada"), checkPrefill = CheckPrefill(gro.mint), token = Load.Ready(gro)), CheckMode.Site, storePad, {}, {})
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun storeProfits() = shot("store/profits") {
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(on = true, chats = true), screenshot = Load.Ready(sampleCheck)), CheckMode.Screenshot, storePad, {}, {})
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun storeAutomatic() = shot("store/automatic") {
        val now = System.currentTimeMillis()
        val scans = listOf(
            AutoScan("WhatsApp", "binance-support.net", "binance-support.net imitates Binance.", now - 3 * 60_000, true),
            AutoScan("Telegram", "\$GRO", "Risky: \$GRO is 11 minutes old, \$170 in its pools.", now - 42 * 60_000, true),
            AutoScan("Gmail", "kraken.com", "This is the real Kraken website.", now - 5 * 3_600_000, false),
            AutoScan("SMS", "phantom-wallet-support.app", "phantom-wallet-support.app imitates Phantom.", now - 26 * 3_600_000, true),
            AutoScan("WhatsApp", "\$BONK", "BONK is an established coin, traded for 3 years.", now - 49 * 3_600_000, false),
        )
        CheckScreen(signedIn.copy(guard = signedIn.guard.copy(chats = true, scans = scans, scanCount = 23)), CheckMode.Site, storePad, {}, {})
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun storeFakeSkr() = shot("store/fake_skr") {
        val fake = seeker.copy(lookalikes = listOf(FakeToken("ExQRYF7ha2C7dgJ9f1keMXwHpnJWub1A7jNJTQKDpump", "Seeker | Solana Mobile", "SKR", 900_000.0)))
        HomeScreen(signedIn.copy(seeker = Load.Ready(fake)), storePad, {}, {})
    }

    @Test @Config(qualifiers = "w411dp-h1500dp-xxhdpi")
    fun storeAlerts() = shot("store/alerts") {
        AlertsScreen(Load.Ready(alerts), storePad) {}
    }
}
