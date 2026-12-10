package app.reved.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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

@Composable
fun WelcomeScreen(busy: Boolean, message: String?, onGuest: () -> Unit = {}, onSignIn: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        Leaves(
            Modifier
                .fillMaxWidth()
                .height(220.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            buildAnnotatedString {
                append("Breathe.\n")
                withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = MaterialTheme.colorScheme.primary)) { append("Then decide.") }
            },
            style = MaterialTheme.typography.displayLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            "Scammers win by rushing you. Reved notices when someone is pushing you to move crypto and gives you a moment to check.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Point(Icons.Rounded.Call, "Opening your wallet during a call")
            Point(Icons.Rounded.Chat, "Pushy \"urgent\" messages in your chats")
            Point(Icons.Rounded.AccountBalanceWallet, "Fake exchanges, fake profits, fake tokens")
            Point(Icons.Rounded.Timer, "A cool-off lock a trusted person can cancel")
        }
        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(28.dp))
        if (message != null) {
            Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(12.dp))
        }
        if (busy) {
            WavyProgress(Modifier.padding(vertical = 25.dp))
        } else {
            PrimaryButton("Sign in with your wallet", onClick = onSignIn, icon = Icons.Rounded.AccountBalanceWallet)
            TextButton(onClick = onGuest, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text("Just check a site or token first", style = MaterialTheme.typography.labelLarge)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Free. Nothing leaves your wallet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Attribution()
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(36.dp)
                .padding(0.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(36.dp)) { drawCircle(Verde90.copy(alpha = 0.7f)) }
            Icon(icon, null, tint = Verde40, modifier = Modifier.size(19.dp))
        }
        Spacer(Modifier.width(14.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    }
}

/** Hand-drawn leaf cluster: the "verde" in Reved. */
@Composable
fun Leaves(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val c = Offset(size.width * 0.62f, size.height * 0.95f)
        leaf(c, size.height * 0.95f, -18f, Verde40)
        leaf(c, size.height * 0.80f, -52f, Verde60)
        leaf(c, size.height * 0.70f, 20f, Verde80)
        leaf(c, size.height * 0.52f, 58f, Verde90)
        leaf(c, size.height * 0.48f, -84f, Verde80.copy(alpha = 0.8f))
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
