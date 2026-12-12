package com.akagames.app.games.racer

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.sin

/** The scenery changes every few kilometres: countryside, desert, then snow, and round again. */
enum class RoadScene(val title: String, val ground: Color, val groundDark: Color) {
    Country("Countryside", Color(0xFF4E9A3A), Color(0xFF3F7F2F)),
    Desert("Desert", Color(0xFFDDB273), Color(0xFFC99A58)),
    Snow("Snowfields", Color(0xFFE8EEF4), Color(0xFFCBD5E1)),
    ;

    companion object {
        const val KM_PER_SCENE = 3f
        fun at(km: Float): RoadScene = entries[(km / KM_PER_SCENE).toInt() % entries.size]
    }
}

private val Asphalt = Color(0xFF3A3F47)
private val AsphaltLight = Color(0xFF454B55)
private val Line = Color(0xFFF1F5F9)
private val Yellow = Color(0xFFFACC15)
private val Glass = Color(0xFF1E293B)
private val GlassShine = Color(0xFF64748B)
private val Tyre = Color(0xFF111111)

/** The traffic's paints, picked by [Vehicle.color]. */
val TrafficPaints = listOf(
    Color(0xFFE2E8F0), Color(0xFF2563EB), Color(0xFF16A34A), Color(0xFFF97316),
    Color(0xFF7C3AED), Color(0xFF0EA5E9), Color(0xFF64748B), Color(0xFFDC2626),
)

/** Draws the road and its roadsides; [distance] scrolls them. [k] is pixels per field unit. */
fun DrawScope.drawRoad(state: RacerState, k: Float) {
    val h = state.height
    val scene = RoadScene.at(state.kilometres)
    val scroll = state.distance
    fun rect(c: Color, x: Float, y: Float, w: Float, hh: Float) = drawRect(c, Offset(x * k, y * k), Size(w * k, hh * k))

    // Ground on both sides, with stripes of darker ground passing by.
    rect(scene.ground, 0f, 0f, RacerRules.WIDTH, h)
    for (i in 0 until 6) {
        val y = ((i * 37f + scroll) % (h + 40f)) - 20f
        rect(scene.groundDark.copy(alpha = 0.5f), 0f, y, RacerRules.ROAD_LEFT - 2f, 9f)
        rect(scene.groundDark.copy(alpha = 0.5f), RacerRules.ROAD_RIGHT + 2f, y + 18f, RacerRules.WIDTH - RacerRules.ROAD_RIGHT - 2f, 9f)
    }
    // Roadside things: trees, cacti or pines.
    for (i in 0 until 10) {
        val left = i % 2 == 0
        val period = h + 60f
        val y = ((i * 29f + scroll) % period) - 30f
        val x = if (left) 3f + (i * 7 % 5) else RacerRules.ROAD_RIGHT + 4f + (i * 3 % 5)
        drawRoadside(scene, x, y, k, i)
    }

    // The road: kerbs, asphalt, edge lines and lane markings.
    rect(Color(0xFFB91C1C), RacerRules.ROAD_LEFT - 2f, 0f, 2f, h)
    rect(Color(0xFFB91C1C), RacerRules.ROAD_RIGHT, 0f, 2f, h)
    for (i in 0..(h / 8f).toInt() + 1) {
        val y = ((i * 8f + scroll) % (h + 8f)) - 8f
        if (i % 2 == 0) {
            rect(Color.White, RacerRules.ROAD_LEFT - 2f, y, 2f, 4f)
            rect(Color.White, RacerRules.ROAD_RIGHT, y, 2f, 4f)
        }
    }
    drawRect(
        Brush.horizontalGradient(listOf(Asphalt, AsphaltLight, Asphalt), startX = RacerRules.ROAD_LEFT * k, endX = RacerRules.ROAD_RIGHT * k),
        Offset(RacerRules.ROAD_LEFT * k, 0f), Size((RacerRules.ROAD_RIGHT - RacerRules.ROAD_LEFT) * k, h * k),
    )
    rect(Line, RacerRules.ROAD_LEFT + 0.8f, 0f, 0.7f, h)
    rect(Line, RacerRules.ROAD_RIGHT - 1.5f, 0f, 0.7f, h)
    for (lane in 1 until RacerRules.LANES) {
        val x = RacerRules.ROAD_LEFT + lane * RacerRules.LANE_WIDTH
        if (state.mode == RoadMode.TwoWay && lane == RacerRules.LANES / 2) {
            rect(Yellow, x - 1.1f, 0f, 0.6f, h)
            rect(Yellow, x + 0.5f, 0f, 0.6f, h)
        } else {
            val dash = 9f
            val gap = 9f
            var y = (scroll % (dash + gap)) - dash - gap
            while (y < h) {
                rect(Line.copy(alpha = 0.85f), x - 0.35f, y, 0.7f, dash)
                y += dash + gap
            }
        }
    }
    // Wind streaks along the roadsides at high speed.
    if (state.speed > 150f) {
        val a = ((state.speed - 150f) / 90f).coerceIn(0f, 1f) * 0.35f
        for (i in 0 until 6) {
            val y = ((i * 31f + scroll * 1.7f) % (h + 30f)) - 15f
            val x = if (i % 2 == 0) RacerRules.ROAD_LEFT + 2f + i else RacerRules.ROAD_RIGHT - 3f - i
            rect(Color.White.copy(alpha = a), x, y, 0.35f, 14f)
        }
    }
}

private fun DrawScope.drawRoadside(scene: RoadScene, x: Float, y: Float, k: Float, i: Int) {
    val c = Offset(x * k, y * k)
    when (scene) {
        RoadScene.Country -> {
            drawCircle(Color.Black.copy(alpha = 0.18f), 3.6f * k, c + Offset(1f * k, 1.2f * k))
            drawCircle(Color(0xFF166534), 3.6f * k, c)
            drawCircle(Color(0xFF22C55E), 2.4f * k, c + Offset(-0.8f * k, -0.8f * k))
            if (i % 3 == 0) drawCircle(Color(0xFFFDE047), 0.5f * k, c + Offset(1.2f * k, 0.5f * k))
        }
        RoadScene.Desert -> {
            if (i % 3 == 0) {
                drawOval(Color(0xFF9A6B3A), Offset((x - 2.5f) * k, (y - 1.6f) * k), Size(5f * k, 3.2f * k))
                drawOval(Color(0xFFB98552), Offset((x - 1.8f) * k, (y - 1.4f) * k), Size(3f * k, 1.8f * k))
            } else {
                drawCircle(Color.Black.copy(alpha = 0.15f), 2.2f * k, c + Offset(0.8f * k, 1f * k))
                drawCircle(Color(0xFF15803D), 2f * k, c)
                drawCircle(Color(0xFF4ADE80), 0.9f * k, c + Offset(-0.5f * k, -0.5f * k))
                drawCircle(Color(0xFF15803D), 1f * k, c + Offset(2.2f * k, 0.3f * k))
                drawCircle(Color(0xFF15803D), 1f * k, c + Offset(-2.2f * k, -0.3f * k))
            }
        }
        RoadScene.Snow -> {
            drawCircle(Color(0xFF94A3B8).copy(alpha = 0.4f), 3.4f * k, c + Offset(1f * k, 1.1f * k))
            drawCircle(Color(0xFF14532D), 3.4f * k, c)
            drawCircle(Color(0xFF166534), 2.2f * k, c)
            drawCircle(Color.White, 1.6f * k, c + Offset(-0.6f * k, -0.6f * k))
            drawCircle(Color.White.copy(alpha = 0.8f), 0.8f * k, c + Offset(1.2f * k, 0.9f * k))
        }
    }
}

/**
 * A car seen from above, centred on ([x], [y]), nose up (or down when [facingDown]). [paint] is the
 * body colour; [trim] adds racing stripes or a roof band for the player's cars.
 */
fun DrawScope.drawCar(
    x: Float, y: Float, k: Float, paint: Color, facingDown: Boolean = false,
    length: Float = RacerRules.PLAYER_LENGTH, width: Float = RacerRules.PLAYER_WIDTH,
    trim: (DrawScope.(w: Float, l: Float) -> Unit)? = null, braking: Boolean = false, blink: Int = 0, spin: Float = 0f,
) {
    translate(x * k, y * k) {
        rotate(if (facingDown) 180f + spin else spin, Offset.Zero) {
            val w = width * k
            val l = length * k
            // Shadow, wheels, body.
            drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(-w / 2 + 0.6f * k, -l / 2 + 1f * k), Size(w, l), CornerRadius(2.5f * k))
            for (sy in listOf(-0.3f, 0.3f)) for (sx in listOf(-1f, 1f)) {
                drawRoundRect(Tyre, Offset(sx * w / 2 - 0.9f * k + (if (sx > 0) -0.2f * k else 0.2f * k), sy * l - 1.8f * k), Size(1.8f * k, 3.6f * k), CornerRadius(0.5f * k))
            }
            drawRoundRect(
                Brush.horizontalGradient(listOf(paint.darker(0.7f), paint, paint.lighter(0.25f), paint, paint.darker(0.7f)), startX = -w / 2, endX = w / 2),
                Offset(-w / 2 + 0.4f * k, -l / 2), Size(w - 0.8f * k, l), CornerRadius(2.6f * k),
            )
            trim?.invoke(this, w, l)
            // Windscreen, roof and rear window.
            val screen = Path().apply {
                moveTo(-w * 0.36f, -l * 0.14f); lineTo(w * 0.36f, -l * 0.14f); lineTo(w * 0.3f, -l * 0.28f); lineTo(-w * 0.3f, -l * 0.28f); close()
            }
            drawPath(screen, Glass)
            drawLine(GlassShine, Offset(-w * 0.2f, -l * 0.25f), Offset(-w * 0.05f, -l * 0.17f), strokeWidth = 0.4f * k)
            drawRoundRect(paint.darker(0.85f), Offset(-w * 0.34f, -l * 0.12f), Size(w * 0.68f, l * 0.3f), CornerRadius(1.2f * k))
            val rear = Path().apply {
                moveTo(-w * 0.34f, l * 0.2f); lineTo(w * 0.34f, l * 0.2f); lineTo(w * 0.3f, l * 0.3f); lineTo(-w * 0.3f, l * 0.3f); close()
            }
            drawPath(rear, Glass)
            // Lights: headlights at the front, red at the back (brighter when braking).
            for (sx in listOf(-1f, 1f)) {
                drawRoundRect(Color(0xFFFEF9C3), Offset(sx * w * 0.3f - 1f * k, -l / 2 + 0.3f * k), Size(2f * k, 1f * k), CornerRadius(0.4f * k))
                drawRoundRect(if (braking) Color(0xFFFF2D2D) else Color(0xFFB91C1C), Offset(sx * w * 0.3f - 1f * k, l / 2 - 1.2f * k), Size(2f * k, 0.9f * k), CornerRadius(0.4f * k))
                if (braking) drawCircle(Color(0xFFFF3B3B).copy(alpha = 0.35f), 2.2f * k, Offset(sx * w * 0.3f, l / 2))
            }
            // Indicator: -1 left, 1 right.
            if (blink != 0) {
                val bx = blink * (w / 2 - 0.4f * k)
                drawCircle(Color(0xFFFFA500), 0.9f * k, Offset(bx, -l / 2 + 1.2f * k))
                drawCircle(Color(0xFFFFA500), 0.9f * k, Offset(bx, l / 2 - 1.2f * k))
                drawCircle(Color(0xFFFFA500).copy(alpha = 0.35f), 2f * k, Offset(bx, l / 2 - 1.2f * k))
            }
        }
    }
}

/** A truck (cab and trailer) or a bus, seen from above. */
fun DrawScope.drawBigVehicle(v: Vehicle, k: Float, paint: Color, blink: Int) {
    translate(v.x * k, v.y * k) {
        rotate(if (v.oncoming) 180f else 0f, Offset.Zero) {
            val w = v.kind.width * k
            val l = v.kind.length * k
            drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(-w / 2 + 0.7f * k, -l / 2 + 1.2f * k), Size(w, l), CornerRadius(1.4f * k))
            if (v.kind == VehicleKind.Truck) {
                val cab = 7f * k
                drawRoundRect(paint, Offset(-w / 2 + 0.6f * k, -l / 2), Size(w - 1.2f * k, cab), CornerRadius(1.8f * k))
                drawRect(Glass, Offset(-w * 0.38f, -l / 2 + 1.3f * k), Size(w * 0.76f, 1.8f * k))
                drawRoundRect(
                    Brush.horizontalGradient(listOf(Color(0xFFCBD5E1), Color(0xFFF8FAFC), Color(0xFFCBD5E1)), startX = -w / 2, endX = w / 2),
                    Offset(-w / 2, -l / 2 + cab + 0.6f * k), Size(w, l - cab - 0.6f * k), CornerRadius(0.8f * k),
                )
                for (i in 1..4) {
                    val ly = -l / 2 + cab + 0.6f * k + i * (l - cab) / 5
                    drawLine(Color(0xFF94A3B8), Offset(-w / 2 + 0.6f * k, ly), Offset(w / 2 - 0.6f * k, ly), strokeWidth = 0.3f * k)
                }
                drawRect(paint.copy(alpha = 0.8f), Offset(-w / 2, -l / 2 + cab + 3f * k), Size(w, 1.2f * k))
            } else {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(paint.darker(0.75f), paint, paint.darker(0.75f)), startX = -w / 2, endX = w / 2),
                    Offset(-w / 2, -l / 2), Size(w, l), CornerRadius(2f * k),
                )
                drawRect(Glass, Offset(-w * 0.4f, -l / 2 + 0.8f * k), Size(w * 0.8f, 2.2f * k))
                drawRoundRect(Color.White.copy(alpha = 0.85f), Offset(-w * 0.3f, -l * 0.15f), Size(w * 0.6f, l * 0.22f), CornerRadius(1f * k))
                for (i in 0 until 3) drawCircle(Color(0xFF94A3B8), 0.7f * k, Offset(0f, -l * 0.1f + i * 1.8f * k))
                drawRect(Glass, Offset(-w * 0.36f, l / 2 - 2f * k), Size(w * 0.72f, 1.2f * k))
            }
            for (sx in listOf(-1f, 1f)) {
                drawRect(Color(0xFFFEF9C3), Offset(sx * w * 0.34f - 0.9f * k, -l / 2 + 0.2f * k), Size(1.8f * k, 0.8f * k))
                drawRect(Color(0xFFB91C1C), Offset(sx * w * 0.34f - 0.9f * k, l / 2 - 1f * k), Size(1.8f * k, 0.8f * k))
            }
            if (blink != 0) {
                drawCircle(Color(0xFFFFA500), 1f * k, Offset(blink * (w / 2 - 0.4f * k), -l / 2 + 1.2f * k))
                drawCircle(Color(0xFFFFA500), 1f * k, Offset(blink * (w / 2 - 0.4f * k), l / 2 - 1.2f * k))
            }
        }
    }
}

/** A traffic vehicle, with its indicator blinking while it changes lane. */
fun DrawScope.drawVehicle(v: Vehicle, k: Float, time: Float) {
    val paint = TrafficPaints[v.color % TrafficPaints.size]
    val blinking = v.targetLane >= 0 && (time * 4f).toInt() % 2 == 0
    val side = if (!blinking) 0 else if (RacerRules.laneCenter(v.targetLane) > v.x) 1 else -1
    // A car facing down has its left and right swapped.
    val blink = if (v.oncoming) -side else side
    when (v.kind) {
        VehicleKind.Car -> drawCar(v.x, v.y, k, paint, v.oncoming, v.kind.length, v.kind.width, blink = blink)
        VehicleKind.Van -> drawCar(v.x, v.y, k, paint, v.oncoming, v.kind.length, v.kind.width, blink = blink, trim = { w, l ->
            drawRoundRect(paint.lighter(0.15f), Offset(-w * 0.4f, -l * 0.05f), Size(w * 0.8f, l * 0.45f), CornerRadius(1f * k))
        })
        VehicleKind.Truck, VehicleKind.Bus -> drawBigVehicle(v, k, paint, blink)
    }
}

/** The player's car in its chosen style. */
fun DrawScope.drawPlayerCar(car: RacerCar, x: Float, y: Float, k: Float, braking: Boolean = false, spin: Float = 0f) {
    when (car) {
        RacerCar.Coupe -> drawCar(x, y, k, Color(0xFFE11D48), braking = braking, spin = spin, trim = { w, l ->
            for (sx in listOf(-0.12f, 0.12f)) drawRect(Color.White, Offset(sx * w - 0.5f * k, -l / 2 + 0.6f * k), Size(1f * k, l - 1.2f * k))
        })
        RacerCar.Muscle -> drawCar(x, y, k, Color(0xFFFACC15), braking = braking, spin = spin, trim = { w, l ->
            for (sx in listOf(-0.14f, 0.14f)) drawRect(Color(0xFF111827), Offset(sx * w - 0.8f * k, -l / 2 + 0.6f * k), Size(1.6f * k, l - 1.2f * k))
            drawRoundRect(Color(0xFF111827), Offset(-w * 0.2f, -l * 0.42f), Size(w * 0.4f, l * 0.1f), CornerRadius(0.6f * k))
        })
        RacerCar.Rally -> drawCar(x, y, k, Color(0xFF2563EB), braking = braking, spin = spin, trim = { w, l ->
            drawRect(Color.White, Offset(-w / 2 + 0.4f * k, -l * 0.02f), Size(w - 0.8f * k, l * 0.08f))
            drawCircle(Color.White, w * 0.17f, Offset(0f, l * 0.08f))
            drawCircle(Color(0xFFF97316), w * 0.11f, Offset(0f, l * 0.08f))
            drawRect(Color(0xFFF97316), Offset(-w / 2 + 0.4f * k, l / 2 - 2.6f * k), Size(w - 0.8f * k, 0.8f * k))
        })
    }
}

/** Fire and smoke where the player crashed, growing for a moment and then settling. */
fun DrawScope.drawCrash(x: Float, y: Float, age: Float, k: Float) {
    val t = (age / 0.6f).coerceIn(0f, 1f)
    val c = Offset(x * k, y * k)
    for (i in 0 until 7) {
        val a = i * 0.9f + age * 1.5f
        val r = (5f + i % 3 * 2f) * (0.4f + t * 0.8f)
        val drift = Offset(sin(a) * 4f * k, (-age * 6f - i) * k)
        drawCircle(Color(0xFF334155).copy(alpha = (0.55f - age * 0.12f).coerceAtLeast(0.15f)), r * k, c + drift)
    }
    if (age < 1.2f) {
        val f = 1f - age / 1.2f
        drawCircle(Color(0xFFF97316).copy(alpha = 0.85f * f), 9f * t * k, c)
        drawCircle(Color(0xFFFDE047).copy(alpha = 0.9f * f), 5f * t * k, c)
        drawCircle(Color.White.copy(alpha = 0.8f * f), 2.4f * t * k, c)
    }
    drawCircle(Color.White.copy(alpha = 0.25f * (1f - t)), 14f * t * k, c, style = Stroke(1.2f * k))
}

private fun Color.darker(f: Float) = Color(red * f, green * f, blue * f, alpha)
private fun Color.lighter(f: Float) = Color(red + (1 - red) * f, green + (1 - green) * f, blue + (1 - blue) * f, alpha)
