package com.akagames.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.akagames.app.R

/**
 * Inter, bundled with the app so every phone shows the same clean type instead of whatever font the
 * phone maker or the user picked (some are very rounded and make the games look childish). Sizes still
 * follow the system font-size setting. Licence: assets/licenses/Inter-OFL.txt.
 */
val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private val Base = Typography()

private val Condensed = FontFamily(
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Normal),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Medium),
    Font(DeviceFontFamilyName("sans-serif-condensed"), FontWeight.Bold),
)

fun AppFont.family(): FontFamily = when (this) {
    AppFont.Inter -> Inter
    AppFont.System -> FontFamily.SansSerif
    AppFont.Serif -> FontFamily.Serif
    AppFont.Monospace -> FontFamily.Monospace
    AppFont.Condensed -> Condensed
    AppFont.Handwriting -> FontFamily.Cursive
}

/** A calm, modern hierarchy: strong headings, medium-weight labels, regular body text. */
fun appTypography(font: AppFont = AppFont.Inter): Typography {
    val family = font.family()
    // Inter's tracking is tuned for Inter; other fonts keep their normal letter spacing.
    fun TextStyle.set(weight: FontWeight, tracking: Float? = null) = copy(
        fontFamily = family,
        fontWeight = weight,
        letterSpacing = if (font == AppFont.Inter) tracking?.sp ?: letterSpacing else letterSpacing,
    )
    return Typography(
        displayLarge = Base.displayLarge.set(FontWeight.Bold, -1f),
        displayMedium = Base.displayMedium.set(FontWeight.Bold, -0.8f),
        displaySmall = Base.displaySmall.set(FontWeight.Bold, -0.6f),
        headlineLarge = Base.headlineLarge.set(FontWeight.Bold, -0.5f),
        headlineMedium = Base.headlineMedium.set(FontWeight.Bold, -0.4f),
        headlineSmall = Base.headlineSmall.set(FontWeight.SemiBold, -0.3f),
        titleLarge = Base.titleLarge.set(FontWeight.SemiBold, -0.2f),
        titleMedium = Base.titleMedium.set(FontWeight.SemiBold, 0f),
        titleSmall = Base.titleSmall.set(FontWeight.SemiBold, 0f),
        bodyLarge = Base.bodyLarge.set(FontWeight.Normal, 0f),
        bodyMedium = Base.bodyMedium.set(FontWeight.Normal, 0f),
        bodySmall = Base.bodySmall.set(FontWeight.Normal, 0.1f),
        labelLarge = Base.labelLarge.set(FontWeight.SemiBold, 0.1f),
        labelMedium = Base.labelMedium.set(FontWeight.Medium, 0.3f),
        labelSmall = Base.labelSmall.set(FontWeight.Medium, 0.4f),
    )
}

val AkaTypography = appTypography()

/** Tabular figures for scores, counters and tiles, so numbers don't jump as they change. */
val NumberStyle = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

val AkaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(8.dp),
)
