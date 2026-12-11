package app.reved.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.reved.R

@OptIn(ExperimentalTextApi::class)
private fun figtree(weight: Int) = Font(
    R.font.figtree_variable,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
)

/** Figtree: calm, rounded sans for everything you read. */
val Figtree = FontFamily(figtree(400), figtree(500), figtree(600), figtree(700), figtree(800))

/** Instrument Serif: big editorial moments only (amounts, verdicts, the "pause" screen). */
val Serif = FontFamily(
    Font(R.font.instrument_serif_regular, FontWeight.Normal),
    Font(R.font.instrument_serif_italic, FontWeight.Normal, FontStyle.Italic),
)

/**
 * Typography fitted to the phone. Big serif moments scale with screen width (a 360 dp phone gets
 * smaller headlines than a 411 dp Seeker) and stop growing past 115% system font size, so they
 * never push a screen off the edge. Body text keeps the user's font size for accessibility.
 */
fun fittedTypography(screenWidthDp: Int, fontScale: Float): Typography {
    val width = (screenWidthDp / 411f).coerceIn(0.78f, 1.12f)
    val cap = if (fontScale > 1.15f) 1.15f / fontScale else 1f
    fun TextStyle.fit() = copy(
        fontSize = (fontSize.value * width * cap).sp,
        lineHeight = (lineHeight.value * width * cap).sp,
    )
    return Typography.copy(
        displayLarge = Typography.displayLarge.fit(),
        displayMedium = Typography.displayMedium.fit(),
        displaySmall = Typography.displaySmall.fit(),
        headlineLarge = Typography.headlineLarge.fit(),
        headlineMedium = Typography.headlineMedium.fit(),
    )
}

val Typography = Typography(
    displayLarge = TextStyle(fontFamily = Serif, fontSize = 64.sp, lineHeight = 64.sp, letterSpacing = (-0.02).em, lineBreak = LineBreak.Heading),
    displayMedium = TextStyle(fontFamily = Serif, fontSize = 52.sp, lineHeight = 54.sp, letterSpacing = (-0.02).em, lineBreak = LineBreak.Heading),
    displaySmall = TextStyle(fontFamily = Serif, fontSize = 42.sp, lineHeight = 46.sp, letterSpacing = (-0.01).em, lineBreak = LineBreak.Heading),
    headlineLarge = TextStyle(fontFamily = Serif, fontSize = 36.sp, lineHeight = 40.sp, lineBreak = LineBreak.Heading),
    headlineMedium = TextStyle(fontFamily = Serif, fontSize = 30.sp, lineHeight = 34.sp, lineBreak = LineBreak.Heading),
    headlineSmall = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Figtree, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Figtree, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Figtree, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.02.em),
    labelSmall = TextStyle(fontFamily = Figtree, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.08.em),
)

/**
 * Instrument Serif sets its hyphen with wide side bearings, so "Cool-off" reads as "Cool - off" at
 * display sizes. This pulls the letters on each side of a hyphen in.
 */
fun tightHyphens(text: String): androidx.compose.ui.text.AnnotatedString = androidx.compose.ui.text.buildAnnotatedString {
    text.forEachIndexed { i, ch ->
        val near = ch == '-' || text.getOrNull(i + 1) == '-'
        if (near) {
            pushStyle(androidx.compose.ui.text.SpanStyle(letterSpacing = (-0.1).em))
            append(ch)
            pop()
        } else {
            append(ch)
        }
    }
}
