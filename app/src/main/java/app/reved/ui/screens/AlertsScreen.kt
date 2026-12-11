package app.reved.ui.screens

import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.itemsIndexed
import app.reved.ui.components.appear
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Campaign
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.reved.Load
import app.reved.guard.WeekSummary
import app.reved.net.AlertsFeed
import app.reved.net.SafetyAlert
import app.reved.net.Tone
import app.reved.ui.components.Eyebrow
import app.reved.ui.components.ReasonRow
import app.reved.ui.components.RevedCard
import app.reved.ui.components.ToneChip
import app.reved.ui.components.WavyProgress
import app.reved.ui.components.toneColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())
private fun month(date: String) = runCatching { LocalDate.parse(date).format(MONTH) }.getOrDefault(date)

/** Home: what reved did this week. */
@Composable
fun WeeklyCard(week: WeekSummary, modifier: Modifier = Modifier) {
    RevedCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Insights, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(10.dp))
            Eyebrow("Your week")
        }
        Spacer(Modifier.height(8.dp))
        Text(week.headline, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 30.sp))
        Spacer(Modifier.height(2.dp))
        week.lines.forEach { line ->
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .padding(top = 8.dp)
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(Modifier.width(12.dp))
                Text(line, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Home: the newest breach, or the one that touches an app on this phone. */
@Composable
fun SafetyNewsCard(alerts: Load<AlertsFeed>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val feed = (alerts as? Load.Ready)?.value ?: return
    val top = feed.alerts.firstOrNull { it.onPhone } ?: feed.alerts.firstOrNull() ?: return
    val mine = feed.alerts.count { it.onPhone }
    RevedCard(modifier, color = if (top.onPhone) toneColors(Tone.Caution).bg else MaterialTheme.colorScheme.surfaceContainerLowest, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Campaign, null, tint = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(10.dp))
            Eyebrow("Breach alerts")
            Spacer(Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
        }
        Spacer(Modifier.height(8.dp))
        if (top.onPhone) ToneChip(Tone.Caution, "On your phone")
        // Two lines at most: on Home this card supports the guard, it doesn't outshout it.
        Text(top.title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 23.sp, lineHeight = 27.sp), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                mine > 1 -> "$mine alerts touch apps on your phone. See what to do."
                else -> "${month(top.date)} · What to do, and the scam messages that follow it."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun AlertsScreen(alerts: Load<AlertsFeed>, contentPadding: PaddingValues, onBack: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                Text("Breach alerts", style = MaterialTheme.typography.headlineLarge)
            }
            Text(
                "After every hack or leak, scammers send fake refunds and \"move your funds\" messages. Here's what really happened and what to do.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                // Starts under the title, past the back arrow.
                modifier = Modifier.padding(start = 56.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
            )
        }
        when (alerts) {
            is Load.Ready -> {
                val sorted = alerts.value.alerts.sortedByDescending { it.onPhone }
                itemsIndexed(sorted, key = { _, a -> a.id }) { i, a -> AlertCard(a, Modifier.padding(horizontal = 20.dp).appear(i)) }
                item { BasicsCard(alerts.value.basics, Modifier.padding(horizontal = 20.dp)) }
            }
            is Load.Failed -> item { Text(alerts.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(24.dp)) }
            else -> item { WavyProgress(Modifier.padding(24.dp)) }
        }
    }
}

@Composable
private fun AlertCard(a: SafetyAlert, modifier: Modifier = Modifier) {
    val uri = LocalUriHandler.current
    // A long read sits on white; the amber edge and pill say it concerns an app on this phone.
    val edge = if (a.onPhone) Modifier.border(1.5.dp, toneColors(Tone.Caution).fg.copy(alpha = 0.55f), MaterialTheme.shapes.large) else Modifier
    RevedCard(modifier.then(edge)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Eyebrow("${a.who} · ${month(a.date)}")
            Spacer(Modifier.weight(1f))
            if (a.onPhone) ToneChip(Tone.Caution, "On your phone", pill = true)
        }
        Spacer(Modifier.height(6.dp))
        Text(a.title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 28.sp, lineHeight = 32.sp))
        Spacer(Modifier.height(6.dp))
        var more by remember(a.id) { mutableStateOf(false) }
        Text(
            a.what,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = if (more) Int.MAX_VALUE else 3,
            overflow = TextOverflow.Ellipsis,
        )
        if (!more) {
            Text(
                "Read more",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clickable { more = true }.padding(vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Text("What to do", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        // Numbered, not ticked: these are things to do, not things already done.
        a.steps.forEachIndexed { i, step ->
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(22.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                Spacer(Modifier.width(12.dp))
                Text(step, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
        }
        if (a.expect.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text("Scams to expect", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            a.expect.forEach { ReasonRow(Tone.Danger, it) }
        }
        Spacer(Modifier.height(8.dp))
        // One quiet caption row of sources, each opening the original report.
        FlowRow(verticalArrangement = Arrangement.Center) {
            Text("Sources:", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 12.dp))
            a.sources.forEach { (name, url) ->
                Row(
                    Modifier.clip(CircleShape).clickable { uri.openUri(url) }.padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(name, style = MaterialTheme.typography.bodySmall.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline), color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(3.dp))
                    Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(12.dp))
                }
            }
        }
    }
}

@Composable
private fun BasicsCard(basics: List<String>, modifier: Modifier = Modifier) {
    RevedCard(modifier, color = MaterialTheme.colorScheme.secondaryContainer) {
        Eyebrow("After any breach", color = MaterialTheme.colorScheme.onSecondaryContainer)
        Spacer(Modifier.height(6.dp))
        basics.forEachIndexed { i, b ->
            Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.Top) {
                Box(
                    Modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) { Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer) }
                Spacer(Modifier.width(10.dp))
                Text(b, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
