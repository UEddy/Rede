package app.reved.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** reved's easing: quick to start, soft to land. */
val Settle = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** True when the person turned animations off in Android's settings. */
@Composable
fun reduceMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            .getOrDefault(false)
    }
}

/**
 * Fades and lifts something into place the first time it's shown. [order] staggers a list so the
 * cards arrive one after another. It plays once: scrolling back to it doesn't replay it.
 */
fun Modifier.appear(order: Int = 0): Modifier = composed {
    if (reduceMotion()) return@composed this
    var shown by rememberSaveable { mutableStateOf(false) }
    val progress = remember { Animatable(if (shown) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!shown) {
            delay(order.coerceAtMost(8) * 60L)
            progress.animateTo(1f, tween(480, easing = Settle))
            shown = true
        }
    }
    val lift = with(LocalDensity.current) { 20.dp.toPx() }
    graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * lift
    }
}

/** Presses in slightly while a finger is down, and springs back. */
fun Modifier.pressable(interaction: InteractionSource): Modifier = composed {
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && !reduceMotion()) 0.97f else 1f,
        spring(dampingRatio = 0.6f, stiffness = 900f),
        label = "press",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Rings that spread out from the guard's shield while it's watching, like a slow heartbeat.
 * Still when [active] is false.
 */
@Composable
fun Pulse(active: Boolean, color: Color, size: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val still = reduceMotion() || !active
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (!still) {
            val t by rememberInfiniteTransition(label = "pulse").animateFloat(
                0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "ring",
            )
            Canvas(Modifier.size(size)) {
                val base = this.size.minDimension / 2f * 0.62f
                for (i in 0..1) {
                    val p = (t + i * 0.5f) % 1f
                    drawCircle(
                        color.copy(alpha = (1f - p) * 0.35f),
                        radius = base + (this.size.minDimension / 2f - base) * p,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
        content()
    }
}

/** A number that counts up to its value the first time it's shown. */
@Composable
fun countUp(target: Int): Int {
    if (reduceMotion()) return target
    var started by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val value by animateIntAsState(if (started) target else 0, tween(900, easing = Settle), label = "count")
    return value
}

/** A gentle sway for decoration, in degrees. */
@Composable
fun sway(degrees: Float = 3f, millis: Int = 4200): Float {
    if (reduceMotion()) return 0f
    val a by rememberInfiniteTransition(label = "sway").animateFloat(
        -degrees, degrees, infiniteRepeatable(tween(millis, easing = Settle), RepeatMode.Reverse), label = "angle",
    )
    return a
}
