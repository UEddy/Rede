package app.reved.ui.screens

import app.reved.ui.components.sway
import app.reved.ui.components.appear
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.reved.ui.components.Attribution
import app.reved.ui.components.PrimaryButton
import app.reved.ui.components.WavyProgress
import app.reved.ui.theme.Verde40
import app.reved.ui.theme.Verde60
import app.reved.ui.theme.Verde80
import app.reved.ui.theme.Verde90

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(busy: Boolean, message: String?, onGuest: () -> Unit = {}, onSignIn: () -> Unit) {
    // Fits any phone: the art shrinks on short screens, and the page scrolls only if it must
    // (very small screens or very large font sizes).
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        val viewport = maxHeight
        val short = viewport < 800.dp
        val artHeight = (viewport * if (short) 0.17f else 0.24f).coerceIn(72.dp, 220.dp)
        val gap = if (short) 10.dp else 14.dp
        // Buttons are pinned to the bottom so they're always on screen; only the story above them
        // scrolls, and only when a phone is small or uses very large text.
        Column(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
            ) {
                Spacer(Modifier.height(if (short) 4.dp else 12.dp))
                Leaves(
                    Modifier
                        .fillMaxWidth()
                        .height(artHeight),
                )
                Spacer(Modifier.height(if (short) 2.dp else 8.dp))
                Text(
                    buildAnnotatedString {
                        append("Breathe.\n")
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.primary)) { append("Then decide.") }
                    },
                    style = if (short) MaterialTheme.typography.displayMedium else MaterialTheme.typography.displayLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                Spacer(Modifier.height(gap))
                Text(
                    "Scammers win by rushing you. reved notices when someone is pushing you to send or buy crypto and gives you a moment to check.",
                    style = if (short) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(gap + 4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 14.dp)) {
                    Point(Icons.Rounded.Call, "Opening your wallet during a call", short, Modifier.appear(1))
                    Point(Icons.Rounded.Chat, "Pushy \"urgent\" messages in your chats", short, Modifier.appear(2))
                    Point(Icons.Rounded.AccountBalanceWallet, "Fake exchanges and fake profit screenshots", short, Modifier.appear(3))
                    Point(Icons.Rounded.Timer, "A cool-off lock a trusted person can cancel", short, Modifier.appear(4))
                }
                Spacer(Modifier.height(gap))
            }
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp)) {
                if (message != null) {
                    Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.height(8.dp))
                }
                if (busy) {
                    WavyProgress(Modifier.padding(vertical = 25.dp))
                } else {
                    PrimaryButton("Sign in with your wallet", onClick = onSignIn, icon = Icons.Rounded.AccountBalanceWallet)
                    TextButton(onClick = onGuest, modifier = Modifier.fillMaxWidth()) {
                        Text("Just check a website first", style = MaterialTheme.typography.labelLarge)
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Free. Nothing leaves your wallet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Attribution()
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String, short: Boolean = false, modifier: Modifier = Modifier) {
    val size = if (short) 30.dp else 36.dp
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(size)) { drawCircle(Verde90.copy(alpha = 0.7f)) }
            Icon(icon, null, tint = Verde40, modifier = Modifier.size(size * 0.53f))
        }
        Spacer(Modifier.width(14.dp))
        Text(
            text,
            style = if (short) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** Hand-drawn leaf cluster: the "verde" in reved. The leaves sway a little, out of step. */
@Composable
fun Leaves(modifier: Modifier = Modifier) {
    val a = sway(3f, 4200)
    val b = sway(4f, 5300)
    Canvas(modifier) {
        val c = Offset(size.width * 0.62f, size.height * 0.95f)
        leaf(c, size.height * 0.95f, -18f + a, Verde40)
        leaf(c, size.height * 0.80f, -52f + b, Verde60)
        leaf(c, size.height * 0.70f, 20f - a, Verde80)
        leaf(c, size.height * 0.52f, 58f - b, Verde90)
        leaf(c, size.height * 0.48f, -84f + b * 0.7f, Verde80.copy(alpha = 0.8f))
        drawCircle(Verde90, radius = size.height * 0.07f, center = Offset(size.width * 0.18f, size.height * 0.3f))
        drawCircle(Verde80.copy(alpha = 0.5f), radius = size.height * 0.035f, center = Offset(size.width * 0.28f, size.height * 0.12f))
    }
}

private fun DrawScope.leaf(base: Offset, length: Float, angle: Float, color: Color) {
    rotate(angle, pivot = base) {
        val w = length * 0.34f
        val p = Path().apply {
            moveTo(base.x, base.y)
            cubicTo(base.x - w, base.y - length * 0.35f, base.x - w * 0.7f, base.y - length * 0.8f, base.x, base.y - length)
            cubicTo(base.x + w * 0.7f, base.y - length * 0.8f, base.x + w, base.y - length * 0.35f, base.x, base.y)
            close()
        }
        drawPath(p, color)
        drawLine(Color.White.copy(alpha = 0.35f), base, Offset(base.x, base.y - length * 0.9f), strokeWidth = 3f)
    }
}
