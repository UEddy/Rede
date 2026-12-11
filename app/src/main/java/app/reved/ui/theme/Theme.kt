package app.reved.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Verde40, onPrimary = Color.White,
    primaryContainer = Verde90, onPrimaryContainer = Verde10,
    secondary = Moss40, onSecondary = Color.White,
    secondaryContainer = Moss90, onSecondaryContainer = Verde10,
    tertiary = Lagoon40, onTertiary = Color.White,
    tertiaryContainer = Lagoon90, onTertiaryContainer = Color(0xFF001F25),
    error = Coral40, onError = Color.White,
    errorContainer = Coral90, onErrorContainer = Coral10,
    background = Sage98, onBackground = Ink,
    surface = Sage98, onSurface = Ink,
    surfaceVariant = Sage90, onSurfaceVariant = Sage30,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F5EE),
    surfaceContainer = Sage95,
    surfaceContainerHigh = Sage92,
    surfaceContainerHighest = Sage90,
    outline = Sage50, outlineVariant = Sage80,
    inverseSurface = Verde20, inverseOnSurface = Verde95, inversePrimary = Verde80,
)

private val Dark = darkColorScheme(
    primary = Verde80, onPrimary = Verde20,
    primaryContainer = Verde30, onPrimaryContainer = Verde90,
    secondary = Color(0xFFB3CDBC), onSecondary = Color(0xFF1F352A),
    secondaryContainer = Color(0xFF354B3F), onSecondaryContainer = Moss90,
    tertiary = Color(0xFF9CCFDB), onTertiary = Color(0xFF00363F),
    tertiaryContainer = Color(0xFF144E59), onTertiaryContainer = Lagoon90,
    error = Coral80, onError = Color(0xFF5F1200),
    errorContainer = Color(0xFF8A2510), onErrorContainer = Coral90,
    background = Night, onBackground = Mist,
    surface = Night, onSurface = Mist,
    surfaceVariant = Night4, onSurfaceVariant = MistDim,
    // Cards sit a step above the page in dark mode too, or they vanish into it.
    surfaceContainerLowest = Color(0xFF1A231F),
    surfaceContainerLow = Night1,
    surfaceContainer = Night2,
    surfaceContainerHigh = Night3,
    surfaceContainerHighest = Night4,
    outline = Color(0xFF89958B), outlineVariant = Color(0xFF3C4840),
    inverseSurface = Mist, inverseOnSurface = Night2, inversePrimary = Verde40,
)

/** Colours Material has no slot for: verdict states. */
/** Deep forest green for the guard card and the floating nav, in both themes. */
@Immutable
data class Forest(val bg: Color, val fg: Color, val accent: Color)

private val LightForest = Forest(bg = Verde20, fg = Verde95, accent = Verde80)
// Darker than the dark cards, so the guard card stays the strongest thing on Home at night.
private val DarkForest = Forest(bg = Color(0xFF0E2A1F), fg = Verde95, accent = Verde80)
val LocalForest = staticCompositionLocalOf { LightForest }

@Immutable
data class Verdicts(
    val safe: Color, val onSafe: Color, val safeContainer: Color,
    val caution: Color, val cautionContainer: Color,
    val danger: Color, val onDanger: Color, val dangerContainer: Color,
)

private val LightVerdicts = Verdicts(
    safe = Verde40, onSafe = Color.White, safeContainer = Verde95,
    caution = Amber40, cautionContainer = Amber90,
    danger = Coral40, onDanger = Color.White, dangerContainer = Coral90,
)
private val DarkVerdicts = Verdicts(
    safe = Verde80, onSafe = Verde20, safeContainer = Color(0xFF16352A),
    caution = Color(0xFFFFB951), cautionContainer = Color(0xFF2E2618),
    danger = Color(0xFFFF8A6B), onDanger = Color(0xFF3D0700), dangerContainer = Color(0xFF2E1815),
)

val LocalVerdicts = staticCompositionLocalOf { LightVerdicts }

val RevedShapes = Shapes(
    // Text fields use this: one 16dp field shape across the app.
    extraSmall = RoundedCornerShape(16.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(40.dp),
)

@Composable
fun RevedTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalVerdicts provides if (darkTheme) DarkVerdicts else LightVerdicts,
        LocalForest provides if (darkTheme) DarkForest else LightForest,
    ) {
        val scheme = if (darkTheme) Dark else Light
        MaterialTheme(
            colorScheme = scheme,
            typography = fittedTypography(LocalConfiguration.current.screenWidthDp, LocalDensity.current.fontScale),
            shapes = RevedShapes,
        ) {
            // Text outside any Surface takes the theme's colour, not Compose's default black.
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}
