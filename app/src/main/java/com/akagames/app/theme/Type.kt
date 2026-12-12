package com.akagames.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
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

private fun TextStyle.inter(weight: FontWeight, tracking: Float? = null) =
    copy(fontFamily = Inter, fontWeight = weight, letterSpacing = tracking?.sp ?: letterSpacing)

/** A calm, modern hierarchy: strong headings, medium-weight labels, regular body text. */
val AkaTypography = Typography(
    displayLarge = Base.displayLarge.inter(FontWeight.Bold, -1f),
    displayMedium = Base.displayMedium.inter(FontWeight.Bold, -0.8f),
    displaySmall = Base.displaySmall.inter(FontWeight.Bold, -0.6f),
    headlineLarge = Base.headlineLarge.inter(FontWeight.Bold, -0.5f),
    headlineMedium = Base.headlineMedium.inter(FontWeight.Bold, -0.4f),
    headlineSmall = Base.headlineSmall.inter(FontWeight.SemiBold, -0.3f),
    titleLarge = Base.titleLarge.inter(FontWeight.SemiBold, -0.2f),
    titleMedium = Base.titleMedium.inter(FontWeight.SemiBold, 0f),
    titleSmall = Base.titleSmall.inter(FontWeight.SemiBold, 0f),
    bodyLarge = Base.bodyLarge.inter(FontWeight.Normal, 0f),
    bodyMedium = Base.bodyMedium.inter(FontWeight.Normal, 0f),
    bodySmall = Base.bodySmall.inter(FontWeight.Normal, 0.1f),
    labelLarge = Base.labelLarge.inter(FontWeight.SemiBold, 0.1f),
    labelMedium = Base.labelMedium.inter(FontWeight.Medium, 0.3f),
    labelSmall = Base.labelSmall.inter(FontWeight.Medium, 0.4f),
)

/** Tabular figures for scores, counters and tiles, so numbers don't jump as they change. */
val NumberStyle = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")

val AkaShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)
