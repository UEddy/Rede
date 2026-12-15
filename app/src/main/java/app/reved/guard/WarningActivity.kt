package app.reved.guard

import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.AnnotatedString
import app.reved.ui.components.appear
import app.reved.ui.components.Pulse
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.reved.BuildConfig
import app.reved.Load
import app.reved.MainActivity
import app.reved.net.RevedApi
import app.reved.net.WalletValue
import app.reved.ui.components.Attribution
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.PrimaryButton
import app.reved.ui.components.RevedCard
import app.reved.ui.components.WavyProgress
import app.reved.ui.components.keepAddresses
import app.reved.ui.components.shortAddress
import app.reved.ui.components.ToneChip
import app.reved.ui.components.typeset
import app.reved.ui.components.MarkIcon
import app.reved.ui.theme.tightHyphens
import app.reved.net.Tone
import app.reved.chat.ChatScanner
import app.reved.check.ProfitClaims
import app.reved.chat.PressureRules
import app.reved.ui.components.formatMoney
import app.reved.ui.rememberHaptics
import app.reved.ui.theme.Coral80
import app.reved.ui.theme.LocalVerdicts
import app.reved.ui.theme.RevedTheme
import kotlinx.coroutines.delay

/** F4: the pause screen that appears over a wallet. Always dark, so it reads as a different moment. */
class WarningActivity : ComponentActivity() {
    private val store by lazy { GuardStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val wallet = intent.getStringExtra(EXTRA_WALLET) ?: "your wallet"
        val preview = intent.getBooleanExtra(EXTRA_PREVIEW, false)
        val shownAt = System.currentTimeMillis()
        val signals = GuardSignals(this, store).current(shownAt)
        val reasons = GuardRules.reasons(signals).ifEmpty { if (preview) listOf(Reason.SimulatedCall) else emptyList() }
        if (reasons.isEmpty()) {
            finish()
            return
        }
        val api = RevedApi({ store.apiBase ?: BuildConfig.API_BASE }, { store.session })
        setContent {
            RevedTheme(darkTheme = true) {
                var stake by remember { mutableStateOf<Load<WalletValue>>(Load.Idle) }
                LaunchedEffect(Unit) {
                    val address = store.address ?: return@LaunchedEffect
                    stake = Load.Loading
                    stake = runCatching { api.walletValue(address, store.currency, store.session) }
                        .fold({ Load.Ready(it) }, { Load.Failed("Couldn’t price this wallet just now.") })
                }
                var sent by remember { mutableStateOf<Load<SentCheck>>(Load.Idle) }
                LaunchedEffect(Unit) {
                    val chat = reasons.filterIsInstance<Reason.Chat>().firstOrNull() ?: return@LaunchedEffect
                    val target = store.chatTarget
                    val mint = target?.takeIf { mintLike.matches(it) } ?: PressureRules.mints(chat.quote).firstOrNull()
                    val link = target?.takeIf { mint == null && linkLike.matches(it) }
                    val offer = if (mint == null && link == null) ProfitClaims.offer(chat.quote) else null
                    if (mint == null && link == null && offer == null) return@LaunchedEffect
                    sent = Load.Loading
                    sent = runCatching {
                        if (offer != null) {
                            val o = api.offer(offer.asset, offer.priceUsd, store.currency)
                            SentCheck(
                                "The offer in that message", "$" + (o.symbol ?: offer.asset), o.headline,
                                o.tone, onchain = false,
                                // The card shows the first sentence; the reason follows as a line of its own.
                                also = listOfNotNull(o.headline.substringAfter(". ", "").takeIf { it.isNotBlank() && o.risky }),
                            )
                        } else if (mint != null) {
                            val t = api.token(mint, store.currency)
                            val gap = ChatScanner.tokenPriceGap(chat.quote, t)
                            SentCheck(
                                if (t.isWallet) "The wallet in that message" else "The coin in that message",
                                t.symbol?.let { "$$it" } ?: if (t.isWallet) "Wallet " + t.mint.take(4) + "…" + t.mint.takeLast(4) else "Token", t.headline,
                                if (gap != null && t.tone != Tone.Danger) Tone.Caution else t.tone, onchain = true,
                                also = listOfNotNull(gap) +
                                    (if (t.tone == Tone.Danger) t.signals.filter { it.tone == Tone.Caution }.map { it.text }.take(2) else emptyList()) +
                                    t.signals.map { it.text }.filter { it.startsWith("Reported as a scam") },
                            )
                        } else {
                            val r = api.platform(link!!)
                            SentCheck(
                                "The link in that message", r.domain ?: link, r.headline, r.tone, onchain = false,
                                also = r.reasons.filter { it.startsWith("Reported as a scam") },
                            )
                        }
                    }.fold({ Load.Ready(it) }, { Load.Failed("Couldn’t check it just now. Use \"Check what they sent me\".") })
                }
                BackHandler { goHome() }
                WarningScreen(
                    // A message with no link, address or offer leaves Check nothing to look at.
                    canCheck = reasons.none { it is Reason.Chat } || ChatScanner.checkable(store.chatTarget),
                    seenBefore = store.passedKinds.containsAll(GuardRules.kinds(reasons)),
                    sent = sent,
                    wallet = wallet,
                    reasons = reasons,
                    stake = stake,
                    trustedName = store.trustedName,
                    shownAt = shownAt,
                    onCallTrusted = {
                        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${store.trustedPhone}")))
                    },
                    onCheck = {
                        startActivity(
                            Intent(this, MainActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                .putExtra(MainActivity.EXTRA_TAB, MainActivity.TAB_CHECK),
                        )
                        finish()
                    },
                    onCoolOff = {
                        store.coolOffUntil = System.currentTimeMillis() + GuardRules.COOL_OFF_MS
                        ProtectionLog(this).add(ProtectionEvent.CoolOff)
                        goHome()
                    },
                    onContinue = {
                        // Covers only the signs on this screen: a new one brings the warning back.
                        store.pass(wallet, System.currentTimeMillis() + GuardRules.PASS_MS, GuardRules.kinds(reasons))
                        // On a call-only pause, "continue" covers the rest of this call unless something
                        // else turns up. A long call is asked about once more, and so are the minutes after it.
                        if (GuardRules.callOnly(reasons)) store.passCall(GuardRules.callLevel(reasons))
                        finish()
                    },
                )
            }
        }
    }

    /** Leaves to the home screen rather than back to the wallet. */
    private fun goHome() {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private val mintLike = Regex("""[1-9A-HJ-NP-Za-km-z]{32,44}""")
        private val linkLike = Regex("""[^\s@]+\.[a-zA-Z]{2,}(/\S*)?""")
        const val EXTRA_WALLET = "wallet"
        const val EXTRA_PREVIEW = "preview"
    }
}

/** The coin or link from the message that set off the pause, checked with CoinGecko. */
/** [also] holds CoinGecko's other warnings, the ones a "Risky" headline doesn't name. */
data class SentCheck(val eyebrow: String, val label: String, val headline: String, val tone: Tone, val onchain: Boolean, val also: List<String> = emptyList())

@Composable
fun WarningScreen(
    wallet: String,
    reasons: List<Reason>,
    stake: Load<WalletValue>,
    trustedName: String,
    shownAt: Long,
    onCallTrusted: () -> Unit,
    onCheck: () -> Unit,
    onCoolOff: () -> Unit,
    onContinue: () -> Unit,
    clock: () -> Long = System::currentTimeMillis,
    sent: Load<SentCheck> = Load.Idle,
    seenBefore: Boolean = false,
    canCheck: Boolean = true,
) {
    // A call with nothing else wrong gets a lighter check: amber, one tap of haptics, its own words.
    // Calling it out as loudly as a scam message would teach people to tap through both.
    val light = GuardRules.isLight(reasons)
    val danger = if (light) LocalVerdicts.current.caution else LocalVerdicts.current.danger
    val haptics = rememberHaptics()
    var now by remember { mutableLongStateOf(clock()) }
    LaunchedEffect(Unit) {
        if (light) haptics.tick() else haptics.alarm()
        while (true) {
            delay(500)
            now = clock()
        }
    }
    val continueAt = GuardRules.continueAllowedAt(reasons, shownAt, seenBefore)
    val coolOff = reasons.filterIsInstance<Reason.CoolingOff>().firstOrNull()

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val short = maxHeight < 720.dp
        // The choices stay pinned on screen; only the explanation above them scrolls on small phones.
        // The headline sits just under the Pause badge on every pause, so the eye lands on it first.
        Column(Modifier.fillMaxSize()) {
          Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
              Pulse(active = true, color = danger, size = 34.dp) {
                  Icon(MarkIcon, null, tint = danger, modifier = Modifier.size(20.dp))
              }
              Spacer(Modifier.width(2.dp))
              Eyebrow(if (light) "Check" else "Pause", color = danger)
          }
          Column(Modifier.weight(1f).fillMaxWidth()) {
          val scroll = rememberScrollState()
          Box(Modifier.weight(1f)) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .padding(start = 24.dp, end = 24.dp, top = if (short) 12.dp else 32.dp, bottom = if (short) 8.dp else 16.dp),
            ) {
                Text(
                    buildAnnotatedString {
                        val recent = reasons.any { it is Reason.RecentCall }
                        append(
                            when {
                                coolOff != null -> "You asked for\n"
                                light && recent -> "You just\nhung up.\n"
                                light -> "You’re on\na call.\n"
                                else -> "Wait.\nSomeone may be\n"
                            },
                        )
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = if (light) danger else Coral80)) {
                            when {
                                coolOff != null -> append(tightHyphens("a cool-off."))
                                light && recent -> append("Who was that?")
                                light -> append("Who’s asking?")
                                else -> append("rushing you.")
                            }
                        }
                    },
                    // One headline size on every pause; only a small phone gets the smaller one.
                    style = if (short) MaterialTheme.typography.displaySmall else MaterialTheme.typography.displaySmall.copy(fontSize = 46.sp, lineHeight = 48.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (coolOff != null) {
                    // The time left is the answer to "when can I", so it gets its own line.
                    val left = ((coolOff.untilMs - now) / 1000).coerceAtLeast(0)
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("%d:%02d".format(left / 60, left % 60), style = MaterialTheme.typography.displayLarge, color = MaterialTheme.colorScheme.onBackground)
                        Spacer(Modifier.width(12.dp))
                        Text("until your wallets reopen", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 12.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    // With a coin or link card below, the reasons do the explaining: keep this to a line.
                    when {
                        coolOff != null -> AnnotatedString("You opened $wallet. It stays locked until the timer ends, however urgent anyone says it is.")
                        // With a coin card on screen, the amount at risk folds into this line instead of a card of its own.
                        // The amount at risk always folds into this line, never a card of its own.
                        stake is Load.Ready -> buildAnnotatedString {
                            append("You opened $wallet, with ")
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)) { append(formatMoney(stake.value.total, stake.value.currency)) }
                            append(" in it")
                            // A Seeker owner's SKR is often most of it, and fake airdrops go after exactly that.
                            stake.value.skrValue?.takeIf { it >= 1 && stake.value.total > 0 }?.let { v ->
                                append(", ")
                                append(formatMoney(v, stake.value.currency))
                                append(" of that in SKR")
                            }
                            append(
                                if (sent !is Load.Idle || short) ". Once it’s sent, nobody can reverse it."
                                else ". Real banks, exchanges and support teams never need you to send or buy crypto while they wait.",
                            )
                        }
                        sent !is Load.Idle -> AnnotatedString("You opened $wallet. Nobody real rushes you to buy.")
                        else -> AnnotatedString("You opened $wallet. Real banks, exchanges and support teams never need you to send or buy crypto while they wait.")
                    },
                    style = if (short || sent !is Load.Idle) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // The amount comes from CoinGecko: credit it here when no coin card carries the credit.
                Spacer(Modifier.height(if (short || sent !is Load.Idle) 12.dp else 18.dp))
                RevedCard(Modifier.appear(1), color = MaterialTheme.colorScheme.surfaceContainer) {
                    Eyebrow(if (light) "Why this check" else "Why this pause")
                    Spacer(Modifier.height(6.dp))
                    reasons.forEach { r -> WhyRow(r, now, danger, coinShown = sent !is Load.Idle, light = GuardRules.isLight(reasons), callOnly = GuardRules.callOnly(reasons)) }
                }
                if (sent !is Load.Idle) {
                    Spacer(Modifier.height(12.dp))
                    RevedCard(Modifier.appear(2), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Eyebrow((sent as? Load.Ready)?.value?.eyebrow ?: "What they sent")
                        Spacer(Modifier.height(8.dp))
                        when (sent) {
                            is Load.Ready -> {
                                ToneChip(sent.value.tone, sent.value.label, pill = true)
                                Spacer(Modifier.height(8.dp))
                                // The chip and the buttons already say what to do: keep the verdict's first sentence only.
                                val first = sent.value.headline.replace(Regex("^[A-Z][a-z]+: "), "").let { h -> h.indexOf(". ").takeIf { it > 0 }?.let { h.substring(0, it + 1) } ?: h }
                                Text(typeset(first), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                                sent.value.also.forEach {
                                    Spacer(Modifier.height(6.dp))
                                    Text(typeset(it), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            is Load.Failed -> Text(typeset(sent.message), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            else -> WavyProgress(Modifier.padding(vertical = 14.dp))
                        }
                    }
                }
                val stakeInline = stake is Load.Ready && coolOff == null
                if (!stakeInline) {
                Spacer(Modifier.height(12.dp))
                RevedCard(Modifier.appear(3), color = MaterialTheme.colorScheme.surfaceContainer) {
                    val elsewhere = wallet in Packages.NOT_THE_SIGNED_IN_WALLET
                    Eyebrow(if (elsewhere) "What they’re after, in your Solana wallet" else "What they’re after, in this wallet")
                    Spacer(Modifier.height(4.dp))
                    when (stake) {
                        is Load.Ready -> {
                            // The figure with its consequence beside it: short enough to end above the buttons.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(formatMoney(stake.value.total, stake.value.currency), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.width(16.dp))
                                Text(
                                    if (elsewhere) "What’s in $wallet isn’t counted. Once sent, nobody can reverse it."
                                    else "Once it’s sent, nobody can reverse it.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Attribution(onchain = true)
                        }
                        Load.Loading -> WavyProgress(Modifier.padding(vertical = 14.dp))
                        is Load.Failed -> Text(stake.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Load.Idle -> Text("Sign in to Rede to see your wallet’s value here.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                }
            }
            // Scrolled text fades out at both edges instead of being sliced mid-line.
            if (scroll.canScrollBackward) {
                val bg = MaterialTheme.colorScheme.background
                Box(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(48.dp)
                        .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f)))),
                )
            }
            if (scroll.canScrollForward) {
                val bg = MaterialTheme.colorScheme.background
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(36.dp)
                        .background(Brush.verticalGradient(listOf(bg.copy(alpha = 0f), bg))),
                )
            }
          }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 10.dp, bottom = 4.dp)) {
                PrimaryButton(
                    if (trustedName.isNotBlank()) "Call $trustedName" else "Call someone you trust",
                    onClick = onCallTrusted,
                    icon = Icons.Rounded.Call,
                    // Small phones get slimmer buttons so the reasons keep their room.
                    modifier = if (short) Modifier.height(48.dp) else Modifier,
                )
                Spacer(Modifier.height(8.dp))
                if (canCheck) SecondaryButton("Check what they sent me", Icons.Rounded.TravelExplore, onCheck, height = if (short) 48.dp else 52.dp)
                if (coolOff == null) {
                    // A quieter third choice: one filled, one outlined, then this.
                    TextButton(onClick = onCoolOff, modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                        Icon(Icons.Rounded.Timer, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Lock my wallets for 10 minutes")
                    }
                }
                when {
                    continueAt == null -> Text(
                        "Only your wallets are locked. The rest of your phone works as usual.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                    )
                    else -> {
                        val wait = ((continueAt - now) / 1000).coerceAtLeast(0)
                        TextButton(
                            onClick = onContinue,
                            enabled = wait == 0L,
                            modifier = Modifier.fillMaxWidth(),
                            // Low emphasis even once allowed: green would read as the recommended way out.
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Text(if (wait > 0) "Continue to $wallet in ${wait}s" else "I’m sure. Continue to $wallet")
                        }
                    }
                }
                // One CoinGecko credit for the amount and the coin, under the choices.
                if (coolOff == null && (stake is Load.Ready || sent is Load.Ready)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Attribution(onchain = true) }
                }
            }
        }
        }
    }
}

@Composable
private fun WhyRow(r: Reason, now: Long, danger: Color, coinShown: Boolean = false, light: Boolean = false, callOnly: Boolean = false) {
    val (icon, text) = when (r) {
        Reason.Call -> Icons.Rounded.Call to "You’re on a call. Scammers keep you talking so you send or buy before you think." +
            if (light) " If you trust this call, continue. Rede won’t ask again during it unless another warning sign turns up or it passes 15 minutes." else ""
        is Reason.LongCall -> Icons.Rounded.Call to
            "You’ve been on this call for ${((now - r.sinceMs) / 60_000).coerceAtLeast(1)} minutes. Scammers keep people on the line so they can’t stop and check." +
            if (coinShown || !callOnly) "" else " Continue once and Rede leaves the rest of this call alone, unless another warning sign turns up."
        is Reason.RecentCall -> Icons.Rounded.Call to
            (if (r.long) "You hung up ${((now - r.endedMs) / 60_000).let { if (it < 1) "just now" else "$it min ago" }}, after a ${(r.endedMs - r.sinceMs) / 60_000}-minute call."
            else "You were on a call ${((now - r.endedMs) / 60_000).let { if (it < 1) "just now" else "$it min ago" }}.") +
            " “Hang up and send it now” is how many scams end." +
            if (light) " If you trust that call, continue." else if (callOnly && !coinShown) " Continue once and Rede won’t ask about that call again, unless another warning sign turns up." else ""
        Reason.SimulatedCall -> Icons.Rounded.Science to "Demo: a simulated call is on. This is what a real call would show."
        is Reason.RemoteAccess -> Icons.Rounded.ScreenShare to "${r.app} was open in the last 30 minutes. It lets someone see and control your phone."
        is Reason.Chat -> Icons.Rounded.Chat to
            if (r.why.isNotBlank()) "A message in ${r.app} ${r.why}." else "A message in ${r.app} looked like pressure."
        is Reason.CoolingOff -> {
            val left = ((r.untilMs - now) / 1000).coerceAtLeast(0)
            Icons.Rounded.Timer to (if (left > 0) "You chose this cool-off so nobody could rush you." else "Your cool-off has ended.")
        }
    }
    Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(danger.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = danger, modifier = Modifier.size(16.dp)) }
        Spacer(Modifier.width(12.dp))
        // A pasted contract address is 44 unbroken characters: show it short so the quote stays readable.
        val shown = keepAddresses(text.replace(Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")) { shortAddress(it.value) })
        Column(Modifier.weight(1f).padding(top = 5.dp)) {
            Text(shown, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            if (r is Reason.Chat && r.quote.isNotBlank()) {
                // Their words, set apart as a quote. Tap to read the rest of a long one.
                var open by remember { mutableStateOf(false) }
                // When the coin has its own card below, its address isn't repeated in the quote.
                val said = if (coinShown) r.quote.replace(Regex("[\\s.,;:]*(CA|Contract|Address)?[:\\s]*[1-9A-HJ-NP-Za-km-z]{32,44}[\\s.]*$", RegexOption.IGNORE_CASE), "").ifBlank { r.quote } else r.quote
                val quote = keepAddresses(said.replace(Regex("[1-9A-HJ-NP-Za-km-z]{32,44}")) { shortAddress(it.value) })
                Row(
                    Modifier
                        .padding(top = 8.dp)
                        .height(IntrinsicSize.Min)
                        .clickable(onClickLabel = if (open) "Show less" else "Show the whole message") { open = !open },
                ) {
                    Box(Modifier.width(2.dp).fillMaxHeight().background(danger.copy(alpha = 0.6f)))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "“$quote”",
                        style = MaterialTheme.typography.bodyMedium.copy(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (open) Int.MAX_VALUE else 4,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SecondaryButton(text: String, icon: ImageVector, onClick: () -> Unit, height: androidx.compose.ui.unit.Dp = 52.dp) {
    val haptics = rememberHaptics()
    OutlinedButton(
        onClick = { haptics.tick(); onClick() },
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
        shape = CircleShape,
    ) {
        Icon(icon, null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}
