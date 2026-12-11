package com.akagames.app.theme

import androidx.compose.ui.graphics.Color

// Dark arcade palette: deep navy surfaces with cyan and violet accents.
val Navy950 = Color(0xFF070B1C)
val Navy900 = Color(0xFF0B1026)
val Navy800 = Color(0xFF131A3A)
val Navy700 = Color(0xFF1C2550)
val Navy600 = Color(0xFF2A3570)
val Cyan400 = Color(0xFF22D3EE)
val Cyan700 = Color(0xFF0E7490)
val Violet400 = Color(0xFFA78BFA)
val Violet700 = Color(0xFF6D28D9)
val Slate100 = Color(0xFFE6EAF7)
val Slate300 = Color(0xFFB4BCD8)
val Slate600 = Color(0xFF4A5378)
val Mist50 = Color(0xFFF4F6FF)
val Mist100 = Color(0xFFE8ECFA)
val Mist200 = Color(0xFFD7DDF3)
val Rose400 = Color(0xFFFB7185)
val Rose700 = Color(0xFFBE123C)

/** Each game has its own accent, with a darker variant that keeps contrast on light surfaces. */
data class GameAccent(val onDark: Color, val onLight: Color) {
    fun resolve(darkTheme: Boolean): Color = if (darkTheme) onDark else onLight
}

object Accents {
    val Cyan = GameAccent(onDark = Color(0xFF22D3EE), onLight = Color(0xFF0E7490))
    val Violet = GameAccent(onDark = Color(0xFFA78BFA), onLight = Color(0xFF6D28D9))
    val Lime = GameAccent(onDark = Color(0xFF4ADE80), onLight = Color(0xFF15803D))
    val Amber = GameAccent(onDark = Color(0xFFFBBF24), onLight = Color(0xFFB45309))
    val Pink = GameAccent(onDark = Color(0xFFF472B6), onLight = Color(0xFFBE185D))
    val Emerald = GameAccent(onDark = Color(0xFF34D399), onLight = Color(0xFF047857))
    val Sky = GameAccent(onDark = Color(0xFF60A5FA), onLight = Color(0xFF1D4ED8))
}
