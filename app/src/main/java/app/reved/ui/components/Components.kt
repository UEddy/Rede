package app.reved.ui.components

import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.LocalIndication
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import app.reved.net.Tone
import app.reved.ui.rememberHaptics
import app.reved.ui.theme.LocalForest
import app.reved.ui.theme.LocalVerdicts
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/** Small uppercase label above a section or a number. */
@Composable
fun Eyebrow(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text.uppercase(), modifier = modifier, style = MaterialTheme.typography.labelSmall, color = color)
}

@Composable
fun RevedCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surfaceContainerLowest,
    onClick: (() -> Unit)? = null,
    padding: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.pressable(interaction) else Modifier)
            .clip(MaterialTheme.shapes.large)
            .then(
                if (onClick != null) {
                    Modifier.clickable(interaction, LocalIndication.current, role = Role.Button) { haptics.tick(); onClick() }
                } else {
                    Modifier
                },
            ),
        color = color,
        // Tone colours aren't Material slots, so name the text colour or dark mode falls back to black.
        contentColor = MaterialTheme.colorScheme.contentColorFor(color).takeOrElse { MaterialTheme.colorScheme.onSurface },
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(padding), content = content)
    }
}

/**
 * What an action just did, floating above the bottom bar so it shows wherever the screen is
 * scrolled. Stays until dismissed or the next action replaces it.
 */
@Composable
fun ActionMessage(text: String?, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = text != null,
        modifier = modifier,
        enter = fadeIn(tween(180)) + androidx.compose.animation.slideInVertically(tween(220)) { it / 2 },
        exit = fadeOut(tween(150)),
    ) {
        var shown by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(text.orEmpty()) }
        if (text != null) shown = text
        Surface(
            modifier = Modifier.fillMaxWidth().semantics { this.liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            shape = MaterialTheme.shapes.large,
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(start = 20.dp, top = 6.dp, bottom = 6.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(shown, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(vertical = 10.dp))
                androidx.compose.material3.TextButton(onClick = onDismiss) {
                    Text("OK", color = MaterialTheme.colorScheme.inversePrimary)
                }
            }
        }
    }
}

/** Full-width pill button, 56dp tall: the one obvious next step on a screen. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    container: Color = MaterialTheme.colorScheme.primary,
    content: Color = MaterialTheme.colorScheme.onPrimary,
    icon: ImageVector? = null,
) {
    val haptics = rememberHaptics()
    val interaction = remember { MutableInteractionSource() }
    Button(
        onClick = { haptics.tick(); onClick() },
        enabled = enabled,
        interactionSource = interaction,
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .pressable(interaction),
        shape = CircleShape,
        // A disabled button still reads: dark enough text on a pale fill.
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        ),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** An indeterminate progress line drawn as a travelling wave: calmer than a spinner. */
@Composable
fun WavyProgress(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    track: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    amplitude: Dp = 3.dp,
    wavelength: Dp = 28.dp,
) {
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Canvas(
        modifier
            .fillMaxWidth()
            .height(amplitude * 2 + 6.dp)
            .semantics { contentDescription = "Loading" },
    ) {
        val amp = amplitude.toPx()
        val wl = wavelength.toPx()
        val mid = size.height / 2
        val stroke = 4.dp.toPx()
        drawLine(track, start = androidx.compose.ui.geometry.Offset(0f, mid), end = androidx.compose.ui.geometry.Offset(size.width, mid), strokeWidth = stroke, cap = StrokeCap.Round)
        val path = Path()
        var x = 0f
        path.moveTo(0f, mid)
        while (x <= size.width * 0.62f) {
            val y = mid + amp * sin(((x / wl) - phase) * 2 * PI).toFloat()
            path.lineTo(x, y)
            x += 2f
        }
        drawPath(path, color, style = Stroke(width = stroke, cap = StrokeCap.Round))
    }
}

data class ToneColors(val fg: Color, val bg: Color, val icon: ImageVector)

/**
 * The one filled action inside a tinted card, in the card's own tone: red on red, deep amber on
 * amber, so brand green never sits on a warning colour.
 */
@Composable
fun toneAction(tone: Tone): Pair<Color, Color> {
    val v = LocalVerdicts.current
    return when (tone) {
        Tone.Danger -> v.danger to v.onDanger
        Tone.Safe -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
        // A deep amber by day, a light amber at night: the card's own colour, never brown on brown.
        Tone.Caution -> if (MaterialTheme.colorScheme.background.luminance() < 0.5f) v.caution to Color(0xFF2E1F00) else Color(0xFF7A4A00) to Color.White
        else -> MaterialTheme.colorScheme.onSurface to MaterialTheme.colorScheme.surface
    }
}

@Composable
fun toneColors(tone: Tone): ToneColors {
    val v = LocalVerdicts.current
    return when (tone) {
        Tone.Safe -> ToneColors(v.safe, v.safeContainer, Icons.Rounded.CheckCircle)
        Tone.Caution -> ToneColors(v.caution, v.cautionContainer, Icons.Rounded.WarningAmber)
        Tone.Danger -> ToneColors(v.danger, v.dangerContainer, Icons.Rounded.ErrorOutline)
        Tone.Neutral -> ToneColors(MaterialTheme.colorScheme.onSurfaceVariant, MaterialTheme.colorScheme.surfaceContainerHigh, Icons.Rounded.Info)
    }
}

/**
 * A verdict label. On a card already tinted with its tone it is a bare label that lines up with
 * the card's text; [pill] gives it its own background for use on neutral surfaces.
 */
@Composable
fun ToneChip(tone: Tone, text: String, modifier: Modifier = Modifier, pill: Boolean = true, icon: ImageVector? = null) {
    val c = toneColors(tone)
    // A tint of the tone's own colour, so the pill shows on white and on its own tinted card alike.
    Row(
        if (pill) modifier.clip(CircleShape).background(c.fg.copy(alpha = 0.13f)).padding(horizontal = 10.dp, vertical = 5.dp) else modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon ?: c.icon, contentDescription = null, tint = c.fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = c.fg)
    }
}

/** One line of evidence under a verdict. */
@Composable
fun ReasonRow(tone: Tone, text: String) {
    val c = toneColors(tone)
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Box(
            Modifier
                .padding(top = 2.dp)
                .size(22.dp)
                .clip(CircleShape)
                // A tint of the icon's own colour, so it reads on any card, light or dark.
                .background(c.fg.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) { Icon(c.icon, null, tint = c.fg, modifier = Modifier.size(14.dp)) }
        Spacer(Modifier.width(12.dp))
        Text(keepAddresses(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/**
 * CoinGecko attribution, shown wherever its data appears, linking back as the attribution
 * guide asks. Onchain token data also credits GeckoTerminal.
 */
@Composable
fun Attribution(modifier: Modifier = Modifier, onchain: Boolean = false) {
    val uri = LocalUriHandler.current
    Row(
        modifier
            .clip(CircleShape)
            .clickable(role = Role.Button) { uri.openUri("https://www.coingecko.com/?utm_source=reved&utm_medium=referral") }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // A quiet underlined credit: no green dot fighting the coral and amber cards.
        Text(
            if (onchain) "Data provided by CoinGecko · GeckoTerminal" else "Data provided by CoinGecko",
            style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            // Present on the card it credits, but a step back from what the card says.
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
        )
    }
}

data class NavItem(val label: String, val icon: ImageVector)

/** Fades the page into the background behind the floating nav, so content slides under it instead of being cut. */
@Composable
fun NavScrim(modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.background
    // Only as tall as the nav plus a short 24dp ramp, so live buttons above it never look disabled.
    val bottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val total = bottom + 112.dp
    val ramp = 24.dp / total
    Box(
        modifier
            .fillMaxWidth()
            .height(total)
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to bg.copy(alpha = 0f), ramp * 0.5f to bg.copy(alpha = 0.7f), ramp to bg, 1f to bg,
                ),
            ),
    )
}

/** Fades scrolled content out under the status bar, so cards never collide with the clock. */
@Composable
fun TopScrim(modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.background
    val top = androidx.compose.foundation.layout.WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Box(
        modifier
            .fillMaxWidth()
            .height(top + 20.dp)
            .background(androidx.compose.ui.graphics.Brush.verticalGradient(0f to bg, (top / (top + 20.dp)) to bg.copy(alpha = 0.92f), 1f to bg.copy(alpha = 0f))),
    )
}

/** Floating navigation: every tab keeps its label, the selected one sits in a pill. */
@Composable
fun PillNav(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(30.dp),
        // No drop shadow: the scrim behind already sets the pill apart, and a shadow left a pale rim under it.
        color = LocalForest.current.bg,
    ) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            items.forEachIndexed { i, item ->
                val isSel = i == selected
                val bg by animateColorAsState(
                    if (isSel) LocalForest.current.accent else Color.Transparent,
                    spring(stiffness = 500f),
                    label = "navbg",
                )
                val fg = if (isSel) LocalForest.current.bg else LocalForest.current.fg
                Column(
                    Modifier
                        .width(68.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            role = Role.Tab,
                        ) {
                            if (!isSel) haptics.tick()
                            onSelect(i)
                        }
                        .semantics(mergeDescendants = true) { this.selected = isSel }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.clip(CircleShape).background(bg).padding(horizontal = 18.dp, vertical = 5.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(item.icon, contentDescription = null, tint = fg, modifier = Modifier.size(22.dp))
                    }
                    Text(
                        item.label,
                        modifier = Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isSel) LocalForest.current.accent else LocalForest.current.fg.copy(alpha = 0.82f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private val SYMBOLS = mapOf(
    "usd" to "$", "eur" to "€", "gbp" to "£", "ngn" to "₦", "inr" to "₹", "jpy" to "¥", "cny" to "¥", "krw" to "₩",
    "php" to "₱", "try" to "₺", "vnd" to "₫", "uah" to "₴", "brl" to "R$", "idr" to "Rp", "zar" to "R", "kes" to "KSh ",
    "thb" to "฿", "pln" to "zł ", "cad" to "CA$", "aud" to "A$", "mxn" to "MX$", "sgd" to "S$", "hkd" to "HK$",
)

fun formatMoney(amount: Double, currency: String): String {
    val code = currency.lowercase(Locale.ROOT)
    val f = NumberFormat.getNumberInstance(Locale.getDefault())
    f.maximumFractionDigits = if (amount >= 1000) 0 else 2
    f.minimumFractionDigits = if (amount >= 1000) 0 else 2
    val symbol = SYMBOLS[code] ?: (code.uppercase(Locale.ROOT) + " ")
    return symbol + f.format(amount)
}

fun shortAddress(a: String) = if (a.length > 10) "${a.take(4)}\u2060…\u2060${a.takeLast(4)}" else a

/** Keeps shortened addresses like "ExQR…pump" on one line wherever they appear in a sentence. */
fun keepAddresses(text: String) = typeset(text).replace(Regex("(\\S)…(\\S)"), "$1\u2060…\u2060$2")

/** Typewriter marks to typographic ones for display: don't -> don’t, "urgent" -> “urgent”. */
fun typeset(text: String) = text
    .replace(Regex("(\\w)'"), "$1\u2019")
    .replace(Regex("'(\\w)"), "\u2018$1")
    .replace(Regex("\"([^\"]*)\""), "\u201C$1\u201D")
