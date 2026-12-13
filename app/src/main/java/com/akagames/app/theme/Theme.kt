package com.akagames.app.theme

import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.akagames.app.data.ThemeMode

internal val DarkColors = darkColorScheme(
    primary = Cyan400,
    onPrimary = Navy950,
    primaryContainer = Color(0xFF0B3A4A),
    onPrimaryContainer = Color(0xFFB5F3FC),
    secondary = Violet400,
    onSecondary = Navy950,
    secondaryContainer = Color(0xFF33276B),
    onSecondaryContainer = Color(0xFFE4DBFF),
    tertiary = Color(0xFF4ADE80),
    background = Navy900,
    onBackground = Slate100,
    surface = Navy900,
    onSurface = Slate100,
    surfaceVariant = Navy700,
    onSurfaceVariant = Slate300,
    surfaceContainerLowest = Navy950,
    surfaceContainerLow = Color(0xFF0F1530),
    surfaceContainer = Navy800,
    surfaceContainerHigh = Navy700,
    surfaceContainerHighest = Navy600,
    outline = Slate600,
    outlineVariant = Color(0xFF2B3462),
    error = Rose400,
    onError = Navy950,
)

internal val LightColors = lightColorScheme(
    primary = Cyan700,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFF7FD),
    onPrimaryContainer = Color(0xFF053744),
    secondary = Violet700,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE7FF),
    onSecondaryContainer = Color(0xFF2A1366),
    tertiary = Color(0xFF15803D),
    background = Mist50,
    onBackground = Navy900,
    surface = Mist50,
    onSurface = Navy900,
    surfaceVariant = Mist100,
    onSurfaceVariant = Color(0xFF454D6E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9FAFF),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Mist100,
    surfaceContainerHighest = Mist200,
    outline = Color(0xFF8790B3),
    outlineVariant = Mist200,
    error = Rose700,
    onError = Color.White,
)

/** True when the current theme is dark, so game accents can pick a readable variant. */
val LocalDarkTheme = staticCompositionLocalOf { true }

/** True when the system asks for reduced motion ("Remove animations" sets animator scale to 0). */
val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
fun AkaGamesTheme(
    themeMode: ThemeMode = ThemeMode.System,
    /** The in-app "Reduce animations" setting; the system's "Remove animations" applies as well. */
    reduceMotion: Boolean = false,
    style: InterfaceStyle = InterfaceStyle.Flat,
    colorTheme: ColorTheme = ColorTheme.AkaGames,
    font: AppFont = AppFont.Inter,
    /** Text size in percent of the phone's own text size. */
    fontSize: Int = FontSizes.DEFAULT,
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val reducedMotion = reduceMotion || systemReducedMotion
    val density = LocalDensity.current
    val scaled = remember(density, fontSize) { Density(density.density, density.fontScale * fontSize / 100f) }
    val colors = remember(dark, colorTheme, style) { appColorScheme(dark, colorTheme, style) }
    val typography = remember(font) { if (font == AppFont.Inter) AkaTypography else appTypography(font) }
    CompositionLocalProvider(
        LocalDarkTheme provides dark,
        LocalReducedMotion provides reducedMotion,
        LocalInterfaceStyle provides style,
        LocalColorTheme provides colorTheme,
        LocalDensity provides scaled,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography,
            shapes = AkaShapes,
            content = content,
        )
    }
}
