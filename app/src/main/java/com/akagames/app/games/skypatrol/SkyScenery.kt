package com.akagames.app.games.skypatrol

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.sin

/** The scenery of each level. After the last one they come round again. */
enum class SkyScene(val title: String) {
    Valley("Green Valley"),
    Desert("Golden Desert"),
    Harbor("Harbor City"),
    Islands("Emerald Islands"),
    Canyon("River Canyon"),
    Arctic("Frozen North"),
    Volcano("Volcano Ridge"),
    Space("Edge of Space"),
    ;

    companion object {
        fun forLevel(level: Int): SkyScene = entries[(level - 1).mod(entries.size)]
    }
}

/** The boss of each level has a name, shown with its health bar. */
fun bossName(level: Int): String = listOf(
    "Iron Albatross", "Sand Viper", "Crimson Manta", "Jungle Hydra",
    "Night Raven", "Frost Titan", "Magma Dragon", "Star Leviathan",
)[(level - 1).mod(8)]

/**
 * Draws [scene] over the whole canvas. [time] scrolls the ground and the clouds so the plane seems
 * to fly forward; [k] is pixels per field unit and the field is [height] units tall. The game
 * draws the ground with [drawTerrain]; this simpler scenery is what is left for Space.
 */
fun DrawScope.drawScenery(scene: SkyScene, time: Float, height: Float, k: Float) {
    val w = SkyRules.WIDTH
    // Scrolls a pattern of [period] units down the screen at [speed] units a second.
    fun scroll(i: Int, spacing: Float, speed: Float, period: Float = height + spacing) = ((i * spacing + time * speed) % period) - spacing / 2
    fun oval(c: Color, x: Float, y: Float, ow: Float, oh: Float) = drawOval(c, Offset((x - ow / 2) * k, (y - oh / 2) * k), Size(ow * k, oh * k))
    fun cloud(c: Color, x: Float, y: Float, size: Float) {
        oval(c, x, y, size, size * 0.42f)
        oval(c, x - size * 0.15f, y - size * 0.16f, size * 0.55f, size * 0.38f)
        oval(c, x + size * 0.18f, y - size * 0.1f, size * 0.45f, size * 0.3f)
    }
    fun clouds(c: Color, count: Int, speed: Float) {
        for (i in 0 until count) cloud(c, (i * 37f + 11f) % w, scroll(i, (height + 30f) / count, speed + i % 3 * 4f, height + 30f), 14f + (i * 7) % 12)
    }
    fun stars(c: Color, count: Int, speed: Float) {
        for (i in 0 until count) {
            val x = (i * 53f + 7f) % w
            val y = ((i * 29f + time * speed * (0.6f + i % 3 * 0.3f)) % height)
            drawCircle(c, radius = (0.25f + i % 3 * 0.15f) * k, center = Offset(x * k, y * k))
        }
    }
    when (scene) {
        // The map scenes, if their picture isn't loaded: plain ground under clouds.
        SkyScene.Valley, SkyScene.Canyon -> drawRect(Brush.verticalGradient(listOf(Color(0xFF2F6B2A), Color(0xFF4D8A3A))))
        SkyScene.Desert -> drawRect(Brush.verticalGradient(listOf(Color(0xFFB8733A), Color(0xFFE0A45E))))
        SkyScene.Harbor -> drawRect(Brush.verticalGradient(listOf(Color(0xFF1E3A5F), Color(0xFF2B6CB0))))
        SkyScene.Islands -> drawRect(Brush.verticalGradient(listOf(Color(0xFF0E7490), Color(0xFF22B8CF))))
        SkyScene.Arctic -> drawRect(Brush.verticalGradient(listOf(Color(0xFF8FA3B8), Color(0xFFE2E8F0))))
        SkyScene.Volcano -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF2A0F0F), Color(0xFF4A1A12))))
            // Dark rock with rivers of lava and rising embers.
            for (i in 0 until 5) {
                val y = scroll(i, (height + 40f) / 5, 10f, height + 40f)
                val x = (i * 37f + 12f) % w
                oval(Color(0xFF1C1917), x, y, 34f, 16f)
                oval(Color(0xFFEA580C).copy(alpha = 0.85f), x, y, 10f, 5f)
                oval(Color(0xFFFDE047).copy(alpha = 0.8f), x, y, 4.5f, 2.2f)
            }
            for (i in 0 until 3) {
                val y = scroll(i, (height + 60f) / 3, 10f, height + 60f)
                val lava = Path().apply {
                    moveTo(0f, y * k)
                    for (s in 1..10) lineTo(s * 10f * k, (y + sin(s * 1.3f + i) * 4f) * k)
                }
                drawPath(lava, Color(0xFFF97316).copy(alpha = 0.6f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.6f * k))
            }
            for (i in 0 until 14) {
                val x = (i * 23f + 4f) % w
                val y = height - ((i * 19f + time * (10f + i % 3 * 5f)) % height)
                drawCircle(Color(0xFFFB923C).copy(alpha = 0.7f), radius = 0.5f * k, center = Offset(x * k, y * k))
            }
        }
        SkyScene.Space -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF020617), Color(0xFF1E1B4B), Color(0xFF312E81))))
            // A ringed planet and the Earth's curve far below, under drifting stars.
            val py = scroll(0, height + 60f, 3f, height + 60f)
            drawCircle(Color(0xFF7C3AED).copy(alpha = 0.85f), radius = 11f * k, center = Offset(24f * k, py * k))
            drawOval(Color(0xFFC4B5FD).copy(alpha = 0.6f), Offset(9f * k, (py - 2.5f) * k), Size(30f * k, 5f * k), style = androidx.compose.ui.graphics.drawscope.Stroke(0.8f * k))
            drawCircle(Color(0xFF38BDF8).copy(alpha = 0.25f), radius = 90f * k, center = Offset(50f * k, (height + 78f) * k))
            stars(Color.White.copy(alpha = 0.8f), 30, 7f)
        }
    }
}
