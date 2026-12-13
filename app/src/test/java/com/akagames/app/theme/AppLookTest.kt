package com.akagames.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class AppLookTest {
    private fun contrast(a: Color, b: Color): Float {
        val la = a.luminance() + 0.05f
        val lb = b.luminance() + 0.05f
        return max(la, lb) / min(la, lb)
    }

    @Test fun `original colors are kept for the default look`() {
        assertSame(DarkColors, appColorScheme(true, ColorTheme.AkaGames, InterfaceStyle.Flat))
        assertSame(LightColors, appColorScheme(false, ColorTheme.AkaGames, InterfaceStyle.Flat))
    }

    @Test fun `amoled is true black in dark mode`() {
        assertEquals(Color.Black, appColorScheme(true, ColorTheme.Amoled, InterfaceStyle.Flat).background)
    }

    @Test fun `every theme and style keeps text and accents readable`() {
        for (dark in listOf(true, false)) for (theme in ColorTheme.entries) for (style in InterfaceStyle.entries) {
            val c = appColorScheme(dark, theme, style)
            val name = "$theme $style dark=$dark"
            assertTrue("text on background: $name", contrast(c.onBackground, c.background) >= 7f)
            assertTrue("text on cards: $name", contrast(c.onSurface, c.surfaceContainer) >= 7f)
            assertTrue("secondary text on cards: $name", contrast(c.onSurfaceVariant, c.surfaceContainer) >= 4.5f)
            assertTrue("accent on cards: $name", contrast(c.primary, c.surfaceContainer) >= 3f)
            assertTrue("text on accent: $name", contrast(c.onPrimary, c.primary) >= 3f)
            assertTrue("selected chips: $name", contrast(c.onPrimaryContainer, c.primaryContainer) >= 4.5f)
        }
    }

    @Test fun `font sizes fall back to the default`() {
        assertEquals(130, FontSizes.valid(130))
        assertEquals(100, FontSizes.valid(120))
        assertEquals(100, FontSizes.valid(null))
    }
}
