package com.akagames.app.games.racer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The colours of one stretch of road: sky, haze on the horizon, the ground beside the road, the
 * hills far away and the light on the cars.
 */
data class ScenePalette(
    val skyTop: Color,
    val skyLow: Color,
    val haze: Color,
    val ground: Color,
    val groundStripe: Color,
    val verge: Color,
    val farHills: Color,
    val nearHills: Color,
    val asphalt: Color,
    /** 0 by day, 1 at dusk: lights glow and windows are lit. */
    val dusk: Float,
) {
    fun mix(other: ScenePalette, t: Float) = if (t <= 0f) this else if (t >= 1f) other else ScenePalette(
        lerp(skyTop, other.skyTop, t), lerp(skyLow, other.skyLow, t), lerp(haze, other.haze, t),
        lerp(ground, other.ground, t), lerp(groundStripe, other.groundStripe, t), lerp(verge, other.verge, t),
        lerp(farHills, other.farHills, t), lerp(nearHills, other.nearHills, t), lerp(asphalt, other.asphalt, t),
        dusk + (other.dusk - dusk) * t,
    )
}

/** The scenery changes every few kilometres: countryside, desert, snow, then a city at dusk, and round again. */
enum class RoadScene(val title: String, val palette: ScenePalette) {
    Country(
        "Countryside",
        ScenePalette(
            skyTop = Color(0xFF2F6FC4), skyLow = Color(0xFFB9D6F0), haze = Color(0xFFCADDEC),
            ground = Color(0xFF5B8C39), groundStripe = Color(0xFF57883A), verge = Color(0xFF8A8676),
            farHills = Color(0xFF8EA6C0), nearHills = Color(0xFF5E8257), asphalt = Color(0xFF55595F), dusk = 0f,
        ),
    ),
    Desert(
        "Desert",
        ScenePalette(
            skyTop = Color(0xFF3D85D1), skyLow = Color(0xFFF0DDB8), haze = Color(0xFFEAD8B6),
            ground = Color(0xFFD7B27A), groundStripe = Color(0xFFD2AC73), verge = Color(0xFFBC9A6C),
            farHills = Color(0xFFC79A6E), nearHills = Color(0xFFAD7449), asphalt = Color(0xFF5D5A57), dusk = 0f,
        ),
    ),
    Snow(
        "Snowfields",
        ScenePalette(
            skyTop = Color(0xFF6E98C4), skyLow = Color(0xFFE0EAF3), haze = Color(0xFFE5ECF2),
            ground = Color(0xFFEEF2F7), groundStripe = Color(0xFFE7EDF3), verge = Color(0xFFB9C3CE),
            farHills = Color(0xFFAFC1D4), nearHills = Color(0xFFDCE5EE), asphalt = Color(0xFF4F545B), dusk = 0f,
        ),
    ),
    City(
        "City at dusk",
        ScenePalette(
            skyTop = Color(0xFF26295A), skyLow = Color(0xFFF29A6A), haze = Color(0xFFB98A9C),
            ground = Color(0xFF5A5C63), groundStripe = Color(0xFF57595F), verge = Color(0xFF7A7C83),
            farHills = Color(0xFF4A4266), nearHills = Color(0xFF2F2B45), asphalt = Color(0xFF3C3F46), dusk = 1f,
        ),
    ),
    ;

    companion object {
        const val KM_PER_SCENE = 3f
        /** The colours blend into the next scene over this much of the road before it. */
        const val BLEND_KM = 0.25f
        fun at(km: Float): RoadScene = entries[(km / KM_PER_SCENE).toInt().mod(entries.size)]

        /** The palette at [km], blending into the next scene just before it starts. */
        fun paletteAt(km: Float): ScenePalette {
            val here = at(km)
            val into = km - (km / KM_PER_SCENE).toInt() * KM_PER_SCENE
            val t = ((into - (KM_PER_SCENE - BLEND_KM)) / BLEND_KM).coerceIn(0f, 1f)
            return here.palette.mix(at(km + BLEND_KM + 0.01f).palette, t)
        }
    }
}

/** The traffic's paints, picked by [Vehicle.color]. */
val TrafficPaints = listOf(
    Color(0xFFE8ECF1), Color(0xFF1F4FB0), Color(0xFF2E7D4F), Color(0xFFD9822B),
    Color(0xFF5B4A8F), Color(0xFF3B8FC4), Color(0xFF6B7280), Color(0xFFB3262B),
)

internal fun Color.darker(f: Float) = Color(red * f, green * f, blue * f, alpha)
internal fun Color.lighter(f: Float) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)
