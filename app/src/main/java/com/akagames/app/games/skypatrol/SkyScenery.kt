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
    Coast("Coastal Skies"),
    Desert("Golden Desert"),
    Sunset("Sunset Sea"),
    Islands("Emerald Islands"),
    NightCity("Night City"),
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
 * to fly forward; [k] is pixels per field unit and the field is [height] units tall. [dark] dims
 * the first level's daytime sky to match the app's dark theme.
 */
fun DrawScope.drawScenery(scene: SkyScene, time: Float, height: Float, k: Float, dark: Boolean) {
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
        SkyScene.Coast -> {
            val top = if (dark) Color(0xFF0B1A3A) else Color(0xFF7CC4F5)
            val bottom = if (dark) Color(0xFF1E3A6E) else Color(0xFFD8EEFC)
            drawRect(Brush.verticalGradient(listOf(top, bottom)))
            clouds(if (dark) Color.White.copy(alpha = 0.07f) else Color.White.copy(alpha = 0.75f), 7 + (height / 40).toInt(), 8f)
        }
        SkyScene.Desert -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFFE9A55B), Color(0xFFF6D58E))))
            // Dunes, with shadowed ridges, and a few rocks.
            for (i in 0 until 6) {
                val y = scroll(i, (height + 40f) / 6, 10f, height + 40f)
                val x = (i * 41f + 15f) % w
                oval(Color(0xFFD9893F).copy(alpha = 0.55f), x, y, 46f, 14f)
                oval(Color(0xFFF2C27A).copy(alpha = 0.8f), x - 4f, y - 2.5f, 38f, 9f)
            }
            for (i in 0 until 5) oval(Color(0xFF9A5B2A).copy(alpha = 0.6f), (i * 23f + 30f) % w, scroll(i, (height + 20f) / 5, 10f, height + 20f), 4f, 2.6f)
            clouds(Color.White.copy(alpha = 0.25f), 3, 16f)
        }
        SkyScene.Sunset -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3B1E5C), Color(0xFFC2416B), Color(0xFFF59E5B))))
            // The sun sits low and still; the sea scrolls below it.
            drawCircle(Color(0xFFFFD27A).copy(alpha = 0.9f), radius = 13f * k, center = Offset(70f * k, height * 0.3f * k))
            val sea = height * 0.42f
            drawRect(Brush.verticalGradient(listOf(Color(0xFF6B2E5E), Color(0xFF1E2952)), startY = sea * k), Offset(0f, sea * k), Size(w * k, (height - sea + 80f) * k))
            for (i in 0 until 14) {
                val y = sea + ((i * 9f + time * 9f) % (height - sea))
                val x = (i * 31f + 5f) % w
                drawRect(Color(0xFFFFC38A).copy(alpha = 0.35f), Offset(x * k, y * k), Size((6f + i % 4 * 3f) * k, 0.5f * k))
            }
            clouds(Color(0xFFFFB4A2).copy(alpha = 0.35f), 3, 6f)
        }
        SkyScene.Islands -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0E7490), Color(0xFF22B8CF))))
            for (i in 0 until 4) {
                val y = scroll(i, (height + 50f) / 4, 9f, height + 50f)
                val x = (i * 47f + 20f) % w
                val size = 18f + (i * 9) % 12
                oval(Color(0xFF67E8F9).copy(alpha = 0.6f), x, y, size + 6f, size * 0.7f + 5f)
                oval(Color(0xFFFDE68A), x, y, size + 2f, size * 0.7f + 1.5f)
                oval(Color(0xFF15803D), x, y, size, size * 0.7f)
                oval(Color(0xFF166534), x - size * 0.15f, y - size * 0.1f, size * 0.45f, size * 0.32f)
            }
            for (i in 0 until 10) {
                val y = (i * 17f + time * 9f) % height
                drawRect(Color.White.copy(alpha = 0.25f), Offset(((i * 29f) % w) * k, y * k), Size(4f * k, 0.4f * k))
            }
            clouds(Color.White.copy(alpha = 0.55f), 4, 18f)
        }
        SkyScene.NightCity -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF050816), Color(0xFF151B3B))))
            // City blocks with lit windows and glowing streets.
            for (i in 0 until 8) {
                val y = scroll(i, (height + 24f) / 8, 12f, height + 24f)
                drawRect(Color(0xFFF59E0B).copy(alpha = 0.25f), Offset(0f, (y + 9f) * k), Size(w * k, 0.6f * k))
                for (j in 0 until 5) {
                    val x = j * 20f + (i * 7) % 6 + 2f
                    val bw = 12f + (i + j) % 3 * 2f
                    drawRect(Color(0xFF1F2A4F), Offset(x * k, y * k), Size(bw * k, 7f * k))
                    for (l in 0 until 3) {
                        if ((i * 3 + j * 5 + l) % 4 != 0) drawRect(Color(0xFFFDE68A).copy(alpha = 0.7f), Offset((x + 2f + l * 3.5f) * k, (y + 2.5f) * k), Size(1.4f * k, 1.2f * k))
                    }
                }
            }
            stars(Color.White.copy(alpha = 0.35f), 10, 3f)
        }
        SkyScene.Arctic -> {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF1E3A5F), Color(0xFF3B6E96))))
            // Ice floes on a cold sea.
            for (i in 0 until 7) {
                val y = scroll(i, (height + 30f) / 7, 9f, height + 30f)
                val x = (i * 43f + 9f) % w
                val s = 9f + (i * 5) % 9
                val floe = Path().apply {
                    moveTo((x - s) * k, y * k)
                    lineTo((x - s * 0.4f) * k, (y - s * 0.55f) * k)
                    lineTo((x + s * 0.7f) * k, (y - s * 0.4f) * k)
                    lineTo((x + s) * k, (y + s * 0.2f) * k)
                    lineTo((x + s * 0.2f) * k, (y + s * 0.6f) * k)
                    lineTo((x - s * 0.7f) * k, (y + s * 0.45f) * k)
                    close()
                }
                drawPath(floe, Color(0xFFE0F2FE))
                oval(Color(0xFFBAE6FD), x + s * 0.2f, y + s * 0.15f, s * 0.8f, s * 0.35f)
            }
            // Falling snow.
            for (i in 0 until 16) {
                val x = ((i * 31f + sin(time + i) * 3f) % w + w) % w
                val y = (i * 13f + time * (14f + i % 4 * 4f)) % height
                drawCircle(Color.White.copy(alpha = 0.7f), radius = 0.45f * k, center = Offset(x * k, y * k))
            }
        }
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
