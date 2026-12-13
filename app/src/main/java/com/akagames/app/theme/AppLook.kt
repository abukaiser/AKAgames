package com.akagames.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** How boxes, cards and the screen behind them are drawn. Flat is the original look. */
enum class InterfaceStyle(val label: String, val blurb: String) {
    Metal("Metal", "brushed metal panels with a soft sheen"),
    Flat("Flat", "clean, solid panels with no effects"),
    Glass("Glass", "frosted see-through panels over soft color"),
    Aurora("Aurora", "glowing color gradients like the northern lights"),
    Neon("Neon", "dark panels outlined in glowing color"),
    Carbon("Carbon", "woven carbon-fibre panels in neutral grey"),
}

/**
 * The accent colors of the app. [hue] tints the dark and light backgrounds so they suit the accent.
 * AKAgames is the original cyan and violet; Black (AMOLED) uses true black backgrounds in dark mode.
 */
enum class ColorTheme(
    val label: String,
    val darkPrimary: Color,
    val darkSecondary: Color,
    val lightPrimary: Color,
    val lightSecondary: Color,
    val hue: Float,
) {
    AkaGames("AKAgames", Cyan400, Violet400, Cyan700, Violet700, 230f),
    AkaRed("AKAgames red", Color(0xFFF87171), Color(0xFFFB923C), Color(0xFFDC2626), Color(0xFFC2410C), 350f),
    SteelBlue("Steel blue", Color(0xFF8AB4E8), Color(0xFFA5B4CF), Color(0xFF2F5F9E), Color(0xFF475569), 215f),
    Ocean("Ocean", Color(0xFF38BDF8), Color(0xFF2DD4BF), Color(0xFF0369A1), Color(0xFF0F766E), 205f),
    Emerald("Emerald", Color(0xFF34D399), Color(0xFFA3E635), Color(0xFF047857), Color(0xFF4D7C0F), 160f),
    Amber("Amber", Color(0xFFFBBF24), Color(0xFFFB923C), Color(0xFFB45309), Color(0xFFC2410C), 35f),
    Sunset("Sunset", Color(0xFFFB923C), Color(0xFFF472B6), Color(0xFFC2410C), Color(0xFFBE185D), 15f),
    Rose("Rose", Color(0xFFFB7185), Color(0xFFE879F9), Color(0xFFE11D48), Color(0xFFA21CAF), 340f),
    Violet("Violet", Color(0xFFA78BFA), Color(0xFF818CF8), Color(0xFF6D28D9), Color(0xFF4338CA), 260f),
    Amoled("Black (AMOLED)", Color(0xFF60A5FA), Color(0xFF818CF8), Color(0xFF1D4ED8), Color(0xFF4F46E5), 220f),
    ;

    fun primary(dark: Boolean) = if (dark) darkPrimary else lightPrimary
}

/** Typefaces for the app's text. Inter is bundled; the others are the phone's own fonts. */
enum class AppFont(val label: String) {
    Inter("Inter"),
    System("System"),
    Serif("Serif"),
    Monospace("Monospace"),
    Condensed("Condensed"),
    Handwriting("Handwriting"),
}

object FontSizes {
    /** Text size steps, in percent of the phone's own text size. */
    val STEPS = listOf(85, 100, 115, 130, 150)
    const val DEFAULT = 100

    fun valid(percent: Int?): Int = percent?.takeIf { it in STEPS } ?: DEFAULT
}

/**
 * The color scheme for a [theme] in light or dark, with backgrounds suited to the [style].
 * The original AKAgames colors keep their hand-tuned schemes for the Flat, Glass and Aurora styles.
 */
fun appColorScheme(dark: Boolean, theme: ColorTheme, style: InterfaceStyle): ColorScheme {
    val tuned = style == InterfaceStyle.Flat || style == InterfaceStyle.Glass || style == InterfaceStyle.Aurora
    if (theme == ColorTheme.AkaGames && tuned) return if (dark) DarkColors else LightColors
    val sat = when (style) {
        InterfaceStyle.Carbon -> 0.04f
        InterfaceStyle.Metal -> 0.16f
        else -> 0.42f
    }
    val hue = theme.hue
    fun n(lightness: Float, s: Float = sat) = Color.hsl(hue, s.coerceIn(0f, 1f), lightness.coerceIn(0f, 1f))
    val primary = theme.primary(dark)
    val secondary = if (dark) theme.darkSecondary else theme.lightSecondary
    return if (dark) {
        val amoled = theme == ColorTheme.Amoled
        val deep = if (style == InterfaceStyle.Neon) 0.6f else 1f
        val bg = if (amoled) Color.Black else n(0.075f * deep)
        fun s(l: Float) = if (amoled) Color.hsl(hue, 0.08f, l * 0.75f) else n(l * deep)
        darkColorScheme(
            primary = primary,
            onPrimary = Color(0xFF0A0F1F),
            primaryContainer = lerp(bg, primary, 0.28f),
            onPrimaryContainer = lerp(Color.White, primary, 0.2f),
            secondary = secondary,
            onSecondary = Color(0xFF0A0F1F),
            secondaryContainer = lerp(bg, secondary, 0.28f),
            onSecondaryContainer = lerp(Color.White, secondary, 0.2f),
            tertiary = Color(0xFF4ADE80),
            background = bg,
            onBackground = n(0.94f, sat * 0.6f),
            surface = bg,
            onSurface = n(0.94f, sat * 0.6f),
            surfaceVariant = s(0.17f),
            onSurfaceVariant = n(0.78f, sat * 0.4f),
            surfaceContainerLowest = if (amoled) Color.Black else n(0.05f * deep),
            surfaceContainerLow = s(0.095f),
            surfaceContainer = s(0.13f),
            surfaceContainerHigh = s(0.17f),
            surfaceContainerHighest = s(0.22f),
            outline = n(0.45f, sat * 0.4f),
            outlineVariant = s(0.25f),
            error = Rose400,
            onError = Navy950,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = Color.White,
            primaryContainer = lerp(Color.White, primary, 0.16f),
            onPrimaryContainer = lerp(Color.Black, primary, 0.45f),
            secondary = secondary,
            onSecondary = Color.White,
            secondaryContainer = lerp(Color.White, secondary, 0.14f),
            onSecondaryContainer = lerp(Color.Black, secondary, 0.45f),
            tertiary = Color(0xFF15803D),
            background = n(0.965f, sat * 1.3f),
            onBackground = n(0.12f, sat * 1.1f),
            surface = n(0.965f, sat * 1.3f),
            onSurface = n(0.12f, sat * 1.1f),
            surfaceVariant = n(0.93f),
            onSurfaceVariant = n(0.34f, sat * 0.5f),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = n(0.985f),
            surfaceContainer = if (style == InterfaceStyle.Carbon || style == InterfaceStyle.Metal) n(0.985f) else Color.White,
            surfaceContainerHigh = n(0.93f),
            surfaceContainerHighest = n(0.89f),
            outline = n(0.58f, sat * 0.4f),
            outlineVariant = n(0.86f),
            error = Rose700,
            onError = Color.White,
        )
    }
}
