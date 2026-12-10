package app.reved

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import app.reved.net.PlatformResult
import app.reved.net.Signal
import app.reved.net.TokenResult
import app.reved.net.WalletValue
import app.reved.ui.components.NavItem
import app.reved.ui.components.PillNav
import app.reved.ui.screens.CheckMode
import app.reved.ui.screens.CheckScreen
import app.reved.ui.screens.HomeScreen
import app.reved.ui.screens.GuardScreen
import app.reved.guard.Reason
import app.reved.guard.WarningScreen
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

    private val address = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
    private val signedIn = AppState(
        address = address,
        signedIn = true,
        currency = "ngn",
        wallet = Load.Ready(WalletValue(6_332_738.0, 4638.87, "ngn", 72.043, 6, 1)),
        guard = GuardStatus(on = true, usageAccess = true, overlay = true, notifications = true, wallets = listOf("Phantom", "Solflare")),
    )
    private val clock = 1_800_000_000_000L
    private val stake: Load<WalletValue> = Load.Ready(WalletValue(6_332_738.0, 4638.87, "ngn", 72.043, 6, 1))
    private val pad = PaddingValues(top = 40.dp, bottom = 120.dp)

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            RevedTheme(darkTheme = dark) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
        compose.onRoot().captureRoboImage("../docs/screens/$name.png")
    }

    @Composable
    private fun Nav(selected: Int) {
        Box(Modifier.fillMaxSize()) {
            PillNav(
                listOf(
                    NavItem("Home", Icons.Rounded.Home),
                    NavItem("Check", Icons.Rounded.TravelExplore),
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
    fun checkSmallPhone() = shot("sizes/check_token_360x640") {
        CheckScreen(signedIn.copy(token = Load.Ready(impostor)), CheckMode.Token, pad, {}, {}, {})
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
            ),
            pad, {}, {}, { _, _ -> }, {}, {}, {},
        )
    }

    @Test fun warning() = shot("07_warning", dark = true) {
        WarningScreen(
            "Phantom", listOf(Reason.Call, Reason.RemoteAccess("AnyDesk")), stake, "Ada", clock - 3_000,
            {}, {}, {}, {}, clock = { clock },
        )
    }

    @Test fun warningChat() = shot("08_warning_chat", dark = true) {
        WarningScreen(
            "Solflare", listOf(Reason.Chat("WhatsApp", "Pay the 0.5 SOL unlock fee within 30 minutes or your profits are frozen", "asks for a fee or tax before you can withdraw")), stake, "", clock - 12_000,
            {}, {}, {}, {}, clock = { clock },
        )
    }

    @Test fun warningCoolOff() = shot("09_warning_cool_off", dark = true) {
        WarningScreen("Phantom", listOf(Reason.CoolingOff(clock + 7 * 60_000 + 12_000)), stake, "Ada", clock, {}, {}, {}, {}, clock = { clock })
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun warningSmallPhone() = shot("sizes/warning_360x640", dark = true) {
        WarningScreen("Phantom", listOf(Reason.Call), stake, "Ada", clock - 3_000, {}, {}, {}, {}, clock = { clock })
    }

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
        val r = PlatformResult(
            "impersonation", "Fake: this imitates Binance.", "binance-support.net",
            listOf("It looks like Binance (binance.com) but it is a different website.", "The domain was registered 9 days ago."),
            null, null, null, "Binance", "binance.com", 9, 898,
        )
        CheckScreen(signedIn.copy(platform = Load.Ready(r)), CheckMode.Site, pad, {}, {}, {})
        Nav(1)
    }

    @Test fun checkToken() = shot("04_check_token") {
        CheckScreen(signedIn.copy(token = Load.Ready(impostor)), CheckMode.Token, pad, {}, {}, {})
        Nav(1)
    }

    private val impostor = TokenResult(
            "impostor", "Fake BONK. This token copies the name of Bonk, but the real one has a different address.",
            "Bonk", "BONK", "EbVmaeDwiXbGrSgsEcTb84dfbVcJYGMtydFU2MYqcjgj", null, false, 4.97, null, 20.8,
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", "Bonk",
            listOf(
                Signal("impostor", "danger", "The real Bonk address is DezX…B263."),
                Signal("low_liquidity", "danger", "Only \$5 of liquidity. Selling even a little would crash the price."),
                Signal("new_token", "warning", "Started trading today."),
                Signal("unlisted", "warning", "Not listed on CoinGecko."),
            ),
        )
}
