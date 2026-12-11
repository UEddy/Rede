package app.reved.ui.screens

import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.OutlinedButton
import app.reved.ui.components.toneAction
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.HorizontalDivider
import app.reved.ui.components.PrimaryButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import app.reved.ui.components.Pulse
import app.reved.ui.components.appear
import app.reved.net.SeekerStatus
import app.reved.net.Tone
import app.reved.ui.components.toneColors
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import app.reved.AppState
import app.reved.GuardStatus
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import app.reved.Load
import app.reved.ui.components.Attribution
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.RevedCard
import app.reved.ui.components.WavyProgress
import app.reved.ui.components.formatMoney
import app.reved.ui.components.shortAddress
import app.reved.ui.rememberHaptics
import app.reved.ui.theme.LocalForest
import app.reved.ui.theme.Serif

enum class CheckMode { Site, Screenshot }

@Composable
fun HomeScreen(
    state: AppState,
    contentPadding: PaddingValues,
    onRefresh: () -> Unit,
    onCheck: (CheckMode) -> Unit,
    onSignIn: () -> Unit = {},
    onGuard: () -> Unit = {},
    onAlerts: () -> Unit = {},
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("reved", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                state.address?.let {
                    Row(
                        Modifier
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(Modifier.width(8.dp))
                        // Capped near 14sp at large font sizes, so the chip never outweighs the wordmark.
                        val d = androidx.compose.ui.platform.LocalDensity.current
                        Text(shortAddress(it), style = MaterialTheme.typography.labelMedium.copy(fontSize = (12f * minOf(d.fontScale, 1.17f) / d.fontScale).sp))
                    }
                }
            }
        }
        val alertOnPhone = (state.alerts as? Load.Ready)?.value?.alerts?.any { it.onPhone } == true
        val fakeSkr = (state.seeker as? Load.Ready)?.value?.lookalikes?.isNotEmpty() == true
        // "A quiet week" only when nothing on Home says otherwise.
        val news = state.week.caught > 0 || state.week.paused > 0
        val quiet = !news && !alertOnPhone && !fakeSkr && state.guard.remoteAccess.isEmpty()
        item { GuardCard(state.guard, onGuard, Modifier.padding(horizontal = 20.dp).appear(0), week = state.week.headline.takeIf { state.guard.on && quiet }) }
        val urgent = (state.alerts as? Load.Ready)?.value?.alerts?.any { it.onPhone } == true
        // A fake SKR already in the wallet is the most urgent thing on Home, so it comes straight after the guard.
        (state.seeker as? Load.Ready)?.value?.takeIf { it.lookalikes.isNotEmpty() }?.let { seeker ->
            item { SeekerCard(seeker, Modifier.padding(horizontal = 20.dp).appear(1), credit = false) }
        }
        if (urgent) item { SafetyNewsCard(state.alerts, onAlerts, Modifier.padding(horizontal = 20.dp).appear(1)) }
        if (state.guard.on && news) item { WeeklyCard(state.week, Modifier.padding(horizontal = 20.dp).appear(1)) }
        if (state.guard.remoteAccess.isNotEmpty()) {
            item { RemoteAccessCard(state.guard.remoteAccess, Modifier.padding(horizontal = 20.dp).appear(1)) }
        }
        item {
            if (state.signedIn) {
                WalletCard(state, onRefresh, Modifier.padding(horizontal = 20.dp).appear(2))
            } else {
                RevedCard(Modifier.padding(horizontal = 20.dp).appear(2), color = MaterialTheme.colorScheme.primaryContainer, onClick = onSignIn) {
                    Eyebrow("What a scammer is after", color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f))
                    Spacer(Modifier.height(6.dp))
                    Text("Sign in to see what’s at stake", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "reved shows your wallet’s value in your currency, so a warning means something.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                    )
                }
            }
        }
        // With a fake SKR, the Seeker card already sits up top beside the warning.
        (state.seeker as? Load.Ready)?.value?.takeIf { it.lookalikes.isEmpty() }?.let { seeker ->
            item { SeekerCard(seeker, Modifier.padding(horizontal = 20.dp).appear(3), credit = false, showFake = false) }
        }
        if (!urgent) item { SafetyNewsCard(state.alerts, onAlerts, Modifier.padding(horizontal = 20.dp).appear(4)) }
        item {
            Text(
                "Something feel off?",
                style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 30.sp),
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
            )
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp).appear(5), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CheckTile(Icons.Rounded.Language, "Is this trading site real?", "Against CoinGecko’s list of exchanges") { onCheck(CheckMode.Site) }
                CheckTile(Icons.Rounded.Screenshot, "Are these profits real?", "Screenshot prices against real history") { onCheck(CheckMode.Screenshot) }
            }
        }
        item {
            // One CoinGecko credit for every price on Home.
            Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) { Attribution() }
        }
    }
}

@Composable
private fun GuardCard(guard: GuardStatus, onOpen: () -> Unit, modifier: Modifier = Modifier, week: String? = null) {
    val forest = LocalForest.current
    val now = System.currentTimeMillis()
    val (title, detail) = when {
        guard.coolOffUntil > now -> {
            val left = (guard.coolOffUntil - now) / 60_000 + 1
            "Cool-off on" to "Your wallets show a pause for about $left more minute${if (left == 1L) "" else "s"}. You chose this so nobody could rush you."
        }
        guard.on && !guard.ready -> "Needs attention" to "A permission was turned off, so the guard can’t see your wallet open. Tap to fix it."
        guard.on -> "On" to when (guard.wallets.size) {
            0 -> "No wallet app found yet. reved will watch any wallet you install."
            else -> "Watching ${guard.wallets.let { if (it.size > 1) it.dropLast(1).joinToString() + " and " + it.last() else it.first() }}. reved steps in if one opens during a call or after a pushy message."
        }
        else -> "Not switched on yet" to "reved can step in when your wallet opens during a call, after a remote-control app or after a pushy message. Setup takes a minute."
    }
    // At night a faint mint edge keeps the deep green card from sinking into the page.
    val night = MaterialTheme.colorScheme.background.luminance() < 0.5f
    RevedCard(
        if (night) modifier.border(1.dp, forest.accent.copy(alpha = 0.24f), MaterialTheme.shapes.large) else modifier,
        color = forest.bg,
        onClick = onOpen,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pulse(active = guard.on && guard.ready, color = forest.accent, size = 56.dp, modifier = Modifier.padding(end = 0.dp)) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(forest.accent.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Shield, null, tint = forest.accent) }
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Eyebrow("Pressure guard", color = forest.accent)
                Text(title, style = MaterialTheme.typography.titleLarge, color = forest.fg)
            }
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = forest.fg.copy(alpha = 0.7f))
        }
        Spacer(Modifier.height(12.dp))
        Text(detail, style = MaterialTheme.typography.bodyMedium, color = forest.fg.copy(alpha = 0.8f))
        week?.let {
            HorizontalDivider(Modifier.padding(vertical = 12.dp), color = forest.fg.copy(alpha = 0.14f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, tint = forest.accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = forest.fg)
            }
        }
    }
}

@Composable
private fun WalletCard(state: AppState, onRefresh: () -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    RevedCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow("What a scammer is after")
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { haptics.tick(); onRefresh() }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Refresh, "Refresh value", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        AnimatedContent(state.wallet, label = "wallet") { w ->
            Column {
                when (w) {
                    is Load.Ready -> {
                        Text(
                            formatMoney(w.value.total, w.value.currency),
                            style = MaterialTheme.typography.displayMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            buildString {
                                append("%.3f SOL".format(w.value.sol))
                                val others = (w.value.tokens - 1).coerceAtLeast(0)
                                if (others > 0) append(" and $others other token${if (others == 1) "" else "s"}")
                                append(" on Solana mainnet")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    is Load.Failed -> Text(
                        w.message,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = Serif, fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    else -> WavyProgress(Modifier.padding(vertical = 26.dp))
                }
            }
        }
    }
}

/** Seeker Genesis Token, SKR in your currency, and a separate warning card if the wallet holds fake SKR. */
@Composable
fun SeekerCard(seeker: SeekerStatus, modifier: Modifier = Modifier, credit: Boolean = true, showFake: Boolean = true, showSeeker: Boolean = true) {
    val fake = seeker.lookalikes.firstOrNull()?.takeIf { showFake }
    Column(modifier) {
        if (fake != null) {
            val danger = toneColors(Tone.Danger)
            RevedCard(color = danger.bg) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Eyebrow("Fake SKR in this wallet", color = danger.fg)
                }
                Spacer(Modifier.height(8.dp))
                Text("This SKR is fake.", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "\u201c${fake.name}\u201d uses the symbol ${fake.symbol}, but its address is ${shortAddress(fake.mint)}. Real SKR is ${shortAddress(SeekerStatus.SKR_MINT)}. " +
                        "Don’t swap it, and ignore any site that asks you to claim or verify it.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                var how by rememberSaveable { mutableStateOf(false) }
                Spacer(Modifier.height(10.dp))
                if (how) {
                    Text(
                        "Open your wallet’s token list, find ${fake.symbol} with the address above and hide it. Hiding is free and sends nothing.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    // A how-to, not an emergency: outlined, in the card's red.
                    OutlinedButton(
                        onClick = { how = true },
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                        shape = CircleShape,
                        border = BorderStroke(1.5.dp, danger.fg),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = danger.fg),
                    ) { Text("How to hide it", style = MaterialTheme.typography.labelLarge) }
                }
            }
            if (showSeeker) Spacer(Modifier.height(12.dp))
        }
        if (showSeeker) RevedCard {
            Eyebrow("Seeker")
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (seeker.genesisMint != null) Icons.Rounded.Verified else Icons.Rounded.Info,
                    null,
                    tint = if (seeker.genesisMint != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        if (seeker.genesisMint != null) "Seeker Genesis Token${seeker.memberNumber?.let { " #$it" } ?: ""}" else "No Seeker Genesis Token in this wallet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (seeker.genesisMint != null) {
                        Text("Checked on Solana: mint authority, metadata and group all match", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("Real SKR", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.Bottom) {
                Text("%,.0f SKR".format(seeker.skrAmount), style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.width(10.dp))
                seeker.skrValue?.let {
                    Text(formatMoney(it, seeker.currency), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            if (credit) {
                Spacer(Modifier.height(10.dp))
                Attribution()
            }
        }
    }
}

private fun short(a: String) = "${a.take(4)}\u2026${a.takeLast(4)}"

@Composable
private fun CheckTile(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    RevedCard(onClick = onClick, padding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(46.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer) }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
        }
    }
}
