package app.reved.ui.screens

import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.material3.FilterChip
import app.reved.ui.components.appear
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import app.reved.ui.theme.tightHyphens
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.reved.AppState
import app.reved.Load
import app.reved.VaultUi
import app.reved.net.Tone
import app.reved.net.VaultState
import app.reved.net.Withdrawal
import app.reved.ui.components.Attribution
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.PrimaryButton
import app.reved.ui.components.RevedCard
import app.reved.ui.components.ToneChip
import app.reved.ui.components.WavyProgress
import app.reved.ui.components.formatMoney
import app.reved.ui.components.shortAddress
import app.reved.ui.components.toneColors
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import app.reved.ui.components.ActionMessage
import androidx.compose.ui.text.style.TextOverflow
import java.util.Locale

/**
 * F8: the same pause as the guard, for savings, enforced on-chain. Every withdrawal waits, and
 * the trusted person can cancel it from their own phone.
 */
@Composable
fun VaultScreen(
    state: AppState,
    contentPadding: PaddingValues,
    onCreate: (trustedKey: String, useRevedKey: Boolean, waitSeconds: Int) -> Unit = { _, _, _ -> },
    onDeposit: (amount: String) -> Unit = {},
    onWithdraw: (amount: String, to: String) -> Unit = { _, _ -> },
    onSend: (Int) -> Unit = {},
    onTryEarly: (Int) -> Unit = {},
    onCancel: (index: Int, asTrusted: Boolean) -> Unit = { _, _ -> },
    onCancelGuarded: (Int) -> Unit = {},
    onRefresh: () -> Unit = {},
    onDismissMessage: () -> Unit = {},
    clock: () -> Long = { System.currentTimeMillis() / 1000 },
) {
    val v = state.vault
    val trusted = state.guard.trustedName.ifBlank { "your trusted person" }
    // A one-second tick for the countdowns; the API is asked again every few seconds while one runs.
    var now by remember { mutableLongStateOf(clock() + v.clockOffset) }
    val waiting = (v.state as? Load.Ready)?.value?.withdrawals?.any { it.status == "waiting" } == true
    LaunchedEffect(waiting, v.clockOffset) {
        var n = 0
        while (true) {
            now = clock() + v.clockOffset
            delay(1000)
            if (waiting && ++n % 5 == 0) onRefresh()
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(contentPadding)
            .padding(horizontal = 20.dp),
    ) {
        Text(tightHyphens("Cool-off vault"), style = MaterialTheme.typography.displaySmall)
        // The pitch is for people without a vault; once there is one, the vault itself comes first.
        if (v.state !is Load.Ready) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Scams work by rushing you. Savings here can't be rushed: every withdrawal waits, and $trusted can cancel it from their own phone.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(20.dp))

        GuardedCard(v, now, onCancelGuarded)

        when {
            v.multisig == null -> CreateCard(state, trusted, onCreate)
            v.state is Load.Ready -> {
                val s = (v.state as Load.Ready).value
                BalanceCard(s, state.guard.trustedName.ifBlank { "Trusted person" }, v)
                Spacer(Modifier.height(14.dp))
                s.withdrawals.forEach { w ->
                    WithdrawalCard(w, s, now, trusted, v.demoTrusted, state.apiBase, onSend, onTryEarly, onCancel)
                    Spacer(Modifier.height(14.dp))
                }
                WithdrawCard(state, v.busy, onWithdraw)
                Spacer(Modifier.height(14.dp))
                DepositCard(v.busy, onDeposit)
            }
            v.state is Load.Failed -> RevedCard {
                Text((v.state as Load.Failed).message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                TextButton(onClick = onRefresh) { Text("Try again") }
            }
            else -> WavyProgress(Modifier.padding(vertical = 18.dp))
        }
        if (v.busy) WavyProgress(Modifier.padding(vertical = 12.dp))
        Spacer(Modifier.height(14.dp))
        HowItWorks(v.myKey)
        // Room for the message card, so it never hides the last thing on the page.
        Spacer(Modifier.height(if (v.message != null) 96.dp else 24.dp))
    }
    ActionMessage(
        v.message, onDismissMessage,
        Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = contentPadding.calculateBottomPadding() + 8.dp, start = 16.dp, end = 16.dp),
    )
    }
}

@Composable
private fun CreateCard(state: AppState, trusted: String, onCreate: (String, Boolean, Int) -> Unit) {
    var friendKey by rememberSaveable { mutableStateOf("") }
    var wait by rememberSaveable { mutableIntStateOf(120) }
    RevedCard {
        Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(10.dp))
        Text("Put savings where pressure can't reach", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(8.dp))
        Text(
            "A Squads vault your wallet owns, with 0.05 free test SOL on devnet. The wait is enforced on-chain: nobody can skip it, reved included.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(14.dp))
        Eyebrow("How long a withdrawal waits")
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(120 to "2 min, to try it", 86_400 to "24 hours, for real").forEach { (secs, label) ->
                FilterChip(
                    selected = wait == secs,
                    onClick = { wait = secs },
                    label = { Text(label, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                    leadingIcon = if (wait == secs) { { Icon(Icons.Rounded.Check, null, Modifier.size(16.dp)) } } else null,
                    shape = CircleShape,
                    modifier = Modifier.weight(1f).height(44.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = friendKey,
            onValueChange = { friendKey = it.trim() },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Trusted person's reved key (optional)") },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = Color.Transparent, focusedContainerColor = Color.Transparent),
        )
        Text(
            "They'll find it at the bottom of their Vault tab. Leave it empty to try a stand-in.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp),
        )
        Spacer(Modifier.height(14.dp))
        PrimaryButton(
            if (state.signedIn) "Make my vault" else "Sign in to make a vault",
            onClick = { onCreate(friendKey, false, wait) },
            enabled = state.signedIn && !state.vault.busy,
            icon = Icons.Rounded.Lock,
        )
        Text(
            "Holding a Seeker Genesis Token or 1,000 SKR moves you ahead of the daily limit.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 10.dp),
        )
        if (state.vault.walletNeedsDevnet) {
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = { onCreate(friendKey, true, wait) }, enabled = !state.vault.busy, modifier = Modifier.fillMaxWidth()) {
                Text("Use a reved key on this phone instead")
            }
            Text(
                "Good for trying it. That key stays on this phone, so a lost phone means a lost vault. For real savings, let your wallet own it.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DepositCard(busy: Boolean, onDeposit: (String) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("0.1") }
    RevedCard {
        Text("Add SOL from your wallet", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Text(
            "Your wallet signs it, and reved pays the network fee. Free devnet SOL is at faucet.solana.com.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Amount in SOL") }, singleLine = true,
            shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Add to my vault", onClick = { onDeposit(amount) }, enabled = !busy)
    }
}

@Composable
private fun BalanceCard(s: VaultState, trustedName: String, v: VaultUi) {
    val demoTrusted = v.demoTrusted
    val uri = LocalUriHandler.current
    RevedCard(Modifier.appear(0), color = MaterialTheme.colorScheme.primaryContainer) {
        Eyebrow("In your vault", color = MaterialTheme.colorScheme.onPrimaryContainer)
        Spacer(Modifier.height(6.dp))
        Text(String.format(Locale.US, "%.4f SOL", s.sol), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
        if (s.value != null && s.currency != null) {
            // Devnet SOL has no value: show what the same amount of real SOL is worth.
            Text(
                "Test SOL. The same in real SOL: ${formatMoney(s.value, s.currency)}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Fact("Owner", if (v.ownerIsWallet) "Your wallet · ${shortAddress(v.owner ?: "")}" else "A reved key on this phone")
        Fact("Wait before it leaves", waitText(s.timeLock))
        Fact("Can cancel", if (demoTrusted) "$trustedName (stand-in on this phone)" else "$trustedName · ${shortAddress(s.trusted ?: "")}")
        Fact("Squads v4 vault", shortAddress(s.vault) + " · devnet")
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Pulled left by the button's own padding so the link lines up with the text above.
            TextButton(onClick = { uri.openUri("https://explorer.solana.com/address/${s.vault}?cluster=devnet") }, modifier = Modifier.offset(x = (-12).dp)) {
                Icon(Icons.Rounded.OpenInNew, null, Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("See it on Solana Explorer")
            }
        }
        if (s.value != null) Attribution()
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.86f), modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

private fun waitText(seconds: Int) = when {
    seconds >= 3600 -> "${seconds / 3600} hours"
    seconds >= 60 -> "${seconds / 60} minutes (demo)"
    else -> "$seconds seconds"
}

private fun countdown(left: Long): String = "%d:%02d".format(Locale.US, left / 60, left % 60)

@Composable
private fun WithdrawalCard(
    w: Withdrawal,
    s: VaultState,
    now: Long,
    trusted: String,
    demoTrusted: Boolean,
    apiBase: String,
    onSend: (Int) -> Unit,
    onTryEarly: (Int) -> Unit,
    onCancel: (Int, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val amount = w.lamports?.let { String.format(Locale.US, "%.4f SOL", it / 1e9) } ?: "SOL"
    val left = (w.readyAt ?: now) - now
    val status = if (w.status == "waiting" && left <= 0) "ready" else w.status
    val tone = when (status) {
        "waiting" -> Tone.Caution
        "ready" -> Tone.Neutral
        "sent" -> Tone.Safe
        else -> Tone.Neutral
    }
    RevedCard(Modifier.appear(1), color = toneColors(tone).bg) {
        ToneChip(
            tone,
            when (status) {
                "waiting" -> "Waiting"
                "ready" -> "Ready to send"
                "sent" -> "Sent"
                "cancelled" -> "Cancelled"
                else -> "Not approved"
            },
            // A wait you chose is a timer, not a warning.
            icon = if (status == "waiting") Icons.Rounded.HourglassTop else null,
        )
        Spacer(Modifier.height(10.dp))
        if (w.isTransfer) {
            Text("Withdraw $amount", style = MaterialTheme.typography.headlineMedium)
            w.to?.let { Text("To ${shortAddress(it)}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(4.dp))
        } else {
            Text("A change to this vault", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "It would ${w.change ?: "change the vault's settings"}. reved didn't start it: it came from the owner's wallet in another app.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        when (status) {
            "waiting" -> {
                Spacer(Modifier.height(8.dp))
                Text(countdown(left), style = MaterialTheme.typography.displayMedium)
                Text(
                    "Squads won't release it before then. If someone is pushing you, this is the time to call $trusted.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(12.dp))
                // The one filled button on the card, in the card's own amber.
                val amber = toneColors(Tone.Caution)
                val darkUi = MaterialTheme.colorScheme.background.luminance() < 0.5f
                PrimaryButton(
                    "Tell $trusted",
                    onClick = {
                        val link = apiBase.trimEnd('/') + "/v/" + s.multisig
                        val text = "I started a withdrawal of $amount from my reved vault. If anyone is pressuring me, please cancel it before the wait ends: $link"
                        context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
                    },
                    icon = Icons.Rounded.Share,
                    container = amber.fg,
                    content = if (darkUi) Color(0xFF2E1F00) else Color.White,
                )
                Spacer(Modifier.height(8.dp))
                TextButton(
                    onClick = { onCancel(w.index, false) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.textButtonColors(contentColor = amber.fg),
                ) { Text("Cancel it myself") }
                // Demo controls, set apart: play the trusted person, or watch Squads refuse an early send.
                if (demoTrusted || w.isTransfer) {
                    Spacer(Modifier.height(10.dp))
                    val edge = amber.fg.copy(alpha = 0.45f)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .drawBehind {
                                drawRoundRect(
                                    edge,
                                    cornerRadius = CornerRadius(16.dp.toPx()),
                                    style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))),
                                )
                            }
                            .padding(12.dp),
                    ) {
                        Text("Demo · try it without the real people", style = MaterialTheme.typography.labelMedium, color = amber.fg)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val tonal = ButtonDefaults.filledTonalButtonColors(containerColor = amber.fg.copy(alpha = 0.14f), contentColor = amber.fg)
                            if (demoTrusted) FilledTonalButton(onClick = { onCancel(w.index, true) }, colors = tonal, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                Text("Cancel as $trusted", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (w.isTransfer) FilledTonalButton(onClick = { onTryEarly(w.index) }, colors = tonal, modifier = Modifier.weight(1f).heightIn(min = 44.dp)) {
                                Text("Send early", maxLines = 1)
                            }
                        }
                    }
                }
            }
            "ready" -> {
                Spacer(Modifier.height(8.dp))
                if (w.isTransfer) {
                    Text("The wait is over and nobody cancelled. Still sure?", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    PrimaryButton("Send $amount", onClick = { onSend(w.index) })
                } else {
                    Text("The wait is over. Run it from the app that started it, or cancel it here.", style = MaterialTheme.typography.bodyMedium)
                }
                TextButton(onClick = { onCancel(w.index, false) }, modifier = Modifier.fillMaxWidth()) { Text("Cancel instead") }
            }
            "cancelled" -> Text("The SOL stayed in the vault.", style = MaterialTheme.typography.bodyMedium)
            "sent" -> Text("It left the vault after the full wait.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun WithdrawCard(state: AppState, busy: Boolean, onWithdraw: (String, String) -> Unit) {
    var amount by rememberSaveable { mutableStateOf("0.01") }
    var to by rememberSaveable { mutableStateOf("") }
    RevedCard {
        Text("Take some out", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Amount in SOL") }, singleLine = true,
            shape = MaterialTheme.shapes.medium, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            to, { to = it.trim() }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.medium,
            label = { Text("Send to") },
            placeholder = { Text(state.address?.let { "Your wallet, ${shortAddress(it)}" } ?: "A Solana address") },
        )
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Start the wait", onClick = { onWithdraw(amount, to) }, enabled = !busy)
    }
}

/** Someone's "please cancel" link opened on this phone: you're their trusted person. */
@Composable
private fun GuardedCard(v: VaultUi, now: Long, onCancelGuarded: (Int) -> Unit) {
    val g = v.guarded
    if (g is Load.Idle) return
    RevedCard(Modifier.appear(1), color = toneColors(Tone.Caution).bg) {
        Eyebrow("You're their trusted person")
        Spacer(Modifier.height(6.dp))
        when (g) {
            is Load.Ready -> {
                val pending = g.value.withdrawals.filter { it.status == "waiting" || it.status == "ready" }
                if (pending.isEmpty()) {
                    Text("Nothing is waiting in this vault right now.", style = MaterialTheme.typography.titleMedium)
                }
                pending.forEach { w ->
                    val left = ((w.readyAt ?: now) - now).coerceAtLeast(0)
                    Text(
                        if (w.isTransfer) "${String.format(Locale.US, "%.4f SOL", (w.lamports ?: 0) / 1e9)} is waiting to leave their vault." else "A change is waiting: it would ${w.change ?: "change the vault's settings"}.",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    // The time left is what you act on, so it's the biggest thing on the card.
                    if (left > 0) {
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(countdown(left), style = MaterialTheme.typography.displayMedium)
                            Spacer(Modifier.width(10.dp))
                            Text("left to cancel", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(bottom = 10.dp))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Call them first. If someone is pushing them, cancel it and the SOL stays put.", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    PrimaryButton(
                        if (w.isTransfer) "Cancel this withdrawal" else "Cancel this change",
                        onClick = { onCancelGuarded(w.index) },
                        enabled = !v.busy,
                    )
                }
            }
            is Load.Failed -> Text(g.message, color = MaterialTheme.colorScheme.error)
            else -> WavyProgress(Modifier.padding(vertical = 12.dp))
        }
    }
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun HowItWorks(myKey: String?) {
    val context = LocalContext.current
    RevedCard(Modifier.appear(2), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Eyebrow("Be someone's trusted person")
        Spacer(Modifier.height(6.dp))
        Text(
            "Send them your reved key. When they start a withdrawal, this phone tells you, and you can cancel it here before the wait ends.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (myKey != null) {
            Spacer(Modifier.height(8.dp))
            Text(myKey, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = {
                app.reved.vault.GuardianWatch.shared(context)
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "My reved key, so I can be your trusted person: $myKey"), null))
            }) { Text("Share my key") }
        }
    }
}
