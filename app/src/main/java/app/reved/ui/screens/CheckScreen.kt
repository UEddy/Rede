package app.reved.ui.screens

import androidx.compose.material3.FilledTonalButton
import app.reved.ui.components.toneAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import app.reved.ui.components.countUp
import app.reved.ui.components.appear
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.BorderStroke
import android.content.Intent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import app.reved.AppState
import app.reved.GuardStatus
import app.reved.ScreenshotCheck
import app.reved.check.ProfitClaim
import app.reved.net.ClaimCheck
import java.io.File
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import app.reved.Load
import app.reved.net.PlatformResult
import app.reved.net.OfferCheck
import app.reved.net.TokenCheck
import app.reved.net.Tone
import app.reved.ui.components.Attribution
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.PrimaryButton
import app.reved.ui.components.ReasonRow
import app.reved.ui.components.RevedCard
import app.reved.ui.components.ToneChip
import app.reved.ui.components.WavyProgress
import app.reved.ui.components.shortAddress
import app.reved.ui.components.keepAddresses
import app.reved.ui.components.toneColors
import app.reved.ui.rememberHaptics

@Composable
fun CheckScreen(
    state: AppState,
    mode: CheckMode,
    contentPadding: PaddingValues,
    onMode: (CheckMode) -> Unit,
    onCheckSite: (String) -> Unit,
    onScreenshot: (Uri) -> Unit = {},
    onSampleScreenshot: () -> Unit = {},
    onTurnOnAuto: () -> Unit = {},
    onClear: () -> Unit = {},
    onReport: (String) -> Unit = {},
) {
    val haptics = rememberHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    var site by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.checkPrefill) {
        state.checkPrefill?.let { site = it.text }
    }

    val scroll = rememberScrollState()
    val current = when (mode) {
        CheckMode.Site -> if (state.offer !is Load.Idle) state.offer else if (state.token !is Load.Idle) state.token else state.platform
        CheckMode.Screenshot -> state.screenshot
    }
    // With an answer on screen the page tightens up: title, tabs, field, verdict. The intro and the
    // automatic checks move under the verdict, so the page opens at the top with nothing cut off.
    val answered = current !is Load.Idle
    // On a short phone the page starts at the verdict, so its action is on screen; elsewhere at the top.
    val shortPhone = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 700
    var resultTop by remember { mutableStateOf(0) }
    LaunchedEffect(current) {
        if (current is Load.Ready) scroll.animateScrollTo(if (shortPhone) resultTop else 0)
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
        // The tabs sit in the same place in every state: right under the title.
        Text("Reality check", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "Paste a link, a coin, a wallet or an offer, or choose a profits screenshot.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Segmented(mode, onMode)
        Spacer(Modifier.height(18.dp))

        when (mode) {
            CheckMode.Site -> {
                // The go button lives in the field: no greyed-out slab sitting above an answer.
                InputField(site, { site = it }, "A website, token, wallet or offer", KeyboardType.Uri) { keyboard?.hide(); onCheckSite(site) }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.onGloballyPositioned { resultTop = it.positionInParent().y.toInt() })
                if (state.offer !is Load.Idle) {
                    Result(state.offer, haptics::confirm, haptics::reject, { it.tone }) { OfferCard(it, state.guard.trustedName) }
                } else if (state.token !is Load.Idle) {
                    Result(state.token, haptics::confirm, haptics::reject, { it.tone }) { TokenCard(it, state.guard.trustedName) }
                } else {
                    Result(state.platform, haptics::confirm, haptics::reject, { it.tone }) { PlatformCard(it, state.guard.trustedName) }
                }
                // Only what could be a scam's can be reported (the API decides): never a real exchange,
                // app or listed coin, a site that only shares a brand's name, a program or an ordinary wallet.
                val reportTarget = when {
                    state.offer !is Load.Idle -> null
                    state.token is Load.Ready -> (state.token as Load.Ready).value.takeIf { it.reportable }?.mint
                    state.platform is Load.Ready -> (state.platform as Load.Ready).value.takeIf { it.reportable }?.domain
                    else -> null
                }
                if (reportTarget != null && state.signedIn) ReportRow(state, reportTarget, onReport)
                if (state.token is Load.Ready || state.platform is Load.Ready || state.offer is Load.Ready) {
                    // A clear way back to an empty field, instead of blank space under the verdict.
                    TextButton(
                        onClick = { site = ""; onClear() },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                    ) {
                        Icon(Icons.Rounded.Refresh, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Check something else")
                    }
                }
            }
            CheckMode.Screenshot -> {
                // Once there's an answer it comes first; the picker moves under it for the next one.
                val answered = state.screenshot !is Load.Idle
                if (!answered) ScreenshotPicker(onScreenshot, onSampleScreenshot, compact = false)
                Result(state.screenshot, haptics::confirm, haptics::reject, { it.result?.tone ?: Tone.Neutral }) { ScreenshotCard(it) }
                if (answered) {
                    Spacer(Modifier.height(16.dp))
                    ScreenshotPicker(onScreenshot, onSampleScreenshot, compact = true)
                }
            }
        }
        // What came in by itself lives under the manual check, and steps aside while an answer is shown.
        if (!answered) {
            Spacer(Modifier.height(28.dp))
            AutoChecks(state.guard, onTurnOnAuto, compact = false)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Segmented(mode: CheckMode, onMode: (CheckMode) -> Unit) {
    val haptics = rememberHaptics()
    // The selected half is always the lighter one: white on sage, or a raised green-grey on night.
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val selected = if (dark) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceContainerLowest
    val track = if (dark) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surfaceContainerHigh
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(track)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(CheckMode.Site to "Website or token", CheckMode.Screenshot to "Profits screenshot").forEach { (m, label) ->
            val sel = m == mode
            Text(
                label,
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (sel) selected else track)
                    .clickable(role = Role.Tab) { if (!sel) haptics.tick(); onMode(m) }
                    .padding(vertical = 11.dp),
                style = MaterialTheme.typography.labelLarge,
                color = if (sel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
}

@Composable
private fun InputField(value: String, onChange: (String) -> Unit, label: String, type: KeyboardType, onGo: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        visualTransformation = if (!focused && value.length > 26) MiddleEllipsis else VisualTransformation.None,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { if (value.isNotBlank()) onGo() }),
        trailingIcon = {
            FilledIconButton(
                onClick = onGo,
                enabled = value.isNotBlank(),
                modifier = Modifier.padding(end = 6.dp).size(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = IconButtonDefaults.filledIconButtonColors(
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ),
            ) {
                // Named outright: the field's own icon colour would otherwise grey out the arrow.
                Icon(
                    Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Check it",
                    tint = if (value.isNotBlank()) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        colors = OutlinedTextFieldDefaults.colors(
            // No fill: a filled box shows as a patch behind the floating label.
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
        ),
    )
}

@Composable
private fun <T> Result(
    load: Load<T>,
    onSafe: () -> Unit,
    onDanger: () -> Unit,
    tone: (T) -> Tone,
    content: @Composable (T) -> Unit,
) {
    if (load is Load.Ready) {
        LaunchedEffect(load) {
            when (tone(load.value)) {
                Tone.Danger -> onDanger()
                Tone.Safe -> onSafe()
                else -> {}
            }
        }
    }
    AnimatedContent(
        load,
        transitionSpec = { (fadeIn() + slideInVertically { it / 8 }) togetherWith fadeOut() },
        label = "result",
    ) { l ->
        when (l) {
            is Load.Loading -> WavyProgress(Modifier.padding(vertical = 18.dp))
            is Load.Failed -> RevedCard { Text(l.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error) }
            is Load.Ready -> content(l.value)
            Load.Idle -> Spacer(Modifier.height(1.dp))
        }
    }
}

@Composable
private fun VerdictCard(tone: Tone, chip: String, title: String, detail: String?, onchain: Boolean = false, tell: Tell? = null, body: @Composable () -> Unit) {
    val c = toneColors(tone)
    RevedCard(Modifier.appear(), color = c.bg) {
        ToneChip(tone, chip)
        Spacer(Modifier.height(12.dp))
        Text(
            keepAddresses(title),
            style = when {
                title.any(Char::isDigit) -> MaterialTheme.typography.headlineSmall
                title.length > 48 -> MaterialTheme.typography.headlineMedium
                else -> MaterialTheme.typography.headlineLarge
            },
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            Text(keepAddresses(detail), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(12.dp))
        body()
        // A warning ends with something to do: send it to the person you'd ask anyway.
        if (tell != null && tone != Tone.Safe) {
            val context = LocalContext.current
            Spacer(Modifier.height(14.dp))
            // One danger action style across the app: filled, full width, in the card's tone.
            val (fill, ink) = toneAction(tone)
            PrimaryButton(
                tell.label,
                onClick = { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, tell.text), null)) },
                icon = Icons.Rounded.Share,
                container = fill,
                content = ink,
            )
        }
        Spacer(Modifier.height(12.dp))
        Attribution(onchain = onchain)
    }
}

/** What a warning's share button says, and the message it sends. */
private class Tell(val label: String, val text: String)

private fun tell(trusted: String, what: String) = Tell(
    if (trusted.isNotBlank()) "Tell $trusted" else "Send this to someone you trust",
    "Rede flagged this before I sent anything: $what If someone is pushing me to use it, please call me.",
)

@Composable
private fun PlatformCard(r: PlatformResult, trusted: String = "") {
    val chip = when (r.verdict) {
        "known_exchange" -> "Real exchange"
        "known_app" -> if (r.appKind == "wallet") "Real wallet" else "Real site"
        "impersonation" -> "Imitation"
        "lookalike" -> "Look-alike"
        "user_content" -> "Anyone can post"
        "not_tracked" -> "Unknown site"
        else -> "Can’t read that"
    }
    VerdictCard(r.tone, chip, r.headline, null, tell = tell(trusted, "${r.domain ?: "a site"}. ${r.headline}")) {
        r.domain?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.height(6.dp))
        r.reasons.forEachIndexed { i, reason ->
            ReasonRow(if (i == 0) r.tone else if (r.tone == Tone.Safe) Tone.Safe else Tone.Caution, reason)
        }
    }
}

/** A coin offered at the seller's price ("OTC", "presale"), beside CoinGecko's live price. */
@Composable
private fun OfferCard(r: OfferCheck, trusted: String = "") {
    val chip = when (r.verdict) {
        "below_market" -> "Below market"
        "above_market" -> "Over market"
        "unlisted" -> "Not listed"
        "off_market" -> "Off the price"
        "unverified" -> "Can’t verify"
        else -> "Market price"
    }
    val tone = r.tone
    val text = r.headline.replace(Regex("^[A-Z][a-z]+: "), "")
    val title = text.substringBefore(". ", text).let { if (it == text) it else "$it." }
    val rest = text.substringAfter(". ", "").takeIf { it.isNotBlank() }
    VerdictCard(tone, chip, title, null, tell = tell(trusted, text)) {
        r.symbol?.let { Text("$$it", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        rest?.let {
            Spacer(Modifier.height(6.dp))
            ReasonRow(tone, it)
        }
    }
}

/**
 * Seeker owners can report a scam site or address, and other people's checks then show how many
 * did. It takes a Genesis Token (one per phone) or 1,000 SKR. The API counts the two apart, since
 * one person can pass the same SKR between wallets.
 */
@Composable
private fun ReportRow(state: AppState, target: String, onReport: (String) -> Unit) {
    val seeker = (state.seeker as? Load.Ready)?.value
    val eligible = seeker != null && (seeker.genesisMint != null || seeker.skrAmount >= 1_000)
    Spacer(Modifier.height(12.dp))
    when (val r = state.report) {
        is Load.Ready -> Row(verticalAlignment = Alignment.Top) {
            Icon(Icons.Rounded.CheckCircle, null, modifier = Modifier.padding(top = 2.dp).size(18.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(8.dp))
            Text(r.value, style = MaterialTheme.typography.bodyMedium)
        }
        is Load.Failed -> Text(r.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        else -> if (eligible) {
            OutlinedButton(
                onClick = { onReport(target) },
                enabled = state.report !is Load.Loading,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = CircleShape,
            ) {
                Icon(Icons.Rounded.Flag, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (state.report is Load.Loading) "Reporting…" else "Report as a scam, as a Seeker owner", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        } else {
            Text(
                "Seeker owners, with a Genesis Token or 1,000 SKR, can report this as a scam so others see it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A token someone is pushing, read from CoinGecko's onchain data, or a wallet someone wants paid. */
@Composable
internal fun TokenCard(r: TokenCheck, trusted: String = "") {
    val chip = when (r.verdict) {
        "risky", "no_pools" -> "Risky token"
        "caution", "wallet_caution" -> "Be careful"
        "established" -> "Established token"
        "wallet_risky" -> "Risky wallet"
        "wallet" -> "A wallet"
        else -> "Not a token"
    }
    // A short serif verdict; the numbers live in the sans lines below, where they read as numbers.
    val title = when (r.verdict) {
        "risky", "no_pools" -> "Don’t buy this coin."
        "caution" -> "Go carefully with this coin."
        "established" -> "An established coin."
        "wallet_risky" -> "Don’t send to this wallet."
        "wallet_caution" -> "Go carefully with this wallet."
        "wallet" -> "A wallet, not a token."
        else -> "That isn’t a token."
    }
    val detail = if (r.risky) null else r.headline.replace(Regex("^[A-Z][a-z]+: "), "").removePrefix("A wallet, not a token. ")
    val what = r.symbol?.let { "$$it" } ?: if (r.isWallet) "a wallet" else "a token"
    VerdictCard(r.tone, chip, title, detail, onchain = true, tell = tell(trusted, "$what. ${r.headline}")) {
        Text(
            listOfNotNull(r.name, r.mint.take(4) + "…" + r.mint.takeLast(4)).joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(6.dp))
        r.signals.forEach { ReasonRow(it.tone, it.text) }
        if (r.risky) {
            Spacer(Modifier.height(8.dp))
            Text(if (r.isWallet) "If someone is rushing you to pay it, that’s the scam. Don’t send anything." else "If someone is rushing you to buy it, that’s the scam. Don’t send anything.", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ScreenshotPicker(onScreenshot: (Uri) -> Unit, onSample: () -> Unit, compact: Boolean) {
    val context = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(onScreenshot) }
    var photo by rememberSaveable { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) photo?.let(onScreenshot) }
    fun takePhoto() {
        val dir = File(context.cacheDir, "shots").apply { mkdirs() }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(dir, "photo.jpg"))
        photo = uri
        camera.launch(uri)
    }

    RevedCard {
        if (!compact) {
            Text("Shown someone’s profits?", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                "Fake platforms show made-up gains to get you to deposit. Choose one and Rede checks its prices against CoinGecko’s real history.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
        }
        PrimaryButton(
            if (compact) "Check another screenshot" else "Choose a screenshot",
            onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            icon = Icons.Rounded.Image,
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = ::takePhoto, modifier = Modifier.weight(1f).height(52.dp), shape = CircleShape) {
                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Camera", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
            OutlinedButton(onClick = onSample, modifier = Modifier.weight(1f).height(52.dp), shape = CircleShape) {
                Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Sample", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        if (!compact) {
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(
                    "The picture stays on your phone. Only the coin, prices and dates are checked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun ScreenshotCard(check: ScreenshotCheck) {
    val result = check.result
    if (result == null || result.results.isEmpty()) {
        RevedCard {
            Eyebrow("Nothing to check")
            Spacer(Modifier.height(8.dp))
            Text("Rede couldn’t find a coin with a price or a gain in ${check.source}.", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(
                "It looks for a coin like SOL or BTC next to things like \"Entry price 182.40\" or \"ROI +695%\". Crop out anything else and try again.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val worst = result.results.firstOrNull { it.verdict == result.verdict } ?: result.results.first()
    val chip = when (result.verdict) {
        "fake_price" -> "Fake price"
        "inflated_gain" -> "Made-up gain"
        "unknown_asset" -> "Unknown coin"
        "consistent" -> "Prices match"
        else -> "Can’t tell"
    }
    VerdictCard(result.tone, chip, verdictTitle(result.verdict), worst.headline) {
        Eyebrow("Read from ${check.source}")
        Spacer(Modifier.height(4.dp))
        result.results.forEach { ClaimRow(it) }
        if (result.verdict == "consistent") {
            Spacer(Modifier.height(6.dp))
            Text(
                "Real prices don’t make a platform real. Check the website it’s on, too.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private fun verdictTitle(v: String) = when (v) {
    "fake_price" -> "That price never happened."
    "inflated_gain" -> "Those profits are made up."
    "unknown_asset" -> "That coin isn’t real money."
    "consistent" -> "The prices are real."
    else -> "Rede couldn’t confirm this."
}

@Composable
private fun ClaimRow(c: ClaimCheck) {
    val r = c.read
    val shown = buildString {
        append(c.symbol ?: r.asset)
        append(" · ")
        append(r.label)
        r.price?.let { append(" ").append(price(it, r.currency)) }
        r.date?.let { append(" on ").append(day(it)) }
        if (r.price == null && r.since != null) append(" since ").append(day(r.since))
    }
    val real = when {
        c.low == null || c.high == null || c.currency == null -> null
        r.gainPct != null && c.changePct != null ->
            "CoinGecko: ${if (c.changePct >= 0) "+" else ""}${"%.1f".format(Locale.US, c.changePct)}% since ${c.from?.let { day(LocalDate.parse(it)) }}"
        else -> "CoinGecko: ${price(c.low, c.currency)} to ${price(c.high, c.currency)}" +
            if (c.from == c.to || r.date != null) " that day" else " since ${c.from?.let { day(LocalDate.parse(it)) }}"
    }
    ReasonRow(c.tone, if (real != null) "$shown\n$real" else shown)
}

private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

private fun day(d: LocalDate) = d.format(DAY)

/** Prices from 0.00004 to 90,000: keep four significant digits for small coins. */
internal fun price(amount: Double, currency: String): String {
    val f = NumberFormat.getNumberInstance(Locale.getDefault())
    when {
        amount >= 1000 -> f.maximumFractionDigits = 0
        amount >= 1 -> { f.minimumFractionDigits = 2; f.maximumFractionDigits = 2 }
        else -> f.maximumFractionDigits = (4 - kotlin.math.floor(kotlin.math.log10(amount)).toInt()).coerceIn(2, 10)
    }
    val symbol = when (currency.lowercase(Locale.ROOT)) {
        "usd" -> "$"; "eur" -> "€"; "gbp" -> "£"; "ngn" -> "₦"; "inr" -> "₹"; "jpy" -> "¥"
        else -> currency.uppercase(Locale.ROOT) + " "
    }
    return symbol + f.format(amount)
}

/** What Rede checked by itself as messages arrived, or how to turn that on. */
@Composable
private fun AutoChecks(guard: GuardStatus, onTurnOn: () -> Unit, compact: Boolean = false) {
    if (compact) {
        RevedCard(padding = 0.dp) {
            Row(Modifier.padding(start = 22.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Checked for you", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                ToneChip(if (guard.autoChecks) Tone.Safe else Tone.Neutral, if (guard.autoChecks) "On" else "Off", pill = true)
                if (!guard.autoChecks) TextButton(onClick = onTurnOn) { Text("Turn on") } else Spacer(Modifier.width(10.dp).height(48.dp))
            }
        }
        return
    }
    RevedCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Checked for you", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            ToneChip(if (guard.autoChecks) Tone.Safe else Tone.Neutral, if (guard.autoChecks) "On" else "Off", pill = true)
        }
        Spacer(Modifier.height(6.dp))
        when {
            !guard.autoChecks -> {
                Text(
                    "Rede can read chat and email notifications on this phone and check the links, coins and profits they bring.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                // Outlined: the filled button on this screen belongs to the check you came to do.
                OutlinedButton(onClick = onTurnOn, modifier = Modifier.fillMaxWidth().height(52.dp), shape = CircleShape, border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)) {
                    Text("Turn on automatic checks", style = MaterialTheme.typography.labelLarge)
                }
            }
            guard.scans.isEmpty() -> Text(
                "Nothing to check yet. When a message or a screenshot brings a link, a Solana address or a profit claim, the result shows here.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            else -> {
                Text(
                    "${countUp(guard.scanCount)} checked so far. Only a link’s site, a Solana address, or a coin with the price and date someone quoted left the phone.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                guard.scans.take(5).forEach { scan ->
                    val tone = if (scan.flagged) Tone.Danger else if (scan.headline.startsWith("This is the real")) Tone.Safe else Tone.Neutral
                    ScanRow(tone, scan.headline.removePrefix(scan.what + " ").replaceFirstChar { it.uppercase() }, "${scan.app} · ${scan.what} · ${ago(scan.at)}")
                }
            }
        }
        if (guard.autoChecks && !guard.pictures) {
            FilledTonalButton(onClick = onTurnOn, modifier = Modifier.padding(top = 8.dp).fillMaxWidth().height(44.dp)) { Text("Check new screenshots too") }
        }
    }
}

/** The verdict leads, tinted by its tone; where it came from sits under it. */
@Composable
private fun ScanRow(tone: Tone, verdict: String, source: String) {
    val c = toneColors(tone)
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Icon(c.icon, null, tint = c.fg, modifier = Modifier.padding(top = 1.dp).size(18.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            // Colour stays in the icon: a list of red sentences reads as alarm, not information.
            Text(
                keepAddresses(verdict),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(source, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

private fun ago(at: Long, now: Long = System.currentTimeMillis()): String {
    val min = (now - at).coerceAtLeast(0) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        min < 24 * 60 -> "${min / 60} h ago"
        else -> "${min / (24 * 60)} d ago"
    }
}

/** "4tiefphNHJ5y…Z5F4pump": the start and end of a long address, for display only. */
private object MiddleEllipsis : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val t = text.text
        val shown = t.take(12) + "\u2026" + t.takeLast(8)
        return TransformedText(
            AnnotatedString(shown),
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int) = offset.coerceAtMost(shown.length)
                override fun transformedToOriginal(offset: Int) = offset.coerceAtMost(t.length)
            },
        )
    }
}
