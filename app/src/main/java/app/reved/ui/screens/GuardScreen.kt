package app.reved.ui.screens

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import app.reved.net.Tone
import app.reved.ui.components.ToneChip
import app.reved.ui.components.MarkIcon
import app.reved.ui.components.appear
import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.ScreenShare
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.reved.GuardStatus
import app.reved.MainViewModel.Companion.SLOW_CHAT
import app.reved.check.PictureWatcher
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.PrimaryButton
import app.reved.ui.components.RevedCard
import app.reved.ui.theme.LocalVerdicts

/** Guard setup: each permission with why it's needed, the trusted person, and the Try-it panel. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuardScreen(
    guard: GuardStatus,
    contentPadding: PaddingValues,
    onBack: () -> Unit,
    onSwitch: (Boolean) -> Unit,
    onTrusted: (String, String) -> Unit,
    onSimulateCall: () -> Unit,
    onPreview: () -> Unit,
    onPermissionResult: () -> Unit,
    onSampleChat: () -> Unit = {},
    onClearChat: () -> Unit = {},
    slowDemo: Int? = null,
    onSlowChat: () -> Unit = {},
) {
    val context = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onPermissionResult() }
    fun open(action: String) = runCatching {
        context.startActivity(Intent(action, Uri.parse("package:${context.packageName}")))
    }.recoverCatching { context.startActivity(Intent(action)) }

    val allowUsage = { open(Settings.ACTION_USAGE_ACCESS_SETTINGS); Unit }
    val allowOverlay = { open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION); Unit }
    // Until the guard is on, its next move stays in reach at the bottom instead of below the fold.
    // It steps aside while the keyboard is up, so it never sits over the name being typed.
    val sticky = !guard.on && !WindowInsets.isImeVisible
    val bottom = contentPadding.calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = contentPadding.calculateTopPadding(), bottom = bottom + if (sticky) 100.dp else 0.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            // The same header as Breach alerts: back arrow above, title and intro on the cards' edge.
            IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            Text("Set up your guard", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(horizontal = 20.dp))
            Text(
                "Rede steps in when a wallet opens at a risky moment. Your calls, apps and messages stay on this phone. Only a link’s site, a Solana address, or a coin with the price and date someone quoted is sent to be checked.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 6.dp),
            )
        }
        item {
            RevedCard(Modifier.padding(horizontal = 20.dp).appear(0)) {
                // Steps 1 and 2 are the bottom bar's job; after them, the next required step gets the filled button.
                val next = if (!guard.ready) 0 else listOf(guard.usageAccess, guard.overlay, guard.notifications, guard.chats).indexOfFirst { !it } + 1
                Step(1, "See when a wallet opens", "Usage access: which app is in front, never the screen.", guard.usageAccess, next = next == 1, optional = false, onAllow = allowUsage)
                // Newer Android versions restrict usage access for downloaded apps too.
                if (!guard.usageAccess && Build.VERSION.SDK_INT >= 33) RestrictedSettingsHelp(step = 1)
                Step(2, "Show the pause", "Display over other apps.", guard.overlay, next = next == 2, optional = false, onAllow = allowOverlay)
                Step(3, "Keep the guard running", "A quiet notification while it’s on.", guard.notifications, next = next == 3, optional = false) {
                    if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                Step(4, "Check chats and email", "Notification access. Messages stay on the phone.", guard.chats, next = next == 4, optional = false, more = "Rede reads chat and email apps only, spots pushy messages on this phone, and checks links, tokens and quoted profits against CoinGecko by itself. Only a link’s site, a Solana address, or a coin with the price and date someone quoted leaves the phone. Never the message.") {
                    open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                }
                if (!guard.chats && Build.VERSION.SDK_INT >= 33 && guard.usageAccess) RestrictedSettingsHelp(step = 4)
                Step(5, "Check new screenshots", "Optional. Photo access. Pictures stay on the phone.", guard.pictures, next = next == 5, optional = true, more = "When you take a screenshot, download a picture or save one from WhatsApp, Telegram and the like, Rede reads its text on this phone and checks any profit, link or token in it. Camera photos are left alone.") {
                    ask.launch(PictureWatcher.permission)
                }
                Step(6, "Catch held calls too", "Optional. Phone state.", guard.phone, next = next == 6, optional = true, more = "Rede already notices calls from the phone’s sound mode. This adds calls on hold.") {
                    ask.launch(Manifest.permission.READ_PHONE_STATE)
                }
            }
        }
        item { TrustedCard(guard, onTrusted, Modifier.padding(horizontal = 20.dp).appear(1)) }
        if (guard.remoteAccess.isNotEmpty()) item { RemoteAccessCard(guard.remoteAccess, Modifier.padding(horizontal = 20.dp)) }
        if (guard.on) item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                PrimaryButton("Switch the guard off", onClick = { onSwitch(false) }, icon = MarkIcon)
            }
        }
        item { TryIt(guard, onSimulateCall, onPreview, onSampleChat, onClearChat, slowDemo, onSlowChat, Modifier.padding(horizontal = 20.dp).appear(3)) }
    }
    if (sticky) {
        val fade = with(LocalDensity.current) { 36.dp.toPx() }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                // A tall fade, so whatever scrolls under it dissolves instead of being cut off.
                .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background), endY = fade))
                .padding(start = 20.dp, end = 20.dp, top = 40.dp, bottom = bottom),
        ) {
            PrimaryButton(
                when {
                    guard.ready -> "Switch the guard on"
                    !guard.usageAccess -> "Allow step 1"
                    else -> "Allow step 2"
                },
                onClick = {
                    when {
                        guard.ready -> onSwitch(true)
                        !guard.usageAccess -> allowUsage()
                        else -> allowOverlay()
                    }
                },
                icon = MarkIcon,
            )
        }
    }
    }
}

/**
 * Android 13 and later grey out notification access, and on newer versions usage access too, for
 * apps installed outside a store, until "Allow restricted settings" is turned on in the app's info
 * page. One switch there unlocks both. Sideloaded judges and testers hit this.
 */
@Composable
private fun RestrictedSettingsHelp(step: Int) {
    val context = LocalContext.current
    Column(
        Modifier
            .padding(start = 42.dp, bottom = 6.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(14.dp),
    ) {
        Text("Is the switch greyed out?", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Android blocks some settings for apps installed from a file. Try the switch once, then open Rede’s app info, " +
                "tap the \u22ee menu in the corner and choose \u201cAllow restricted settings\u201d. Come back and try step $step again. " +
                "This unlocks steps 1 and 4 together.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(
            onClick = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            contentPadding = PaddingValues(0.dp),
        ) { Text("Open Rede’s app info") }
    }
}

@Composable
private fun Step(n: Int, title: String, why: String, done: Boolean, next: Boolean = false, optional: Boolean = false, more: String? = null, onAllow: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.padding(vertical = 8.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(if (done) MaterialTheme.colorScheme.primary else Color.Transparent)
                .then(if (done) Modifier else Modifier.border(1.5.dp, MaterialTheme.colorScheme.outline, CircleShape)),
            contentAlignment = Alignment.Center,
        ) {
            // The number stays on every step, so the list reads 1 to 6. Done fills it green.
            Text("$n", style = MaterialTheme.typography.labelLarge, color = if (done) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.width(12.dp))
        // The whole description toggles "Why?", so the target is the size of the text, not one small word.
        Column(
            Modifier
                .weight(1f)
                // No clip and no ripple box: a clipped corner cut the first letter of wrapped lines.
                .then(
                    if (more != null) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = if (open) "Hide why" else "Why this step",
                        ) { open = !open }
                    } else {
                        Modifier
                    },
                ),
        ) {
            Spacer(Modifier.height(5.dp))
            Text(title, style = MaterialTheme.typography.titleSmall)
            // "Why?" runs on from the description instead of floating on a line of its own.
            val link = MaterialTheme.colorScheme.primary
            Text(
                buildAnnotatedString {
                    append(why)
                    if (more != null) {
                        append(" ")
                        withLink(LinkAnnotation.Clickable("why", TextLinkStyles(SpanStyle(color = link, fontWeight = FontWeight.SemiBold))) { open = !open }) {
                            append(if (open) "Hide" else "Why?")
                        }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (more != null && open) {
                Spacer(Modifier.height(4.dp))
                Text(more, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.width(8.dp))
        // Same width either way, so the right-hand column lines up.
        Box(Modifier.width(96.dp).align(Alignment.CenterVertically), contentAlignment = Alignment.CenterEnd) {
            if (done) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Allowed", style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp), color = MaterialTheme.colorScheme.primary)
                }
            } else {
                // One pill for every step still to allow; the next required one is filled.
                when {
                    next -> Button(onClick = onAllow, modifier = Modifier.fillMaxWidth().height(40.dp)) { Text("Allow") }
                    // Optional steps ask for less attention than the ones the guard needs.
                    optional -> TextButton(onClick = onAllow, modifier = Modifier.height(40.dp)) { Text("Allow") }
                    else -> FilledTonalButton(onClick = onAllow, modifier = Modifier.fillMaxWidth().height(40.dp)) { Text("Allow") }
                }
            }
        }
    }
}

@Composable
private fun TrustedCard(guard: GuardStatus, onSave: (String, String) -> Unit, modifier: Modifier) {
    var name by remember(guard.trustedName) { mutableStateOf(guard.trustedName) }
    var phone by remember(guard.trustedPhone) { mutableStateOf(guard.trustedPhone) }
    RevedCard(modifier) {
        Eyebrow("Your trusted person")
        Spacer(Modifier.height(4.dp))
        Text(
            "The warning offers to call them first. Pick someone calm who knows a little about crypto.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            phone, { phone = it }, label = { Text("Phone number") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        if (name != guard.trustedName || phone != guard.trustedPhone) {
            TextButton(onClick = { onSave(name, phone) }, modifier = Modifier.align(Alignment.End)) { Text("Save") }
        }
    }
}

/** Remote-control apps that are installed right now. */
@Composable
fun RemoteAccessCard(apps: Map<String, String>, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val v = LocalVerdicts.current
    RevedCard(modifier, color = v.dangerContainer) {
        // The same anatomy as every danger card: chip, serif headline, body, one filled action.
        ToneChip(Tone.Danger, "Remote control app", icon = Icons.Rounded.ScreenShare)
        Spacer(Modifier.height(12.dp))
        Text("Someone could control this phone.", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(8.dp))
        Text(
            "${apps.values.joinToString(" and ")} lets another person see and use this phone. Scammers ask people to install it. If a stranger asked you to, remove it.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(14.dp))
        apps.forEach { (pkg, appName) ->
            // The same filled, full-width red action as every other danger card.
            PrimaryButton(
                "Review $appName",
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                },
                container = v.danger,
                content = v.onDanger,
            )
        }
    }
}

@Composable
private fun TryIt(
    guard: GuardStatus,
    onSimulateCall: () -> Unit,
    onPreview: () -> Unit,
    onSampleChat: () -> Unit,
    onClearChat: () -> Unit,
    slowDemo: Int?,
    onSlowChat: () -> Unit,
    modifier: Modifier,
) {
    val simulating = guard.simulatedCallUntil > System.currentTimeMillis()
    RevedCard(modifier, color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Science, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Eyebrow("Try it · demo")
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "No second phone needed. A simulated call runs the same checks as a real one and is labelled as a demo on the warning.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        // The pause needs the guard running; starting a simulated call switches it on.
        FilledTonalButton(onClick = onSimulateCall, enabled = !simulating && (guard.on || guard.ready), modifier = Modifier.fillMaxWidth()) {
            Text(
                when {
                    simulating && guard.on -> "Simulated call on. Now open a wallet."
                    !guard.on && !guard.ready -> "Allow steps 1 and 2 first"
                    guard.on -> "Simulate a call for 2 minutes"
                    else -> "Switch the guard on and simulate a call"
                },
            )
        }
        Spacer(Modifier.height(8.dp))
        FilledTonalButton(onClick = onSampleChat, modifier = Modifier.fillMaxWidth()) { Text("Try a sample scam message") }
        Spacer(Modifier.height(8.dp))
        val running = slowDemo != null && slowDemo < SLOW_CHAT.size
        FilledTonalButton(onClick = onSlowChat, enabled = !running, modifier = Modifier.fillMaxWidth()) {
            Text(if (running) "Message ${slowDemo!! + 1} of ${SLOW_CHAT.size} arriving…" else "Try a slow scam, three messages")
        }
        if (slowDemo != null) {
            SLOW_CHAT.take(slowDemo).forEachIndexed { i, m ->
                Text(
                    "${i + 1}. \u201c$m\u201d",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            if (!running) {
                Text(
                    "None of these is a scam alone. Together they’re how pig-butchering scams open, so Rede warned on the third.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
        guard.lastChat?.let { chat ->
            Text(
                "Caught: $chat",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
            TextButton(onClick = onClearChat) { Text("Forget this message") }
        }
        guard.lastScan?.let { scan ->
            Text(
                "Checked automatically (${guard.scanCount} so far): $scan",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (guard.wallets.isNotEmpty()) {
            Text(
                "Watching: ${guard.wallets.joinToString()}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        TextButton(onClick = onPreview, modifier = Modifier.fillMaxWidth()) { Text("Preview the warning") }
    }
}
