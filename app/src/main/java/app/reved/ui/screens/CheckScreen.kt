package app.reved.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.reved.AppState
import app.reved.Load
import app.reved.net.PlatformResult
import app.reved.net.Tone
import app.reved.net.TokenResult
import app.reved.ui.components.Attribution
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.PrimaryButton
import app.reved.ui.components.ReasonRow
import app.reved.ui.components.RevedCard
import app.reved.ui.components.ToneChip
import app.reved.ui.components.WavyProgress
import app.reved.ui.components.shortAddress
import app.reved.ui.components.toneColors
import app.reved.ui.rememberHaptics

@Composable
fun CheckScreen(
    state: AppState,
    mode: CheckMode,
    contentPadding: PaddingValues,
    onMode: (CheckMode) -> Unit,
    onCheckSite: (String) -> Unit,
    onCheckToken: (String) -> Unit,
) {
    val haptics = rememberHaptics()
    val keyboard = LocalSoftwareKeyboardController.current
    var site by rememberSaveable { mutableStateOf("") }
    var token by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(state.checkPrefill) {
        state.checkPrefill?.let { if (it.site) site = it.text else token = it.text }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
        Text("Reality check", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "If someone sent it to you and wants money, check it first.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Segmented(mode, onMode)
        Spacer(Modifier.height(18.dp))

        when (mode) {
            CheckMode.Site -> {
                InputField(site, { site = it }, "Paste the website address", KeyboardType.Uri) { keyboard?.hide(); onCheckSite(site) }
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Check this site", onClick = { keyboard?.hide(); onCheckSite(site) }, enabled = site.isNotBlank(), icon = Icons.Rounded.Search)
                Spacer(Modifier.height(20.dp))
                Result(state.platform, haptics::confirm, haptics::reject, { it.tone }) { PlatformCard(it) }
            }
            CheckMode.Token -> {
                InputField(token, { token = it }, "Token name, \$TICKER or address", KeyboardType.Text) { keyboard?.hide(); onCheckToken(token) }
                Spacer(Modifier.height(12.dp))
                PrimaryButton("Check this token", onClick = { keyboard?.hide(); onCheckToken(token) }, enabled = token.isNotBlank(), icon = Icons.Rounded.Search)
                Spacer(Modifier.height(20.dp))
                Result(state.token, haptics::confirm, haptics::reject, { it.tone }) { TokenCard(it) }
            }
            CheckMode.Screenshot -> RevedCard {
                Eyebrow("Coming in the next build")
                Spacer(Modifier.height(8.dp))
                Text("Share a \"profits\" screenshot to Reved", style = MaterialTheme.typography.headlineMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Reved reads the prices on the screen, on your phone, and compares them with CoinGecko's real price history.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Segmented(mode: CheckMode, onMode: (CheckMode) -> Unit) {
    val haptics = rememberHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(CheckMode.Site to "Site", CheckMode.Token to "Token", CheckMode.Screenshot to "Screenshot").forEach { (m, label) ->
            val sel = m == mode
            Text(
                label,
                modifier = Modifier
                    .weight(1f)
                    .clip(CircleShape)
                    .background(if (sel) MaterialTheme.colorScheme.surfaceContainerLowest else MaterialTheme.colorScheme.surfaceContainerHigh)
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
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onSearch = { if (value.isNotBlank()) onGo() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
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
private fun VerdictCard(tone: Tone, chip: String, title: String, detail: String?, onchain: Boolean = false, body: @Composable () -> Unit) {
    val c = toneColors(tone)
    RevedCard(color = c.bg) {
        ToneChip(tone, chip, Modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.6f), CircleShape))
        Spacer(Modifier.height(12.dp))
        Text(
            title,
            style = if (title.length > 48) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (detail != null) {
            Spacer(Modifier.height(8.dp))
            Text(detail, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.height(12.dp))
        body()
        Spacer(Modifier.height(10.dp))
        Attribution(onchain = onchain)
    }
}

@Composable
private fun PlatformCard(r: PlatformResult) {
    val chip = when (r.verdict) {
        "known_exchange" -> "Real exchange"
        "impersonation" -> "Imitation"
        "not_tracked" -> "Unknown site"
        else -> "Can't read that"
    }
    VerdictCard(r.tone, chip, r.headline, null) {
        r.domain?.let { Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Spacer(Modifier.height(6.dp))
        r.reasons.forEachIndexed { i, reason ->
            ReasonRow(if (i == 0) r.tone else if (r.tone == Tone.Safe) Tone.Safe else Tone.Caution, reason)
        }
    }
}

@Composable
private fun TokenCard(r: TokenResult) {
    val chip = when (r.verdict) {
        "listed" -> "Listed on CoinGecko"
        "impostor" -> "Fake copy"
        "high_risk" -> "High risk"
        "caution" -> "Be careful"
        else -> "Not found"
    }
    val title = when (r.verdict) {
        "impostor" -> "Fake ${r.symbol?.uppercase() ?: "token"}."
        "high_risk" -> "High risk."
        "caution" -> "Be careful."
        "listed" -> "Real, listed token."
        else -> "Not found."
    }
    VerdictCard(r.tone, chip, title, r.headline.removePrefix(title).trim().ifEmpty { null }, onchain = true) {
        if (r.symbol != null && r.address != null) {
            Text("${r.symbol} · ${shortAddress(r.address)}", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
        }
        r.signals.forEach { ReasonRow(it.tone, it.text) }
    }
}
